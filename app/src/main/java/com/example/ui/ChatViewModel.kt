package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.PingzaApplication
import com.example.data.ChatRepository
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageStatus
import com.example.data.media.LowBandwidthMediaHelper
import com.example.data.media.PreparedAttachment
import com.example.data.media.VoicePlayerManager
import com.example.data.media.VoiceRecorderHelper
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.UserSettings
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.NetworkQuality
import com.example.data.remote.PingzaConversationSummaryDto
import com.example.data.remote.WelcomeCallConfigDto
import com.example.notifications.PingzaNotificationManager
import com.example.sync.PingzaSyncService
import com.example.sync.SyncWakeReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppScreen {
    CHAT,
    SETTINGS
}

data class ActiveCallState(
    val callType: String,
    val videoUrl: String?,
    val maxDurationSec: Int,
    val ringDurationSec: Int,
    val isCustomCall: Boolean
)

data class PingzaUiState(
    val currentScreen: AppScreen = AppScreen.CHAT,
    val messages: List<ChatMessageEntity> = emptyList(),
    val conversation: PingzaConversationSummaryDto? = null,
    val welcomeCallConfig: WelcomeCallConfigDto? = null,
    val settings: UserSettings = UserSettings(),
    val networkQuality: NetworkQuality = NetworkQuality.UNMETERED_FAST,
    val composerText: String = "",
    val pendingAttachment: PreparedAttachment? = null,
    val isRemoteTyping: Boolean = false,
    val isRecordingVoice: Boolean = false,
    val recordingSeconds: Int = 0,
    val playingAudioMessageId: String? = null,
    val activeCall: ActiveCallState? = null,
    val isSyncing: Boolean = false,
    val queuedCount: Int = 0,
    val statusFeedback: String? = null
)

private data class TransientUiState(
    val currentScreen: AppScreen = AppScreen.CHAT,
    val composerText: String = "",
    val pendingAttachment: PreparedAttachment? = null,
    val isRecordingVoice: Boolean = false,
    val recordingSeconds: Int = 0,
    val activeCall: ActiveCallState? = null,
    val isSyncing: Boolean = false,
    val statusFeedback: String? = null
)

