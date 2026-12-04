package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.PingzaApplication
import com.example.data.local.AttachmentType
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.SenderRole
import com.example.data.media.LowBandwidthMediaHelper
import com.example.data.media.PreparedAttachment
import com.example.data.media.RecordedVoiceNote
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.remote.CodeSubmitRequest
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.NetworkQuality
import com.example.data.remote.PingzaApiService
import com.example.data.remote.PingzaAttachmentDto
import com.example.data.remote.PingzaAudioDto
import com.example.data.remote.PingzaConversationSummaryDto
import com.example.data.remote.PingzaMessageDto
import com.example.data.remote.PostMessageRequest
import com.example.data.remote.StatusPatchRequest
import com.example.data.remote.WelcomeCallConfigDto
import com.example.notifications.PingzaNotificationManager
import com.example.sync.MessageSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SyncOutcome(
    val uploadedCount: Int,
    val downloadedCount: Int,
    val serverReachable: Boolean
)

class ChatRepository(
    private val context: Context,
    private val dao: ChatMessageDao,
    private val preferences: UserPreferencesRepository,
    private val api: PingzaApiService,
    private val mediaHelper: LowBandwidthMediaHelper,
    private val networkMonitor: NetworkMonitor
) {
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sequenceMutex = Mutex()
    private val syncMutex = Mutex()

    private val _conversationSummary = MutableStateFlow<PingzaConversationSummaryDto?>(null)
    val conversationSummary: StateFlow<PingzaConversationSummaryDto?> = _conversationSummary.asStateFlow()

    private val _welcomeCallConfig = MutableStateFlow<WelcomeCallConfigDto?>(null)
    val welcomeCallConfig: StateFlow<WelcomeCallConfigDto?> = _welcomeCallConfig.asStateFlow()

    private val _isRemoteTyping = MutableStateFlow(false)
    val isRemoteTyping: StateFlow<Boolean> = _isRemoteTyping.asStateFlow()

    val messagesFlow: Flow<List<ChatMessageEntity>> = dao.observeMessages()

    @Volatile
    private var lastBrandingFetchMillis: Long = 0L

    suspend fun refreshBrandingAndCallConfig(forceBranding: Boolean = true) = withContext(Dispatchers.IO) {
        if (networkMonitor.currentNetworkQuality() == NetworkQuality.OFFLINE) return@withContext
        val now = System.currentTimeMillis()
        if (forceBranding || now - lastBrandingFetchMillis >= 4_000L) {
            runCatching {
                val branding = api.getBranding()
                val name = (branding.displayName ?: "")
                    .ifBlank { branding.appName ?: "" }
                    .ifBlank { "Messages" }
                preferences.updateBranding(name, branding.logoDataUrl ?: "")
                lastBrandingFetchMillis = now
            }
        }
        runCatching {
            _welcomeCallConfig.value = api.getWelcomeCallConfig()
        }
    }

    suspend fun refreshCallSnapshotBeforeCall() = withContext(Dispatchers.IO) {
        if (networkMonitor.currentNetworkQuality() == NetworkQuality.OFFLINE) return@withContext
        val settings = preferences.getCurrentSettings()
        runCatching {
            _welcomeCallConfig.value = api.getWelcomeCallConfig()
        }
        runCatching {
            val convResp = api.getConversation(settings.sessionId)
            _conversationSummary.value = convResp.conversation
        }
    }

    suspend fun sendCustomerMessage(
        body: String,
        attachment: PreparedAttachment? = null,
        voiceNote: RecordedVoiceNote? = null
    ): Result<ChatMessageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = body.trim().take(4000)
            require(trimmed.isNotBlank() || attachment != null || voiceNote != null) {
                "Message cannot be empty"
            }

            val settings = preferences.getCurrentSettings()
            val msgId = "msg_" + UUID.randomUUID().toString().replace("-", "").take(12)
            val now = System.currentTimeMillis()

            val entity = ChatMessageEntity(
                id = msgId,
                senderRole = SenderRole.CUSTOMER.name,
                body = trimmed,
                attachmentUri = attachment?.localUri,
                attachmentName = attachment?.fileName,
                attachmentMimeType = attachment?.mimeType,
                attachmentType = attachment?.type?.name,
                attachmentSizeBytes = attachment?.sizeBytes ?: 0L,
                audioStorageId = voiceNote?.storageId,
                audioUrl = voiceNote?.file?.let { Uri.fromFile(it).toString() },
                audioMimeType = voiceNote?.mimeType,
                audioDurationSec = voiceNote?.durationSec ?: 0,
                messageKind = "standard",
                status = MessageStatus.QUEUED.name,
                createdAtMillis = now,
                syncedToServer = false
            )

            dao.upsertMessage(entity)
            preferences.touchLastActivity(now)

            if (networkMonitor.currentNetworkQuality() == NetworkQuality.OFFLINE) {
                enqueueImmediateSync()
                return@runCatching entity
            }

            val stageToTrigger = determineNextSequenceStage(settings.sessionId)
            val uploaded = uploadMessageToServer(entity, settings.sessionId)

            if (uploaded != null) {
                dao.upsertMessage(uploaded)
                scheduleStatusProgress(settings.sessionId, uploaded.id)
                if (stageToTrigger != null) {
                    val welcomeAlreadySent = _conversationSummary.value?.welcomeSent == true
                    backgroundScope.launch {
                        triggerSequence(settings.sessionId, stageToTrigger, welcomeAlreadySent)
                    }
                }
                uploaded
            } else {
                enqueueImmediateSync()
                entity
            }
        }
    }

    suspend fun submitVerificationCode(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = code.filter { it.isDigit() }.take(64)
            require(clean.isNotBlank()) { "Please enter a valid code number." }
            val settings = preferences.getCurrentSettings()
            val resp = api.submitCode(settings.sessionId, CodeSubmitRequest(clean))
            resp.conversation?.let { _conversationSummary.value = it }
            Unit
        }
    }

    suspend fun markCallStageConnected(
        isCustomCall: Boolean,
        markWelcomeCallUsed: Boolean
    ) = withContext(Dispatchers.IO) {
        if (!isCustomCall && !markWelcomeCallUsed) return@withContext
        val settings = preferences.getCurrentSettings()
        val payload = buildMap {
            if (isCustomCall) {
                put("customCallUsed", true)
                put("welcomeCallUsed", true)
            } else if (markWelcomeCallUsed) {
                put("welcomeCallUsed", true)
            }
        }
        if (payload.isEmpty()) return@withContext

        _conversationSummary.value?.let { current ->
            _conversationSummary.value = current.copy(
                customCallUsed = current.customCallUsed || (payload["customCallUsed"] == true),
                welcomeCallUsed = current.welcomeCallUsed || (payload["welcomeCallUsed"] == true)
            )
        }

        if (networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE) {
            runCatching {
                val stageResp = api.postStage(settings.sessionId, payload)
                stageResp.conversation?.let { _conversationSummary.value = it }
            }
        }
    }

    suspend fun logCallOutcome(
        callType: String,
        durationSec: Int,
        outcome: String,
        followUpStage: String?
    ) = withContext(Dispatchers.IO) {
        val settings = preferences.getCurrentSettings()
        val normalizedDuration = durationSec.coerceAtLeast(0)
        var loggedViaServer = false

        if (networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE) {
            runCatching {
                val resp = api.logCall(
                    sessionId = settings.sessionId,
                    payload = com.example.data.remote.LogCallRequest(
                        callType = callType,
                        durationSec = normalizedDuration,
                        outcome = outcome
                    )
                )
                resp.conversation?.let { _conversationSummary.value = it }
                resp.message?.let { dto ->
                    val dtoId = dto.id?.takeIf { it.isNotBlank() }
                        ?: "call_${UUID.randomUUID().toString().replace("-", "").take(10)}"
                    val entity = dto.toEntity(dtoId, settings.serverBaseUrl, null)
                    dao.upsertMessage(entity)
                    loggedViaServer = true
                }
            }
        }

        if (!loggedViaServer) {
            val msgId = "call_" + UUID.randomUUID().toString().replace("-", "").take(10)
            val now = System.currentTimeMillis()
            val label = buildCallLogText(callType, normalizedDuration, outcome)
            dao.upsertMessage(
                ChatMessageEntity(
                    id = msgId,
                    senderRole = SenderRole.CUSTOMER.name,
                    body = label,
                    messageKind = "callLog",
                    callType = callType,
                    callDurationSec = normalizedDuration,
                    callOutcome = outcome,
                    status = MessageStatus.SEEN.name,
                    createdAtMillis = now,
                    syncedToServer = true
                )
            )
        }

        if (!followUpStage.isNullOrBlank() &&
            networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE
        ) {
            backgroundScope.launch {
                triggerSequence(settings.sessionId, followUpStage, true)
            }
        }
    }

    private fun buildCallLogText(callType: String, durationSec: Int, outcome: String): String {
        val baseLabel = if (callType == "video") "Video call" else "Audio call"
        return when (outcome) {
            "completed" -> {
                val mins = durationSec / 60
                val secs = durationSec % 60
                String.format(java.util.Locale.US, "%s · %d:%02d", baseLabel, mins, secs)
            }
            "missed" -> if (callType == "video") "Missed video call" else "Missed audio call"
            else -> if (callType == "video") "Cancelled video call" else "Cancelled audio call"
        }
    }

    suspend fun markRemoteMessagesSeen() = withContext(Dispatchers.IO) {
        val unread = dao.getUnreadRemoteMessages()
        if (unread.isEmpty()) {
            PingzaNotificationManager.cancelChatNotification(context)
            return@withContext
        }
        dao.markAllRemoteMessagesSeen()
        preferences.markMessagesNotified(unread.map { it.id })
        PingzaNotificationManager.cancelChatNotification(context)

        val settings = preferences.getCurrentSettings()
        if (settings.readReceiptsEnabled && networkMonitor.currentNetworkQuality() != NetworkQuality.OFFLINE) {
            unread.forEach { msg ->
                runCatching {
                    api.patchMessageStatus(settings.sessionId, msg.id, StatusPatchRequest("seen"))
                }
            }
        }
    }

    suspend fun syncNow(notifyOnNewRemoteMessage: Boolean = true): SyncOutcome = withContext(Dispatchers.IO) {
        if (networkMonitor.currentNetworkQuality() == NetworkQuality.OFFLINE) {
            return@withContext SyncOutcome(0, 0, false)
        }

        syncMutex.withLock {
            val settings = preferences.getCurrentSettings()
            val app = context.applicationContext as? PingzaApplication
            val isChatVisible = app?.isChatScreenVisible == true
            var uploaded = 0
            var downloaded = 0
            var reachable = false

            // 1. Flush queued offline messages
            val pending = dao.getUnsyncedMessages()
            for (msg in pending) {
                val result = uploadMessageToServer(msg, settings.sessionId)
                if (result != null) {
                    reachable = true
                    uploaded++
                    dao.upsertMessage(result)
                }
            }

            // 2. Pull live conversation & admin replies from pingza.xyz
            val pollResult = runCatching { api.getConversation(settings.sessionId) }
            pollResult.onFailure { err ->
                Log.w(TAG, "Poll failed for ${settings.sessionId}: ${err.message}")
            }
            pollResult.onSuccess { response ->
                reachable = true
                _conversationSummary.value = response.conversation

                val trulyNewRemote = mutableListOf<ChatMessageEntity>()
                val mapped = response.messages.map { dto ->
                    val dtoId = dto.id?.takeIf { it.isNotBlank() }
                        ?: "srv_${dto.timestamp ?: 0L}_${dto.text.orEmpty().hashCode()}"
                    val existing = dao.getMessageById(dtoId)
                    val entity = dto.toEntity(dtoId, settings.serverBaseUrl, existing)
                    if (existing == null &&
                        entity.senderRole != SenderRole.CUSTOMER.name &&
                        entity.messageKind != "callLog"
                    ) {
                        trulyNewRemote.add(entity)
                    }
                    entity
                }

                if (mapped.isNotEmpty()) {
                    dao.upsertMessages(mapped)
                }

                val unreadRemote = dao.getUnreadRemoteMessages()
                    .filter { it.messageKind != "callLog" }
                val pendingToNotify = unreadRemote.filter {
                    it.id !in settings.notifiedMessageIds
                }

                if (trulyNewRemote.isNotEmpty()) {
                    downloaded = trulyNewRemote.size
                    preferences.touchLastActivity()
                }

                if (isChatVisible) {
                    if (unreadRemote.isNotEmpty()) {
                        markRemoteMessagesSeen()
                    }
                } else if (pendingToNotify.isNotEmpty()) {
                    if (settings.readReceiptsEnabled) {
                        pendingToNotify
                            .filter { it.status == MessageStatus.SENT.name }
                            .forEach { remoteMsg ->
                                runCatching {
                                    api.patchMessageStatus(
                                        settings.sessionId,
                                        remoteMsg.id,
                                        StatusPatchRequest("delivered")
                                    )
                                    dao.updateDeliveryStatus(
                                        remoteMsg.id,
                                        MessageStatus.DELIVERED.name,
                                        true
                                    )
                                }
                            }
                    }

                    if (notifyOnNewRemoteMessage) {
                        val shown = PingzaNotificationManager.showAdminReplyNotification(
                            context = context,
                            messages = unreadRemote,
                            brandTitle = settings.brandDisplayName,
                            isBengali = settings.language == AppLanguage.BN
                        )
                        if (shown) {
                            preferences.markMessagesNotified(pendingToNotify.map { it.id })
                        }
                    }
                }
            }

            SyncOutcome(uploaded, downloaded, reachable)
        }
    }

    private suspend fun determineNextSequenceStage(sessionId: String): String? {
        val conv = _conversationSummary.value ?: runCatching {
            api.getConversation(sessionId).conversation.also { _conversationSummary.value = it }
        }.getOrNull()

        if (conv == null) return "welcome"
        if (!conv.welcomeSent) return "welcome"
        if (!conv.secondReplySent) return "secondReply"
        if (!conv.thirdReplySent) return "thirdReply"
        if (!conv.fourthReplySent) return "fourthReply"

        val welcomeCallCfg = _welcomeCallConfig.value ?: runCatching {
            api.getWelcomeCallConfig().also { _welcomeCallConfig.value = it }
        }.getOrNull()
        val callEnabled = welcomeCallCfg?.enabled ?: true
        val welcomeCallDone = conv.welcomeCallUsed || !callEnabled

        if (welcomeCallDone && !conv.codePromptSent) return "codePrompt"
        if (conv.codeStatus == "approved" && !conv.customCallUsed && !conv.postCodeReplySent) {
            return "postCodeReply"
        }
        return null
    }

    private suspend fun triggerSequence(sessionId: String, stageKey: String, welcomeAlreadySent: Boolean) {
        sequenceMutex.withLock {
            val effectiveStage = if (
                stageKey in setOf("secondReply", "thirdReply", "fourthReply", "codePrompt", "postCodeReply") &&
                !welcomeAlreadySent
            ) "welcome" else stageKey

            val config = runCatching { api.getSequenceConfig(effectiveStage) }.getOrNull() ?: return
            if (!config.enabled) {
                stageFieldMap[effectiveStage]?.let { field ->
                    runCatching { api.postStage(sessionId, mapOf(field to true)) }
                }
                return
            }

            val items = config.messages.filter {
                if (it.type == "audio") !it.audio?.storageId.isNullOrBlank() else it.text.isNotBlank()
            }

            val effectiveItems = if (effectiveStage == "codePrompt" && items.isEmpty()) {
                listOf(
                    com.example.data.remote.SequenceItemDto(
                        id = "default_code_prompt",
                        type = "text",
                        text = "Please enter your code number below and tap Apply."
                    )
                )
            } else items

            if (effectiveItems.isEmpty()) {
                stageFieldMap[effectiveStage]?.let { field ->
                    runCatching { api.postStage(sessionId, mapOf(field to true)) }
                }
                return
            }

            _isRemoteTyping.value = true
            try {
                effectiveItems.forEachIndexed { index, item ->
                    val delayMs = if (item.type == "audio") 3500L else 1800L
                    delay(delayMs)

                    val isLast = index == effectiveItems.lastIndex
                    val msgId = "seq_" + UUID.randomUUID().toString().replace("-", "").take(10)
                    val msgKind = if (effectiveStage == "codePrompt" && isLast) "codePrompt" else null
                    val stageField = if (isLast) stageFieldMap[effectiveStage] else null

                    val req = PostMessageRequest(
                        id = msgId,
                        sender = "welcome",
                        text = if (item.type == "audio") "" else item.text.trim(),
                        timestamp = System.currentTimeMillis(),
                        audio = item.audio?.let {
                            PingzaAudioDto(
                                storageId = it.storageId,
                                mimeType = it.mimeType,
                                durationSec = it.durationSec
                            )
                        },
                        messageKind = msgKind,
                        stageField = stageField
                    )

                    runCatching {
                        val resp = api.postMessage(sessionId, req)
                        resp.conversation?.let { _conversationSummary.value = it }
                        resp.message?.let { dto ->
                            val currentSettings = preferences.getCurrentSettings()
                            val dtoId = dto.id?.takeIf { it.isNotBlank() } ?: msgId
                            val entity = dto.toEntity(dtoId, currentSettings.serverBaseUrl, null)
                            dao.upsertMessage(entity)
                            val app = context.applicationContext as? PingzaApplication
                            if (app?.isChatScreenVisible != true) {
                                val shown = PingzaNotificationManager.showAdminReplyNotification(
                                    context = context,
                                    messages = dao.getUnreadRemoteMessages().ifEmpty { listOf(entity) },
                                    brandTitle = currentSettings.brandDisplayName,
                                    isBengali = currentSettings.language == AppLanguage.BN
                                )
                                if (shown) {
                                    preferences.markMessagesNotified(listOf(entity.id))
                                }
                            } else {
                                markRemoteMessagesSeen()
                            }
                        }
                    }
                }
            } finally {
                _isRemoteTyping.value = false
            }
        }
    }

    private suspend fun uploadMessageToServer(
        entity: ChatMessageEntity,
        sessionId: String
    ): ChatMessageEntity? {
        // Upload voice audio chunks first if needed
        if (!entity.audioStorageId.isNullOrBlank() && !entity.audioUrl.isNullOrBlank()) {
            val file = Uri.parse(entity.audioUrl).path?.let { File(it) }
            if (file != null && file.exists()) {
                val ok = runCatching {
                    val mime = entity.audioMimeType ?: "audio/mp4"
                    val body = file.asRequestBody("application/octet-stream".toMediaType())
                    api.uploadMediaChunk(
                        id = entity.audioStorageId,
                        index = 0,
                        totalChunks = 1,
                        mimeType = mime,
                        fileName = "${entity.audioStorageId}.audio",
                        body = body
                    ).ok
                }.getOrDefault(false)
                if (!ok) return null
            }
        }

        val attachmentDtos = if (!entity.attachmentUri.isNullOrBlank()) {
            val mime = entity.attachmentMimeType ?: "application/octet-stream"
            val dataUrl = mediaHelper.toDataUrl(entity.attachmentUri, mime) ?: ""
            if (dataUrl.isNotBlank()) {
                listOf(
                    PingzaAttachmentDto(
                        id = "${entity.id}_att",
                        kind = if (entity.attachmentType == AttachmentType.IMAGE.name) "image" else "file",
                        name = entity.attachmentName ?: "Attachment",
                        mimeType = mime,
                        size = entity.attachmentSizeBytes,
                        url = dataUrl
                    )
                )
            } else null
        } else null

        val req = PostMessageRequest(
            id = entity.id,
            sender = "customer",
            text = entity.body,
            timestamp = entity.createdAtMillis,
            audio = entity.audioStorageId?.let {
                PingzaAudioDto(
                    storageId = it,
                    mimeType = entity.audioMimeType ?: "audio/mp4",
                    durationSec = entity.audioDurationSec
                )
            },
            attachments = attachmentDtos
        )

        return runCatching {
            val resp = api.postMessage(sessionId, req)
            resp.conversation?.let { _conversationSummary.value = it }
            entity.copy(
                status = MessageStatus.SENT.name,
                syncedToServer = true
            )
        }.getOrNull()
    }

    private fun scheduleStatusProgress(sessionId: String, messageId: String) {
        backgroundScope.launch {
            delay(600L)
            runCatching {
                api.patchMessageStatus(sessionId, messageId, StatusPatchRequest("delivered"))
                dao.updateDeliveryStatus(messageId, MessageStatus.DELIVERED.name, true)
            }
            delay(900L)
            runCatching {
                api.patchMessageStatus(sessionId, messageId, StatusPatchRequest("seen"))
                dao.updateDeliveryStatus(messageId, MessageStatus.SEEN.name, true)
            }
        }
    }

    private fun PingzaMessageDto.toEntity(
        resolvedId: String,
        baseUrl: String,
        existingLocal: ChatMessageEntity?
    ): ChatMessageEntity {
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl.dropLast(1) else baseUrl
        val firstAtt = attachments?.filterNotNull()?.firstOrNull()
        val resolvedAttUrl = firstAtt?.url?.let { u ->
            when {
                u.startsWith("http") || u.startsWith("data:") -> u
                u.startsWith("/") -> "$normalizedBase$u"
                else -> u
            }
        } ?: existingLocal?.attachmentUri

        val resolvedAudioUrl = audio?.let { aud ->
            val u = aud.url
            when {
                !u.isNullOrBlank() && (u.startsWith("http") || u.startsWith("file:")) -> u
                !u.isNullOrBlank() && u.startsWith("/") -> "$normalizedBase$u"
                !aud.storageId.isNullOrBlank() -> "$normalizedBase/api/media/${aud.storageId}"
                else -> existingLocal?.audioUrl
            }
        } ?: existingLocal?.audioUrl

        val rawSender = (sender ?: "remote").lowercase()
        val roleEnum = when (rawSender) {
            "customer" -> SenderRole.CUSTOMER
            "welcome" -> SenderRole.WELCOME
            else -> SenderRole.REMOTE
        }
        val statusEnum = when ((status ?: "sent").lowercase()) {
            "seen" -> MessageStatus.SEEN
            "delivered" -> MessageStatus.DELIVERED
            else -> MessageStatus.SENT
        }

        return ChatMessageEntity(
            id = resolvedId,
            senderRole = roleEnum.name,
            body = text ?: "",
            attachmentUri = existingLocal?.attachmentUri?.takeIf { it.startsWith("file:") } ?: resolvedAttUrl,
            attachmentName = firstAtt?.name ?: existingLocal?.attachmentName,
            attachmentMimeType = firstAtt?.mimeType ?: existingLocal?.attachmentMimeType,
            attachmentType = firstAtt?.kind?.uppercase() ?: existingLocal?.attachmentType,
            attachmentSizeBytes = firstAtt?.size ?: existingLocal?.attachmentSizeBytes ?: 0L,
            audioStorageId = audio?.storageId ?: existingLocal?.audioStorageId,
            audioUrl = resolvedAudioUrl,
            audioMimeType = audio?.mimeType ?: existingLocal?.audioMimeType,
            audioDurationSec = audio?.durationSec ?: existingLocal?.audioDurationSec ?: 0,
            messageKind = messageKind ?: "standard",
            callType = callType,
            callDurationSec = callDurationSec,
            callOutcome = callOutcome,
            status = statusEnum.name,
            createdAtMillis = timestamp ?: existingLocal?.createdAtMillis ?: System.currentTimeMillis(),
            syncedToServer = true
        )
    }

    fun enqueueImmediateSync(expedited: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val builder = OneTimeWorkRequestBuilder<MessageSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)

        if (expedited) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        WorkManager.getInstance(context)
            .enqueueUniqueWork("pingza_immediate_sync", ExistingWorkPolicy.REPLACE, builder.build())
    }

    fun scheduleNextBackgroundPoll(delaySeconds: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<MessageSyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(delaySeconds.coerceAtLeast(3L), TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork("pingza_bg_chain", ExistingWorkPolicy.REPLACE, request)
    }

    fun ensurePeriodicSyncScheduled() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodic = PeriodicWorkRequestBuilder<MessageSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                "pingza_periodic_sync",
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
    }

    private companion object {
        const val TAG = "ChatRepository"
        val stageFieldMap = mapOf(
            "welcome" to "welcomeSent",
            "secondReply" to "secondReplySent",
            "thirdReply" to "thirdReplySent",
            "fourthReply" to "fourthReplySent",
            "codePrompt" to "codePromptSent",
            "postCodeReply" to "postCodeReplySent"
        )
    }
}
