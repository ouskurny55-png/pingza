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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AppScreen {
    CHAT,
    SETTINGS
}

enum class CallMode {
    CUSTOM,
    WELCOME,
    REPEAT,
    DENIED
}

enum class CallPhase {
    RINGING,
    CONNECTED,
    DENIED_DISCONNECTING,
    REPEAT_DISCONNECTING
}

data class ActiveCallState(
    val callType: String,
    val callMode: CallMode,
    val initialPhase: CallPhase,
    val videoUrl: String?,
    val maxDurationSec: Int,
    val ringDurationSec: Int,
    val hasWelcomeVideo: Boolean,
    val isOffline: Boolean = false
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
    val isHoldRecording: Boolean = false,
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
    val isHoldRecording: Boolean = false,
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
            isHoldRecording = ui.isHoldRecording,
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
            coroutineScope {
                launch { repository.refreshBrandingAndCallConfig(forceBranding = true) }
                launch { repository.syncNow(notifyOnNewRemoteMessage = false) }
            }
        }
        startForegroundSyncLoop()
    }

    private fun startForegroundSyncLoop() {
        viewModelScope.launch {
            while (isActive) {
                val app = appContext.applicationContext as? PingzaApplication
                val settings = preferences.getCurrentSettings()
                val quality = networkMonitor.currentNetworkQuality()
                if (app?.isUiInForeground == true && quality != NetworkQuality.OFFLINE) {
                    coroutineScope {
                        launch { repository.syncNow(notifyOnNewRemoteMessage = !app.isChatScreenVisible) }
                        launch { repository.refreshBrandingAndCallConfig(forceBranding = false) }
                    }
                }
                val interval = if (settings.lowBandwidthMode && quality == NetworkQuality.METERED_LOW_BANDWIDTH) {
                    3500L
                } else {
                    2500L
                }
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
                coroutineScope {
                    launch { repository.refreshBrandingAndCallConfig(forceBranding = true) }
                    launch { repository.syncNow(notifyOnNewRemoteMessage = app?.isChatScreenVisible != true) }
                }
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

    private var voiceTimerJob: Job? = null

    fun startVoiceRecording(holdToRecord: Boolean = false) {
        if (transientState.value.isRecordingVoice) return
        voiceRecorder.startRecording()
            .onSuccess {
                voiceTimerJob?.cancel()
                transientState.update {
                    it.copy(
                        isRecordingVoice = true,
                        isHoldRecording = holdToRecord,
                        recordingSeconds = 0
                    )
                }
                voiceTimerJob = viewModelScope.launch {
                    var elapsed = 0
                    while (isActive && transientState.value.isRecordingVoice) {
                        delay(1000L)
                        if (!transientState.value.isRecordingVoice) break
                        elapsed += 1
                        if (elapsed >= VoiceRecorderHelper.MAX_DURATION_SEC) {
                            transientState.update {
                                it.copy(recordingSeconds = VoiceRecorderHelper.MAX_DURATION_SEC)
                            }
                            stopAndSendVoiceRecording()
                            break
                        } else {
                            transientState.update { it.copy(recordingSeconds = elapsed) }
                        }
                    }
                }
            }
            .onFailure { err ->
                transientState.update { it.copy(statusFeedback = err.message) }
            }
    }

    fun cancelVoiceRecording() {
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        voiceRecorder.cancelRecording()
        transientState.update {
            it.copy(isRecordingVoice = false, isHoldRecording = false, recordingSeconds = 0)
        }
    }

    fun stopAndSendVoiceRecording() {
        if (!transientState.value.isRecordingVoice) return
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        transientState.update {
            it.copy(isRecordingVoice = false, isHoldRecording = false, recordingSeconds = 0)
        }
        voiceRecorder.stopAndBuild()
            .onSuccess { note ->
                viewModelScope.launch {
                    repository.sendCustomerMessage(body = "", attachment = null, voiceNote = note)
                }
            }
            .onFailure { err ->
                if (err.message != "Recording too short") {
                    transientState.update { it.copy(statusFeedback = err.message) }
                }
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

    private var isPreparingCall = false

    fun startCall(callType: String) {
        if (isPreparingCall || transientState.value.activeCall != null) return
        isPreparingCall = true
        viewModelScope.launch {
            try {
                if (networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE) {
                    withTimeoutOrNull(900L) {
                        repository.refreshCallSnapshotBeforeCall()
                    }
                }
                launchCallWithLatestState(callType)
            } finally {
                isPreparingCall = false
            }
        }
    }

    private suspend fun launchCallWithLatestState(callType: String) {
        val base = preferences.getCurrentSettings().serverBaseUrl.trimEnd('/')
        val conv = repository.conversationSummary.value
        val cfg = repository.welcomeCallConfig.value
        val isOffline = networkMonitor.currentNetworkQuality() == NetworkQuality.OFFLINE

        val fourRepliesDone = conv?.welcomeSent == true &&
            conv.secondReplySent &&
            conv.thirdReplySent &&
            conv.fourthReplySent

        if (callType == "audio") {
            val mode = if (!fourRepliesDone) CallMode.DENIED else CallMode.WELCOME
            val phase = if (!fourRepliesDone) CallPhase.DENIED_DISCONNECTING else CallPhase.RINGING
            transientState.update {
                it.copy(
                    activeCall = ActiveCallState(
                        callType = "audio",
                        callMode = mode,
                        initialPhase = phase,
                        videoUrl = null,
                        maxDurationSec = 0,
                        ringDurationSec = 0,
                        hasWelcomeVideo = false,
                        isOffline = isOffline
                    )
                )
            }
            return
        }

        // Priority 1: Approved custom video call
        val hasCustomCall = conv?.codeStatus == "approved" &&
            conv.customCallVideoId.isNotBlank() &&
            !conv.customCallUsed &&
            conv.customCallDurationMin >= 1

        if (conv != null && hasCustomCall) {
            transientState.update {
                it.copy(
                    activeCall = ActiveCallState(
                        callType = "video",
                        callMode = CallMode.CUSTOM,
                        initialPhase = CallPhase.RINGING,
                        videoUrl = "$base/api/media/${conv.customCallVideoId}",
                        maxDurationSec = (conv.customCallDurationMin.coerceAtLeast(1)) * 60,
                        ringDurationSec = cfg?.ringDurationSec?.coerceIn(1, 30) ?: 5,
                        hasWelcomeVideo = true,
                        isOffline = isOffline
                    )
                )
            }
            return
        }

        // Priority 2: Four sequence replies not yet completed -> denied
        if (!fourRepliesDone) {
            transientState.update {
                it.copy(
                    activeCall = ActiveCallState(
                        callType = "video",
                        callMode = CallMode.DENIED,
                        initialPhase = CallPhase.DENIED_DISCONNECTING,
                        videoUrl = null,
                        maxDurationSec = 0,
                        ringDurationSec = 0,
                        hasWelcomeVideo = false,
                        isOffline = isOffline
                    )
                )
            }
            return
        }

        // Priority 3: Welcome call already used -> unavailable / repeatCall flow
        if (conv.welcomeCallUsed) {
            transientState.update {
                it.copy(
                    activeCall = ActiveCallState(
                        callType = "video",
                        callMode = CallMode.REPEAT,
                        initialPhase = CallPhase.REPEAT_DISCONNECTING,
                        videoUrl = null,
                        maxDurationSec = 0,
                        ringDurationSec = 0,
                        hasWelcomeVideo = false,
                        isOffline = isOffline
                    )
                )
            }
            return
        }

        // Priority 4: Welcome video call
        val hasWelcomeVideo = cfg != null && cfg.enabled && cfg.videoId.isNotBlank()
        val videoUrl = if (hasWelcomeVideo) "$base/api/media/${cfg.videoId}" else null
        val durationSec = cfg?.callDurationSec?.coerceIn(5, 300) ?: 30
        val ringSec = cfg?.ringDurationSec?.coerceIn(1, 30) ?: 5

        transientState.update {
            it.copy(
                activeCall = ActiveCallState(
                    callType = "video",
                    callMode = CallMode.WELCOME,
                    initialPhase = CallPhase.RINGING,
                    videoUrl = videoUrl,
                    maxDurationSec = durationSec,
                    ringDurationSec = ringSec,
                    hasWelcomeVideo = hasWelcomeVideo,
                    isOffline = isOffline
                )
            )
        }
    }

    fun onCallConnected() {
        val call = transientState.value.activeCall ?: return
        viewModelScope.launch {
            when (call.callMode) {
                CallMode.CUSTOM -> repository.markCallStageConnected(
                    isCustomCall = true,
                    markWelcomeCallUsed = true
                )
                CallMode.WELCOME -> if (call.callType == "video" && call.hasWelcomeVideo) {
                    repository.markCallStageConnected(
                        isCustomCall = false,
                        markWelcomeCallUsed = true
                    )
                }
                else -> Unit
            }
        }
    }

    fun endCall(durationSec: Int, currentPhase: CallPhase) {
        val call = transientState.value.activeCall ?: return
        transientState.update { it.copy(activeCall = null) }

        if (call.callMode == CallMode.DENIED) {
            return
        }

        val (outcome, followUpStage) = when {
            call.callMode == CallMode.REPEAT -> "missed" to "repeatCall"
            currentPhase == CallPhase.CONNECTED -> {
                val followUp = if (call.callMode == CallMode.WELCOME && call.hasWelcomeVideo) {
                    "afterCall"
                } else {
                    null
                }
                "completed" to followUp
            }
            else -> "cancelled" to null
        }

        val reportedDuration = if (outcome == "completed") durationSec.coerceAtLeast(1) else 0

        viewModelScope.launch {
            repository.logCallOutcome(
                callType = call.callType,
                durationSec = reportedDuration,
                outcome = outcome,
                followUpStage = followUpStage
            )
        }
    }

    fun retrySyncNow() {
        viewModelScope.launch {
            transientState.update { it.copy(isSyncing = true) }
            repository.refreshBrandingAndCallConfig(forceBranding = true)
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
