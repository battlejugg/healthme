package com.example.healthme.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 管理员注册安全测试
 * 验证系统是否正确拦截非法注册（验证码验证在 UI 层完成）
 */
@RunWith(AndroidJUnit4::class)
class AdminRegisterSecurityTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        // 重置管理员状态 - 使用与 AdminAuthMiddleware 相同的 prefs 名称和 key
        val prefs = context.getSharedPreferences("admin_auth_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("is_admin_logged_in", false)
            .remove("session_username")
            .remove("admin_usernames")
            .apply()
        // 重置中间件状态
        AdminAuthMiddleware.initialize(context)
    }

    /**
     * 测试场景1：注册新管理员
     * 预期：注册成功
     */
    @Test
    fun testRegisterNewAdmin() {
        println("\n=== 测试场景1：注册新管理员 ===")
        
        val newUsername = "newadmin"
        val newPassword = "newpass123"

        val result = AdminAuthMiddleware.registerAdmin(
            context = context,
            username = newUsername,
            password = newPassword
        )

        // 验证结果
        when (result) {
            is AdminAuthResult.Success -> {
                println("✓ 测试通过：注册新管理员成功")
            }
            is AdminAuthResult.Failure -> {
                fail("✗ 测试失败：注册应该成功，但返回：${result.message}")
            }
        }
    }

    /**
     * 测试场景2：注册已存在的用户名
     * 预期：注册失败，提示用户名已存在
     */
    @Test
    fun testRegisterWithExistingUsername() {
        println("\n=== 测试场景2：注册已存在的用户名 ===")
        
        val existingUsername = "admin"
        val password = "pass123"

        val result = AdminAuthMiddleware.registerAdmin(
            context = context,
            username = existingUsername,
            password = password
        )

        // 验证结果
        when (result) {
            is AdminAuthResult.Failure -> {
                println("✓ 测试通过：重复用户名被拦截")
                println("  错误信息：${result.message}")
                assertTrue("错误信息应提示用户名已存在", 
                    result.message.contains("已存在"))
            }
            is AdminAuthResult.Success -> {
                fail("✗ 测试失败：重复用户名不应该注册成功")
            }
        }
    }

    /**
     * 测试场景3：验证注册后可以使用新账号登录
     * 预期：注册成功后，可以使用新账号密码登录
     */
    @Test
    fun testLoginAfterRegister() {
        println("\n=== 测试场景3：注册后登录验证 ===")
        
        val newUsername = "testadmin"
        val newPassword = "testpass123"

        // 注册新管理员
        val registerResult = AdminAuthMiddleware.registerAdmin(
            context = context,
            username = newUsername,
            password = newPassword
        )

        // 确保注册成功
        assertTrue("注册应该成功", registerResult is AdminAuthResult.Success)

        // 尝试使用新账号登录
        val loginResult = AdminAuthMiddleware.login(
            context = context,
            username = newUsername,
            password = newPassword
        )

        // 验证登录结果
        when (loginResult) {
            is LoginResult.Success -> {
                println("✓ 测试通过：注册后可以使用新账号登录")
            }
            is LoginResult.Failure -> {
                fail("✗ 测试失败：注册后应该可以登录，但返回：${loginResult.message}")
            }
        }
    }

    /**
     * 测试场景4：检查管理员账号是否存在
     * 预期：默认管理员存在，不存在的账号返回失败
     */
    @Test
    fun testCheckAdminExists() {
        println("\n=== 测试场景4：检查管理员账号是否存在 ===")
        
        // 检查默认管理员
        val defaultResult = AdminAuthMiddleware.checkAdminExists(context, "admin")
        assertTrue("默认管理员应该存在", defaultResult is AdminAuthResult.Success)
        println("✓ 默认管理员 admin 存在")
        
        // 检查不存在的管理员
        val notExistResult = AdminAuthMiddleware.checkAdminExists(context, "notexist")
        assertTrue("不存在的管理员应该返回失败", notExistResult is AdminAuthResult.Failure)
        println("✓ 不存在的管理员正确返回失败")
    }

    /**
     * 测试场景5：重置密码
     * 预期：可以成功重置已存在管理员的密码
     */
    @Test
    fun testResetPassword() {
        println("\n=== 测试场景5：重置密码 ===")
        
        val username = "admin"
        val newPassword = "newpassword123"

        // 重置密码
        val resetResult = AdminAuthMiddleware.resetPassword(
            context = context,
            username = username,
            newPassword = newPassword
        )

        assertTrue("重置密码应该成功", resetResult is AdminAuthResult.Success)
        println("✓ 重置密码成功")

        // 使用新密码登录
        val loginResult = AdminAuthMiddleware.login(
            context = context,
            username = username,
            password = newPassword
        )

        assertTrue("使用新密码应该可以登录", loginResult is LoginResult.Success)
        println("✓ 使用新密码登录成功")

        // 恢复默认密码
        AdminAuthMiddleware.resetPassword(context, username, "admin123")
    }
}
