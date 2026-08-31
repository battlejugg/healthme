package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<ChatMessage>)

    @Query("SELECT * FROM chat_messages WHERE userId = :userId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getMessages(userId: Int, limit: Int = 100): List<ChatMessage>

    @Query("SELECT * FROM chat_messages WHERE roomId = :roomId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getMessagesByRoom(roomId: String, limit: Int = 100): List<ChatMessage>

    @Query("SELECT * FROM chat_messages WHERE userId = :userId AND roomId = :roomId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getMessagesByUserAndRoom(userId: Int, roomId: String, limit: Int = 100): List<ChatMessage>

    @Query("SELECT MAX(serverMessageId) FROM chat_messages WHERE userId = :userId")
    suspend fun getMaxServerMessageId(userId: Int): Int?

    @Query("DELETE FROM chat_messages WHERE userId = :userId")
    suspend fun clearUserMessages(userId: Int)

    @Query("DELETE FROM chat_messages WHERE timestamp < :beforeTimestamp")
    suspend fun deleteOldMessages(beforeTimestamp: Long)
}
