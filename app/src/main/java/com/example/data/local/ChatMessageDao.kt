package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY createdAtMillis ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): ChatMessageEntity?

    @Query("SELECT * FROM chat_messages WHERE syncedToServer = 0 ORDER BY createdAtMillis ASC")
    suspend fun getUnsyncedMessages(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE senderRole != 'CUSTOMER' AND status != 'SEEN' ORDER BY createdAtMillis ASC")
    suspend fun getUnreadRemoteMessages(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<ChatMessageEntity>)

    @Query("UPDATE chat_messages SET status = :status, syncedToServer = :synced WHERE id = :id")
    suspend fun updateDeliveryStatus(id: String, status: String, synced: Boolean)

    @Query("UPDATE chat_messages SET status = 'SEEN' WHERE senderRole != 'CUSTOMER' AND status != 'SEEN'")
    suspend fun markAllRemoteMessagesSeen()

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}
