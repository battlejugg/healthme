package com.example.healthme

import android.content.Context
import android.content.SharedPreferences

/**
 * 服务器配置管理器
 * 支持动态配置服务器地址，便于部署到不同环境
 */
object ServerConfig {
    private const val PREFS_NAME = "healthme_server_config"
    private const val KEY_SERVER_URL = "server_url"

    /**
     * 默认后端地址由构建类型决定（见 app/build.gradle.kts 的 buildConfigField SERVER_URL）：
     *  - debug  ：本机局域网地址 http://10.0.2.2:9090
     *  - release：正式域名 https://your-domain.com（发布前替换）
     * 后端房间状态保存在单实例内存中，认证与 WebSocket 均必须固定同一实例，不做多实例轮询。
     */
    private val DEFAULT_SERVER_URL: String = BuildConfig.SERVER_URL

    private lateinit var prefs: SharedPreferences

    fun initialize(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * 获取当前服务器地址（用户可在设置页覆盖，否则用构建默认值）
     */
    fun getServerUrl(): String {
        if (!::prefs.isInitialized) {
            return DEFAULT_SERVER_URL
        }
        return prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
    }

    /**
     * 权威服务器地址。认证、验证码、WebSocket 等强一致性操作统一使用它，
     * 保证打到同一实例（单实例部署下与 getServerUrl() 等价）。
     */
    fun getPrimaryServerUrl(): String = getServerUrl()

    /**
     * 设置服务器地址
     */
    fun setServerUrl(url: String) {
        if (::prefs.isInitialized) {
            prefs.edit().putString(KEY_SERVER_URL, url).apply()
        }
    }

    /**
     * 重置为默认服务器地址
     */
    fun resetToDefault() {
        if (::prefs.isInitialized) {
            prefs.edit().remove(KEY_SERVER_URL).apply()
        }
    }

    /**
     * 验证服务器地址格式是否有效
     */
    fun isValidUrl(url: String): Boolean {
        return url.isNotBlank() && (url.startsWith("http://") || url.startsWith("https://"))
    }
}
