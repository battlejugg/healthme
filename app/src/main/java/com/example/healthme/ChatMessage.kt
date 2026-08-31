package com.example.healthme

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["roomId"]),
        Index(value = ["timestamp"]),
        Index(value = ["userId", "roomId", "timestamp"])
    ]
)
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val serverMessageId: Int, // 服务器端的消息ID
    val userId: Int,
    val nickname: String,
    val message: String,
    val roomId: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
