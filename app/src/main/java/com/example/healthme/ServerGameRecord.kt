package com.example.healthme

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "server_game_records",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["timestamp"]),
        Index(value = ["userId", "timestamp"])
    ]
)
data class ServerGameRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val serverRecordId: Int, // 服务器端的记录ID
    val userId: Int,
    val gameType: String, // "guandan" or "game24"
    val gameMode: String, // "multiplayer"
    val result: String, // "win" or "lose"
    val score: Int = 0,
    val roomId: String = "",
    val players: String = "", // JSON string of players
    val timestamp: Long = System.currentTimeMillis()
)