class ChatViewModel(
    private val appContext: Context,
    private val repository: ChatRepository,
    private val preferences: UserPreferencesRepository,
    private val mediaHelper: LowBandwidthMediaHelper,
    private val voiceRecorder: VoiceRecorderHelper,
    private val voicePlayer: VoicePlayerManager,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientUiState())

    val uiState: StateFlow<PingzaUiState> = combine(
        combine(
            repository.messagesFlow,
            repository.conversationSummary,
            repository.welcomeCallConfig,
            repository.isRemoteTyping
        ) { msgs, conv, callCfg, typing ->
            listOf(msgs, conv, callCfg, typing)
        },
        preferences.settingsFlow,
        networkMonitor.networkQualityFlow,
        voicePlayer.playingMessageId,
        transientState
    ) { repoTuple, settings, network, playingId, ui ->
        @Suppress("UNCHECKED_CAST")
        val messages = repoTuple[0] as List<ChatMessageEntity>
        val conv = repoTuple[1] as? PingzaConversationSummaryDto
        val callCfg = repoTuple[2] as? WelcomeCallConfigDto
        val typing = repoTuple[3] as Boolean
        val queued = messages.count { !it.syncedToServer && it.status == MessageStatus.QUEUED.name }

        PingzaUiState(
            currentScreen = ui.currentScreen,
            messages = messages,
            conversation = conv,
            welcomeCallConfig = callCfg,
            settings = settings,
            networkQuality = network,
            composerText = ui.composerText,
            pendingAttachment = ui.pendingAttachment,
            isRemoteTyping = typing,
            isRecordingVoice = ui.isRecordingVoice,
            recordingSeconds = ui.recordingSeconds,
            playingAudioMessageId = playingId,
            activeCall = ui.activeCall,
            isSyncing = ui.isSyncing,
            queuedCount = queued,
            statusFeedback = ui.statusFeedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = PingzaUiState()
    )

    init {
        viewModelScope.launch {
            preferences.getOrCreateSessionId()
            repository.refreshBrandingAndCallConfig()
            repository.syncNow(notifyOnNewRemoteMessage = false)
        }
        startForegroundSyncLoop()
    }

    private fun startForegroundSyncLoop() {
        viewModelScope.launch {
            while (isActive) {
                val app = appContext.applicationContext as? PingzaApplication
                val settings = preferences.getCurrentSettings()
                if (app?.isUiInForeground == true &&
                    networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE
                ) {
                    repository.syncNow(notifyOnNewRemoteMessage = !app.isChatScreenVisible)
                }
                val interval = if (settings.lowBandwidthMode) 4500L else 2500L
                delay(interval)
            }
        }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        viewModelScope.launch {
            val settings = preferences.getCurrentSettings()
            val app = appContext.applicationContext as? PingzaApplication
            if (inForeground) {
                SyncWakeReceiver.cancel(appContext)
                if (transientState.value.currentScreen == AppScreen.CHAT) {
                    repository.markRemoteMessagesSeen()
                }
                if (settings.liveSyncEnabled) {
                    PingzaSyncService.startIfAllowed(appContext)
                }
                repository.refreshBrandingAndCallConfig()
                repository.syncNow(notifyOnNewRemoteMessage = app?.isChatScreenVisible != true)
            } else if (settings.liveSyncEnabled) {
                repository.ensurePeriodicSyncScheduled()
                repository.scheduleNextBackgroundPoll(delaySeconds = 5)
                SyncWakeReceiver.schedule(appContext, 10_000L)
                PingzaSyncService.startIfAllowed(appContext)
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        (appContext.applicationContext as? PingzaApplication)?.currentScreenName = screen.name
        transientState.update { it.copy(currentScreen = screen, statusFeedback = null) }
        if (screen == AppScreen.CHAT) {
            viewModelScope.launch { repository.markRemoteMessagesSeen() }
        }
    }

    fun updateComposerText(text: String) {
        transientState.update { it.copy(composerText = text) }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            val lowBw = preferences.getCurrentSettings().lowBandwidthMode
            mediaHelper.prepareImage(uri, lowBw)
                .onSuccess { prepared ->
                    transientState.update { it.copy(pendingAttachment = prepared, statusFeedback = null) }
                }
                .onFailure { err ->
                    transientState.update { it.copy(statusFeedback = err.message) }
                }
        }
    }

    fun attachDocument(uri: Uri) {
        viewModelScope.launch {
            mediaHelper.prepareDocument(uri)
                .onSuccess { prepared ->
                    transientState.update { it.copy(pendingAttachment = prepared, statusFeedback = null) }
                }
                .onFailure { err ->
                    transientState.update { it.copy(statusFeedback = err.message) }
                }
        }
    }

    fun clearAttachment() {
        transientState.update { it.copy(pendingAttachment = null) }
    }

    fun sendCustomerMessage() {
        val current = transientState.value
        val body = current.composerText.trim()
        val attachment = current.pendingAttachment
        if (body.isBlank() && attachment == null) return

        transientState.update { it.copy(composerText = "", pendingAttachment = null) }

        viewModelScope.launch {
            repository.sendCustomerMessage(body = body, attachment = attachment, voiceNote = null)
                .onFailure { err ->
                    transientState.update { it.copy(statusFeedback = err.message) }
                }
        }
    }

    fun sendQuickMessage(text: String) {
        viewModelScope.launch {
            repository.sendCustomerMessage(body = text, attachment = null, voiceNote = null)
        }
    }

    fun startVoiceRecording() {
        voiceRecorder.startRecording()
            .onSuccess {
                transientState.update { it.copy(isRecordingVoice = true, recordingSeconds = 0) }
                viewModelScope.launch {
                    while (transientState.value.isRecordingVoice) {
                        delay(1000L)
                        if (transientState.value.isRecordingVoice) {
                            transientState.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
                        }
                    }
                }
            }
            .onFailure { err ->
                transientState.update { it.copy(statusFeedback = err.message) }
            }
    }

    fun cancelVoiceRecording() {
        voiceRecorder.cancelRecording()
        transientState.update { it.copy(isRecordingVoice = false, recordingSeconds = 0) }
    }

    fun stopAndSendVoiceRecording() {
        transientState.update { it.copy(isRecordingVoice = false, recordingSeconds = 0) }
        voiceRecorder.stopAndBuild()
            .onSuccess { note ->
                viewModelScope.launch {
                    repository.sendCustomerMessage(body = "", attachment = null, voiceNote = note)
                }
            }
            .onFailure { err ->
                transientState.update { it.copy(statusFeedback = err.message) }
            }
    }

    fun toggleAudioPlayback(messageId: String, sourceUrl: String) {
        if (sourceUrl.isNotBlank()) {
            voicePlayer.togglePlay(messageId, sourceUrl)
        }
    }

    fun submitCode(code: String) {
        viewModelScope.launch {
            repository.submitVerificationCode(code)
                .onFailure { err ->
                    transientState.update { it.copy(statusFeedback = err.message) }
                }
        }
    }

    fun startCall(callType: String) {
        val state = uiState.value
        val base = state.settings.serverBaseUrl.trimEnd('/')
        val conv = state.conversation
        val hasCustomCall = conv?.codeStatus == "approved" &&
            !conv.customCallVideoId.isNullOrBlank() &&
            !conv.customCallUsed

        val videoUrl: String?
        val durationSec: Int
        val ringSec: Int
        val isCustom: Boolean

        if (conv != null && hasCustomCall) {
            videoUrl = "$base/api/media/${conv.customCallVideoId}"
            durationSec = (conv.customCallDurationMin.coerceAtLeast(1)) * 60
            ringSec = 2
            isCustom = true
        } else {
            val cfg = state.welcomeCallConfig
            videoUrl = if (cfg != null && cfg.enabled && cfg.videoId.isNotBlank()) {
                "$base/api/media/${cfg.videoId}"
            } else {
                null
            }
            durationSec = cfg?.callDurationSec?.coerceIn(5, 300) ?: 30
            ringSec = cfg?.ringDurationSec?.coerceIn(1, 10) ?: 3
            isCustom = false
        }

        transientState.update {
            it.copy(
                activeCall = ActiveCallState(
                    callType = callType,
                    videoUrl = videoUrl,
                    maxDurationSec = durationSec,
                    ringDurationSec = ringSec,
                    isCustomCall = isCustom
                )
            )
        }
    }

    fun endCall(durationSec: Int, outcome: String) {
        val call = transientState.value.activeCall ?: return
        transientState.update { it.copy(activeCall = null) }
        viewModelScope.launch {
            repository.logCallCompleted(
                callType = call.callType,
                durationSec = durationSec,
                outcome = outcome,
                isCustomCall = call.isCustomCall
            )
        }
    }

    fun retrySyncNow() {
        viewModelScope.launch {
            transientState.update { it.copy(isSyncing = true) }
            val outcome = repository.syncNow(notifyOnNewRemoteMessage = false)
            val isBn = preferences.getCurrentSettings().language == AppLanguage.BN
            val msg = if (outcome.serverReachable) {
                if (isBn) "pingza.xyz-এর সাথে সিঙ্ক হয়েছে" else "Synced with pingza.xyz"
            } else {
                if (isBn) "অফলাইন — মেসেজ কিউতে সেভ আছে" else "Offline — saved locally"
            }
            transientState.update { it.copy(isSyncing = false, statusFeedback = msg) }
        }
    }

    fun toggleDarkModeQuick() {
        viewModelScope.launch {
            val current = preferences.getCurrentSettings().themeMode
            val next = if (current == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
            preferences.setThemeMode(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { preferences.setLanguage(language) }
    }

    fun setLowBandwidthMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setLowBandwidthMode(enabled) }
    }

    fun setLiveSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLiveSyncEnabled(enabled)
            if (enabled) {
                repository.ensurePeriodicSyncScheduled()
                PingzaSyncService.startIfAllowed(appContext)
            } else {
                SyncWakeReceiver.cancel(appContext)
                PingzaSyncService.stop(appContext)
            }
        }
    }

    fun setReadReceiptsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setReadReceiptsEnabled(enabled) }
    }

    fun sendTestPushNotification(): Boolean {
        val settings = uiState.value.settings
        val isBn = settings.language == AppLanguage.BN
        val posted = PingzaNotificationManager.showTestPushNotification(
            context = appContext,
            brandTitle = settings.brandDisplayName,
            isBengali = isBn
        )
        transientState.update {
            it.copy(
                statusFeedback = if (posted) {
                    if (isBn) "টেস্ট নোটিফিকেশন পাঠানো হয়েছে — উপর থেকে টেনে রিপ্লাই দেখুন।"
                    else "Test notification sent — pull down to test Direct Reply."
                } else {
                    if (isBn) "নোটিফিকেশন পারমিশন চালু করা নেই।"
                    else "Notification permission is disabled in system settings."
                }
            )
        }
        return posted
    }

    override fun onCleared() {
        voicePlayer.stop()
        voiceRecorder.cancelRecording()
        super.onCleared()
    }

    companion object {
        fun factory(app: PingzaApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ChatViewModel(
                        appContext = app,
                        repository = app.chatRepository,
                        preferences = app.preferencesRepository,
                        mediaHelper = app.mediaHelper,
                        voiceRecorder = app.voiceRecorder,
                        voicePlayer = app.voicePlayer,
                        networkMonitor = app.networkMonitor
                    ) as T
                }
            }
    }
}
