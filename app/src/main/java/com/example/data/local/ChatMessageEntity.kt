package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SenderRole {
    CUSTOMER,
    REMOTE,
    WELCOME
}

enum class MessageStatus {
    QUEUED,
    SENT,
    DELIVERED,
    SEEN
}

enum class AttachmentType {
    IMAGE,
    FILE
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val senderRole: String,
    val body: String,
    val attachmentUri: String? = null,
    val attachmentName: String? = null,
    val attachmentMimeType: String? = null,
    val attachmentType: String? = null,
    val attachmentSizeBytes: Long = 0L,
    val audioStorageId: String? = null,
    val audioUrl: String? = null,
    val audioMimeType: String? = null,
    val audioDurationSec: Int = 0,
    val messageKind: String = "standard",
    val callType: String? = null,
    val callDurationSec: Int? = null,
    val callOutcome: String? = null,
    val status: String = MessageStatus.QUEUED.name,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val syncedToServer: Boolean = false
)
