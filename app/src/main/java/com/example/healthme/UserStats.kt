package com.example.healthme

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "user_stats",
    indices = [
        Index(value = ["totalGames"]),
        Index(value = ["guandanWins"]),
        Index(value = ["game24Wins"]),
        Index(value = ["totalScore"])
    ]
)
data class UserStats(
    @PrimaryKey val userId: Int,
    val totalGames: Int = 0,
    val guandanWins: Int = 0,
    val guandanTotal: Int = 0,
    val game24Wins: Int = 0,
    val game24Total: Int = 0,
    val totalScore: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastActiveAt: Long = System.currentTimeMillis()
)
