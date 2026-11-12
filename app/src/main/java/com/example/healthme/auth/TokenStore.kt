package com.example.healthme.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * 后端 JWT token 持久化（登录/注册成功时写入）
 *
 * 使用 EncryptedSharedPreferences（AES256-GCM 主密钥）加密落盘，
 * 避免 token 等敏感信息以明文存储。
 * 积分等需要鉴权的后端 API 统一从这里取 token；
 * 本地 Room 兜底登录（无后端 token）时 token 为空，相关页面显示离线提示。
 */
object TokenStore {
    private const val PREFS_NAME = "healthme_token_encrypted"
    private const val LEGACY_PREFS_NAME = "healthme_token"
    private const val KEY_TOKEN = "server_token"
    private const val KEY_USER_ID = "server_user_id"
    private const val KEY_IS_ADMIN = "server_is_admin"

    private lateinit var prefs: SharedPreferences

    fun initialize(context: Context) {
        // 清除旧版明文存储（升级后用户需重新登录一次）
        context.deleteSharedPreferences(LEGACY_PREFS_NAME)
        if (::prefs.isInitialized) return
        // security-crypto 1.0.0 API：MasterKeys 生成 AES256-GCM 主密钥（存于 Android Keystore）
        prefs = EncryptedSharedPreferences.create(
            PREFS_NAME,
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context.applicationContext,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun save(token: String, serverUserId: Int, isAdmin: Boolean) {
        if (!::prefs.isInitialized) return
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putInt(KEY_USER_ID, serverUserId)
            .putBoolean(KEY_IS_ADMIN, isAdmin)
            .apply()
    }

    fun clear() {
        if (!::prefs.isInitialized) return
        prefs.edit().clear().apply()
    }

    fun getToken(): String =
        if (::prefs.isInitialized) prefs.getString(KEY_TOKEN, "") ?: "" else ""

    fun hasToken(): Boolean = getToken().isNotEmpty()

    /** 后端用户 id（与本地 Room id 不同源，积分 API 一律用后端 id） */
    fun getServerUserId(): Int =
        if (::prefs.isInitialized) prefs.getInt(KEY_USER_ID, 0) else 0

    /** 后端 JWT 中的 isAdmin（管理后台入口的权限依据） */
    fun isAdmin(): Boolean =
        if (::prefs.isInitialized) prefs.getBoolean(KEY_IS_ADMIN, false) else false
}
