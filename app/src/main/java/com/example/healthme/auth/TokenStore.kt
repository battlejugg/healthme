package com.example.healthme.auth

import android.content.Context
import android.content.SharedPreferences

/**
 * 后端 JWT token 持久化（登录/注册成功时写入）
 *
 * 积分等需要鉴权的后端 API 统一从这里取 token；
 * 本地 Room 兜底登录（无后端 token）时 token 为空，相关页面显示离线提示。
 */
object TokenStore {
    private const val PREFS_NAME = "healthme_token"
    private const val KEY_TOKEN = "server_token"
    private const val KEY_USER_ID = "server_user_id"
    private const val KEY_IS_ADMIN = "server_is_admin"

    private lateinit var prefs: SharedPreferences

    fun initialize(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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

    /** 后端 JWT 中的 isAdmin（代录交费入口的权限依据） */
    fun isAdmin(): Boolean =
        if (::prefs.isInitialized) prefs.getBoolean(KEY_IS_ADMIN, false) else false
}
