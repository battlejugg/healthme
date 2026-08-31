package com.example.healthme

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "game_record",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["timestamp"]),
        Index(value = ["userId", "timestamp"])
    ]
)
data class GameRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val gameType: String, // "guandan" or "game24"
    val gameMode: String, // "single" or "multiplayer"
    val result: String, // "win", "lose", "timeout"
    val score: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)
