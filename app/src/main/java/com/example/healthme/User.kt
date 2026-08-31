package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users", indices = [androidx.room.Index(value = ["username"], unique = true)])
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val phone: String,
    val username: String,
    val loginPassword: String,
    val userPassword: String,
    val securityQuestion: String = "",
    val securityAnswer: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val isRestricted: Boolean = false,
    val isPaidUser: Boolean = false  // 付费用户标识
)
