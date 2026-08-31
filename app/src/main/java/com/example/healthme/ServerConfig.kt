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
    private const val KEY_USE_LOAD_BALANCING = "use_load_balancing"
    
    // 生产环境默认服务器地址，部署时请替换为实际域名
    private const val DEFAULT_SERVER_URL = "https://your-domain.com"
    
    // 多实例配置（直连模式 - 多机部署）
    // 服务器 A: 10.0.2.2（当前电脑）
    // 服务器 B: 待配置（第二台电脑）
    private val BACKEND_INSTANCES = listOf(
        // 服务器 A（10.0.2.2）- 8 个实例
        "http://10.0.2.2:9090",
        "http://10.0.2.2:9091",
        "http://10.0.2.2:9092",
        "http://10.0.2.2:9093",
        "http://10.0.2.2:9094",
        "http://10.0.2.2:9095",
        "http://10.0.2.2:9096",
        "http://10.0.2.2:9097"
        // 服务器 B 的实例待添加
    )
    
    // 轮询计数器（用于简单轮询负载均衡）
    private var roundRobinCounter = 0
    
    private lateinit var prefs: SharedPreferences
    
    fun initialize(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    /**
     * 获取当前服务器地址
     */
    fun getServerUrl(): String {
        if (!::prefs.isInitialized) {
            return DEFAULT_SERVER_URL
        }
        
        // 检查是否启用负载均衡
        val useLoadBalancing = prefs.getBoolean(KEY_USE_LOAD_BALANCING, false)
        if (useLoadBalancing && BACKEND_INSTANCES.isNotEmpty()) {
            return getLoadBalancedUrl()
        }
        
        return prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
    }
    
    /**
     * 获取负载均衡的服务器地址（轮询策略）
     */
    @Synchronized
    private fun getLoadBalancedUrl(): String {
        val index = roundRobinCounter % BACKEND_INSTANCES.size
        roundRobinCounter++
        return BACKEND_INSTANCES[index]
    }
    
    /**
     * 启用/禁用负载均衡模式
     */
    fun setLoadBalancing(enabled: Boolean) {
        if (::prefs.isInitialized) {
            prefs.edit().putBoolean(KEY_USE_LOAD_BALANCING, enabled).apply()
        }
    }
    
    /**
     * 检查是否启用负载均衡
     */
    fun isLoadBalancingEnabled(): Boolean {
        if (!::prefs.isInitialized) {
            return false
        }
        return prefs.getBoolean(KEY_USE_LOAD_BALANCING, false)
    }
    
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
