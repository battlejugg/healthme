package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_info")
data class UserInfo(
    @PrimaryKey val userId: Int,
    val height: Float = 0f,
    val weight: Float = 0f
)
