package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 超级管理员实体
 * 用于管理超级管理员账号和验证码
 */
@Entity(tableName = "super_admins")
data class SuperAdmin(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val phone: String,                    // 超级管理员手机号
    val isVerified: Boolean = false,      // 是否已验证
    val createdAt: Long = System.currentTimeMillis()
)
