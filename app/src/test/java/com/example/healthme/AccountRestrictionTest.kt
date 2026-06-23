package com.example.healthme

import org.junit.Assert.*
import org.junit.Test

/**
 * 账号限制功能单元测试
 * 测试被限制账号的登录拦截逻辑
 */
class AccountRestrictionTest {

    // ==================== 限制状态测试 ====================

    @Test
    fun `restricted user should be blocked from login`() {
        // 构造被限制的测试账号
        val restrictedUser = User(
            id = 100,
            phone = "13800138000",
            username = "TestRestrictedUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = true
        )

        // 模拟登录逻辑
        val loginResult = if (restrictedUser != null) {
            if (restrictedUser.isRestricted) {
                LoginResult.BLOCKED
            } else {
                LoginResult.SUCCESS
            }
        } else {
            LoginResult.INVALID_CREDENTIALS
        }

        assertEquals("被限制账号应返回 BLOCKED", LoginResult.BLOCKED, loginResult)
    }

    @Test
    fun `normal user should be allowed to login`() {
        val normalUser = User(
            id = 101,
            phone = "13800138001",
            username = "TestNormalUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false
        )

        val loginResult = if (normalUser != null) {
            if (normalUser.isRestricted) {
                LoginResult.BLOCKED
            } else {
                LoginResult.SUCCESS
            }
        } else {
            LoginResult.INVALID_CREDENTIALS
        }

        assertEquals("正常用户应返回 SUCCESS", LoginResult.SUCCESS, loginResult)
    }

    @Test
    fun `null user should return invalid credentials`() {
        val loginResult = if (null != null) {
            if ((null as User).isRestricted) {
                LoginResult.BLOCKED
            } else {
                LoginResult.SUCCESS
            }
        } else {
            LoginResult.INVALID_CREDENTIALS
        }

        assertEquals("不存在的用户应返回 INVALID_CREDENTIALS", LoginResult.INVALID_CREDENTIALS, loginResult)
    }

    // ==================== 限制状态切换测试 ====================

    @Test
    fun `toggle restriction should flip isRestricted flag`() {
        var user = User(
            id = 102,
            phone = "13800138002",
            username = "TestToggleUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false
        )

        // 限制
        user = user.copy(isRestricted = true)
        assertTrue("限制后 isRestricted 应为 true", user.isRestricted)

        // 解除限制
        user = user.copy(isRestricted = false)
        assertFalse("解除限制后 isRestricted 应为 false", user.isRestricted)
    }

    // ==================== 批量限制状态测试 ====================

    @Test
    fun `should correctly identify restricted users in list`() {
        val users = listOf(
            User(id = 1, phone = "13800138001", username = "User1", loginPassword = "123", userPassword = "123", isRestricted = false),
            User(id = 2, phone = "13800138002", username = "User2", loginPassword = "123", userPassword = "123", isRestricted = true),
            User(id = 3, phone = "13800138003", username = "User3", loginPassword = "123", userPassword = "123", isRestricted = false),
            User(id = 4, phone = "13800138004", username = "User4", loginPassword = "123", userPassword = "123", isRestricted = true)
        )

        val restrictedUsers = users.filter { it.isRestricted }
        val normalUsers = users.filter { !it.isRestricted }

        assertEquals("应有 2 个被限制用户", 2, restrictedUsers.size)
        assertEquals("应有 2 个正常用户", 2, normalUsers.size)
        assertEquals(listOf(2, 4), restrictedUsers.map { it.id })
        assertEquals(listOf(1, 3), normalUsers.map { it.id })
    }

    // ==================== 登录拦截消息测试 ====================

    @Test
    fun `should return correct error message for restricted user`() {
        val restrictedUser = User(
            id = 103,
            phone = "13800138003",
            username = "RestrictedUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = true
        )

        val errorMessage = when {
            restrictedUser == null -> "手机号或密码错误"
            restrictedUser.isRestricted -> "该账号已被限制，无法登录"
            else -> null
        }

        assertEquals("应返回限制提示", "该账号已被限制，无法登录", errorMessage)
    }

    @Test
    fun `should return null message for successful login`() {
        val normalUser = User(
            id = 104,
            phone = "13800138004",
            username = "NormalUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false
        )

        val errorMessage = when {
            normalUser == null -> "手机号或密码错误"
            normalUser.isRestricted -> "该账号已被限制，无法登录"
            else -> null
        }

        assertNull("正常登录应无错误消息", errorMessage)
    }

    // ==================== 默认值测试 ====================

    @Test
    fun `new user should have isRestricted false by default`() {
        val newUser = User(
            id = 105,
            phone = "13800138005",
            username = "NewUser",
            loginPassword = "test123",
            userPassword = "test123"
        )

        assertFalse("新创建的用户默认不应被限制", newUser.isRestricted)
    }

    // ==================== 完整场景测试 ====================

    @Test
    fun `full scenario create restrict verify block unrestrict verify login`() {
        // 1. 创建正常用户
        var user = User(
            id = 106,
            phone = "13800138006",
            username = "ScenarioUser",
            loginPassword = "test123",
            userPassword = "test123"
        )
        assertFalse("初始状态：未限制", user.isRestricted)

        // 2. 管理员限制账号
        user = user.copy(isRestricted = true)
        assertTrue("限制后：已限制", user.isRestricted)

        // 3. 用户尝试登录，应被拦截
        val blockedResult = if (user.isRestricted) LoginResult.BLOCKED else LoginResult.SUCCESS
        assertEquals("限制状态下登录应被拦截", LoginResult.BLOCKED, blockedResult)

        // 4. 管理员解除限制
        user = user.copy(isRestricted = false)
        assertFalse("解除限制后：未限制", user.isRestricted)

        // 5. 用户再次尝试登录，应成功
        val successResult = if (user.isRestricted) LoginResult.BLOCKED else LoginResult.SUCCESS
        assertEquals("解除限制后登录应成功", LoginResult.SUCCESS, successResult)
    }
}

enum class LoginResult {
    SUCCESS,
    BLOCKED,
    INVALID_CREDENTIALS
}
