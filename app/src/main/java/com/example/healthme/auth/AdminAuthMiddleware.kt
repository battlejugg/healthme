package com.example.healthme.auth

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Admin authentication middleware
 * Handles admin login verification and session management
 */
object AdminAuthMiddleware {
    
    private const val PREFS_NAME = "admin_auth_prefs"
    private const val KEY_IS_ADMIN = "is_admin_logged_in"
    private const val KEY_SESSION_USERNAME = "session_username"
    private const val KEY_ADMIN_USERNAMES = "admin_usernames"  // 逗号分隔的所有管理员账号
    private const val KEY_ADMIN_PASSWORD_PREFIX = "admin_pwd_"  // 每个管理员的密码 key: admin_pwd_<username>
    
    // Default admin credentials
    private const val DEFAULT_ADMIN_USERNAME = "admin"
    private const val DEFAULT_ADMIN_PASSWORD = "admin123"
    
    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()
    
    /**
     * Initialize authentication state from SharedPreferences
     */
    fun initialize(context: Context) {
        val prefs = getPrefs(context)
        
        // 确保默认管理员存在
        ensureDefaultAdmin(prefs)
        
        val isLoggedIn = prefs.getBoolean(KEY_IS_ADMIN, false)
        val username = prefs.getString(KEY_SESSION_USERNAME, null)
        
        _authState.value = if (isLoggedIn && username != null) {
            AuthState.Authenticated(username)
        } else {
            AuthState.Unauthenticated
        }
    }
    
    /**
     * 确保默认管理员账号存在
     */
    private fun ensureDefaultAdmin(prefs: SharedPreferences) {
        val usernames = getAdminUsernames(prefs)
        if (DEFAULT_ADMIN_USERNAME !in usernames) {
            usernames.add(DEFAULT_ADMIN_USERNAME)
            saveAdminUsernames(prefs, usernames)
            // 设置默认密码（如果还没有的话）
            if (prefs.getString(KEY_ADMIN_PASSWORD_PREFIX + DEFAULT_ADMIN_USERNAME, null) == null) {
                prefs.edit()
                    .putString(KEY_ADMIN_PASSWORD_PREFIX + DEFAULT_ADMIN_USERNAME, DEFAULT_ADMIN_PASSWORD)
                    .apply()
            }
        }
    }
    
    /**
     * 获取所有管理员账号列表
     */
    private fun getAdminUsernames(prefs: SharedPreferences): MutableSet<String> {
        val raw = prefs.getString(KEY_ADMIN_USERNAMES, "") ?: ""
        return if (raw.isBlank()) mutableSetOf() else raw.split(",").toMutableSet()
    }
    
    /**
     * 保存管理员账号列表
     */
    private fun saveAdminUsernames(prefs: SharedPreferences, usernames: Set<String>) {
        prefs.edit()
            .putString(KEY_ADMIN_USERNAMES, usernames.joinToString(","))
            .apply()
    }
    
    /**
     * 检查用户名是否是已注册的管理员
     */
    private fun isAdminUsername(prefs: SharedPreferences, username: String): Boolean {
        return getAdminUsernames(prefs).contains(username)
    }
    
    /**
     * 获取管理员存储的密码
     */
    private fun getStoredPassword(prefs: SharedPreferences, username: String): String? {
        return prefs.getString(KEY_ADMIN_PASSWORD_PREFIX + username, null)
    }
    
    /**
     * Attempt to login with credentials
     */
    fun login(context: Context, username: String, password: String): LoginResult {
        val prefs = getPrefs(context)
        ensureDefaultAdmin(prefs)
        
        // 检查是否是管理员
        if (!isAdminUsername(prefs, username)) {
            return LoginResult.Failure("用户名或密码错误")
        }
        
        val storedPassword = getStoredPassword(prefs, username)
        if (password != storedPassword) {
            return LoginResult.Failure("用户名或密码错误")
        }
        
        // Save session state
        prefs.edit()
            .putBoolean(KEY_IS_ADMIN, true)
            .putString(KEY_SESSION_USERNAME, username)
            .apply()
        
        _authState.value = AuthState.Authenticated(username)
        
        return LoginResult.Success
    }
    
    /**
     * Check if admin account exists (用于忘记密码流程)
     */
    fun checkAdminExists(context: Context, username: String): AdminAuthResult {
        val prefs = getPrefs(context)
        ensureDefaultAdmin(prefs)
        
        if (isAdminUsername(prefs, username)) {
            return AdminAuthResult.Success
        }
        
        return AdminAuthResult.Failure("管理员账号不存在")
    }
    
    /**
     * Reset admin password
     */
    fun resetPassword(context: Context, username: String, newPassword: String): AdminAuthResult {
        val prefs = getPrefs(context)
        ensureDefaultAdmin(prefs)
        
        if (!isAdminUsername(prefs, username)) {
            return AdminAuthResult.Failure("管理员账号不存在")
        }
        
        // Update password
        prefs.edit()
            .putString(KEY_ADMIN_PASSWORD_PREFIX + username, newPassword)
            .apply()
        
        return AdminAuthResult.Success
    }
    
    /**
     * Register new admin account (验证码验证在 UI 层完成)
     */
    fun registerAdmin(context: Context, username: String, password: String): AdminAuthResult {
        val prefs = getPrefs(context)
        
        // Check if username already exists
        if (isAdminUsername(prefs, username)) {
            return AdminAuthResult.Failure("用户名已存在")
        }
        
        // Add new admin
        val usernames = getAdminUsernames(prefs)
        usernames.add(username)
        saveAdminUsernames(prefs, usernames)
        
        prefs.edit()
            .putString(KEY_ADMIN_PASSWORD_PREFIX + username, password)
            .apply()
        
        return AdminAuthResult.Success
    }
    
    /**
     * Logout admin user
     */
    fun logout(context: Context) {
        val prefs = getPrefs(context)
        prefs.edit()
            .putBoolean(KEY_IS_ADMIN, false)
            .remove(KEY_SESSION_USERNAME)
            .apply()
        
        _authState.value = AuthState.Unauthenticated
    }
    
    /**
     * Check if admin is currently authenticated
     */
    fun isAuthenticated(): Boolean {
        return _authState.value is AuthState.Authenticated
    }
    
    /**
     * Get current admin username if authenticated
     */
    fun getCurrentUsername(): String? {
        return (_authState.value as? AuthState.Authenticated)?.username
    }
    
    /**
     * 获取所有管理员账号（用于管理员面板显示）
     */
    fun getAllAdminUsernames(context: Context): List<String> {
        val prefs = getPrefs(context)
        return getAdminUsernames(prefs).toList()
    }
    
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
}

/**
 * Authentication state sealed class
 */
sealed class AuthState {
    object Unauthenticated : AuthState()
    data class Authenticated(val username: String) : AuthState()
}

/**
 * Login result sealed class
 */
sealed class LoginResult {
    object Success : LoginResult()
    data class Failure(val message: String) : LoginResult()
}

/**
 * Admin authentication result sealed class
 */
sealed class AdminAuthResult {
    object Success : AdminAuthResult()
    data class Failure(val message: String) : AdminAuthResult()
}
