package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class BrandingDto(
    @Json(name = "displayName") val displayName: String? = "",
    @Json(name = "appName") val appName: String? = "",
    @Json(name = "logoDataUrl") val logoDataUrl: String? = "",
    @Json(name = "appIconDataUrl") val appIconDataUrl: String? = "",
    @Json(name = "updatedAt") val updatedAt: Long? = 0L
)

@JsonClass(generateAdapter = true)
data class WelcomeCallConfigDto(
    @Json(name = "enabled") val enabled: Boolean = true,
    @Json(name = "videoId") val videoId: String = "",
    @Json(name = "videoFileName") val videoFileName: String = "",
    @Json(name = "videoMimeType") val videoMimeType: String = "video/mp4",
    @Json(name = "videoDurationSec") val videoDurationSec: Int = 30,
    @Json(name = "callDurationSec") val callDurationSec: Int = 30,
    @Json(name = "ringDurationSec") val ringDurationSec: Int = 3
)

@JsonClass(generateAdapter = true)
data class SequenceAudioDto(
    @Json(name = "storageId") val storageId: String = "",
    @Json(name = "fileName") val fileName: String = "",
    @Json(name = "mimeType") val mimeType: String = "audio/mpeg",
    @Json(name = "durationSec") val durationSec: Int = 1
)

@JsonClass(generateAdapter = true)
data class SequenceItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "type") val type: String = "text",
    @Json(name = "text") val text: String = "",
    @Json(name = "audio") val audio: SequenceAudioDto? = null
)

@JsonClass(generateAdapter = true)
data class SequenceConfigDto(
    @Json(name = "enabled") val enabled: Boolean = true,
    @Json(name = "messages") val messages: List<SequenceItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PingzaAudioDto(
    @Json(name = "storageId") val storageId: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "mimeType") val mimeType: String? = "audio/mp4",
    @Json(name = "durationSec") val durationSec: Int? = 1
)

@JsonClass(generateAdapter = true)
data class PingzaAttachmentDto(
    @Json(name = "id") val id: String? = "",
    @Json(name = "kind") val kind: String? = "file",
    @Json(name = "name") val name: String? = "Attachment",
    @Json(name = "mimeType") val mimeType: String? = "application/octet-stream",
    @Json(name = "size") val size: Long? = 0L,
    @Json(name = "url") val url: String? = ""
)

@JsonClass(generateAdapter = true)
data class PingzaMessageDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "sender") val sender: String? = "remote",
    @Json(name = "rawSender") val rawSender: String? = null,
    @Json(name = "text") val text: String? = "",
    @Json(name = "timestamp") val timestamp: Long? = null,
    @Json(name = "status") val status: String? = "sent",
    @Json(name = "audio") val audio: PingzaAudioDto? = null,
    @Json(name = "attachments") val attachments: List<PingzaAttachmentDto?>? = null,
    @Json(name = "messageKind") val messageKind: String? = "standard",
    @Json(name = "callType") val callType: String? = null,
    @Json(name = "callDurationSec") val callDurationSec: Int? = null,
    @Json(name = "callOutcome") val callOutcome: String? = null
)

@JsonClass(generateAdapter = true)
data class PingzaConversationSummaryDto(
    @Json(name = "sessionId") val sessionId: String = "",
    @Json(name = "customerLabel") val customerLabel: String = "",
    @Json(name = "lastMessageText") val lastMessageText: String = "",
    @Json(name = "lastSender") val lastSender: String = "customer",
    @Json(name = "messageCount") val messageCount: Int = 0,
    @Json(name = "unreadByAdmin") val unreadByAdmin: Int = 0,
    @Json(name = "welcomeSent") val welcomeSent: Boolean = false,
    @Json(name = "secondReplySent") val secondReplySent: Boolean = false,
    @Json(name = "thirdReplySent") val thirdReplySent: Boolean = false,
    @Json(name = "fourthReplySent") val fourthReplySent: Boolean = false,
    @Json(name = "welcomeCallUsed") val welcomeCallUsed: Boolean = false,
    @Json(name = "codePromptSent") val codePromptSent: Boolean = false,
    @Json(name = "postCodeReplySent") val postCodeReplySent: Boolean = false,
    @Json(name = "submittedCode") val submittedCode: String = "",
    @Json(name = "codeStatus") val codeStatus: String = "none",
    @Json(name = "customCallVideoId") val customCallVideoId: String = "",
    @Json(name = "customCallVideoFileName") val customCallVideoFileName: String = "",
    @Json(name = "customCallVideoMimeType") val customCallVideoMimeType: String = "video/mp4",
    @Json(name = "customCallDurationMin") val customCallDurationMin: Int = 0,
    @Json(name = "customCallUsed") val customCallUsed: Boolean = false,
    @Json(name = "lastCallAt") val lastCallAt: Long? = null,
    @Json(name = "updatedAt") val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class ConversationGetResponse(
    @Json(name = "conversation") val conversation: PingzaConversationSummaryDto? = null,
    @Json(name = "messages") val messages: List<PingzaMessageDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PostMessageRequest(
    @Json(name = "id") val id: String,
    @Json(name = "sender") val sender: String,
    @Json(name = "text") val text: String,
    @Json(name = "timestamp") val timestamp: Long,
    @Json(name = "audio") val audio: PingzaAudioDto? = null,
    @Json(name = "attachments") val attachments: List<PingzaAttachmentDto>? = null,
    @Json(name = "welcomeCallUsed") val welcomeCallUsed: Boolean? = null,
    @Json(name = "messageKind") val messageKind: String? = null,
    @Json(name = "stageField") val stageField: String? = null,
    @Json(name = "callType") val callType: String? = null,
    @Json(name = "callDurationSec") val callDurationSec: Int? = null,
    @Json(name = "callOutcome") val callOutcome: String? = null
)

@JsonClass(generateAdapter = true)
data class PostMessageResponse(
    @Json(name = "conversation") val conversation: PingzaConversationSummaryDto? = null,
    @Json(name = "message") val message: PingzaMessageDto? = null
)

@JsonClass(generateAdapter = true)
data class StatusPatchRequest(
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class CodeSubmitRequest(
    @Json(name = "code") val code: String
)

@JsonClass(generateAdapter = true)
data class LogCallRequest(
    @Json(name = "callType") val callType: String,
    @Json(name = "durationSec") val durationSec: Int,
    @Json(name = "outcome") val outcome: String
)

@JsonClass(generateAdapter = true)
data class GenericOkResponse(
    @Json(name = "ok") val ok: Boolean = true
)
