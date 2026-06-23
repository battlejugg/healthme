package com.example.healthme

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 账号限制功能集成测试
 * 在真实 Room 数据库环境中验证限制逻辑
 */
@RunWith(AndroidJUnit4::class)
class AccountRestrictionIntegrationTest {

    private lateinit var db: AppDatabase
    private lateinit var userDao: UserDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        userDao = db.userDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    // ==================== 基础限制功能测试 ====================

    @Test
    fun createRestrictedUser_verifyCannotLogin() = runBlocking {
        val restrictedUser = User(
            phone = "13800138001",
            username = "RestrictedUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = true
        )
        userDao.register(restrictedUser)

        val loginResult = userDao.login("13800138001", "test123")

        assertNotNull("应能查到用户", loginResult)
        assertTrue("用户应被限制", loginResult!!.isRestricted)
        assertEquals("用户手机号应匹配", "13800138001", loginResult.phone)
    }

    @Test
    fun createNormalUser_verifyCanLogin() = runBlocking {
        val normalUser = User(
            phone = "13800138002",
            username = "NormalUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false
        )
        userDao.register(normalUser)

        val loginResult = userDao.login("13800138002", "test123")

        assertNotNull("应能查到用户", loginResult)
        assertFalse("用户不应被限制", loginResult!!.isRestricted)
    }

    @Test
    fun wrongPassword_shouldReturnNull() = runBlocking {
        val user = User(
            phone = "13800138003",
            username = "TestUser",
            loginPassword = "correct123",
            userPassword = "test123",
            isRestricted = false
        )
        userDao.register(user)

        val loginResult = userDao.login("13800138003", "wrong123")

        assertNull("错误密码应返回 null", loginResult)
    }

    // ==================== 限制状态切换测试 ====================

    @Test
    fun toggleRestriction_verifyDatabaseUpdate() = runBlocking {
        val user = User(
            phone = "13800138004",
            username = "ToggleUser",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false
        )
        userDao.register(user)

        val dbUser = userDao.findByPhone("13800138004")
        assertNotNull("应能查到用户", dbUser)
        val userId = dbUser!!.id
        assertFalse("初始状态：未限制", dbUser.isRestricted)

        userDao.updateUserRestriction(userId, true)
        var updatedUser = userDao.getUserById(userId)
        assertTrue("限制后：已限制", updatedUser!!.isRestricted)

        userDao.updateUserRestriction(userId, false)
        updatedUser = userDao.getUserById(userId)
        assertFalse("解除限制后：未限制", updatedUser!!.isRestricted)
    }

    @Test
    fun isUserRestricted_verifyCorrectStatus() = runBlocking {
        userDao.register(
            User(
                phone = "13800138005",
                username = "NormalUser2",
                loginPassword = "test123",
                userPassword = "test123",
                isRestricted = false
            )
        )
        userDao.register(
            User(
                phone = "13800138006",
                username = "RestrictedUser2",
                loginPassword = "test123",
                userPassword = "test123",
                isRestricted = true
            )
        )

        val normalUser = userDao.findByPhone("13800138005")
        val restrictedUser = userDao.findByPhone("13800138006")

        val normalRestricted = userDao.isUserRestricted(normalUser!!.id)
        val restrictedRestricted = userDao.isUserRestricted(restrictedUser!!.id)

        assertFalse("正常用户应返回 false", normalRestricted!!)
        assertTrue("被限制用户应返回 true", restrictedRestricted!!)
    }

    // ==================== 批量操作测试 ====================

    @Test
    fun batchRestriction_verifyAllUsersUpdated() = runBlocking {
        // 创建 5 个用户
        for (i in 1..5) {
            userDao.register(
                User(
                    phone = "1380013801$i",
                    username = "BatchUser$i",
                    loginPassword = "test123",
                    userPassword = "test123",
                    isRestricted = false
                )
            )
        }

        // 获取所有用户 ID
        val allUsers = userDao.getAllUsers() ?: emptyList()
        assertEquals("应有 5 个用户", 5, allUsers.size)

        // 批量限制前 3 个用户
        for (i in 0..2) {
            userDao.updateUserRestriction(allUsers[i].id, true)
        }

        // 验证所有用户状态
        val updatedUsers = userDao.getAllUsers() ?: emptyList()
        val restrictedUsers = updatedUsers.filter { it.isRestricted }
        val normalUsers = updatedUsers.filter { !it.isRestricted }

        assertEquals("应有 3 个被限制用户", 3, restrictedUsers.size)
        assertEquals("应有 2 个正常用户", 2, normalUsers.size)
    }

    // ==================== 边界情况测试 ====================

    @Test
    fun restrictNonExistentUser_shouldNotCrash() = runBlocking {
        userDao.updateUserRestriction(99999, true)
        assertTrue("限制不存在的用户不应崩溃", true)
    }

    @Test
    fun loginWithEmptyPhone_shouldReturnNull() = runBlocking {
        val loginResult = userDao.login("", "test123")
        assertNull("空手机号应返回 null", loginResult)
    }

    @Test
    fun loginWithEmptyPassword_shouldReturnNull() = runBlocking {
        userDao.register(
            User(
                phone = "13800138007",
                username = "TestUser3",
                loginPassword = "test123",
                userPassword = "test123",
                isRestricted = false
            )
        )

        val loginResult = userDao.login("13800138007", "")
        assertNull("空密码应返回 null", loginResult)
    }

    @Test
    fun userWithDefaultRestrictionStatus_shouldBeFalse() = runBlocking {
        userDao.register(
            User(
                phone = "13800138008",
                username = "DefaultUser",
                loginPassword = "test123",
                userPassword = "test123"
            )
        )

        val dbUser = userDao.findByPhone("13800138008")
        assertNotNull("应能查到用户", dbUser)
        assertFalse("默认 isRestricted 应为 false", dbUser!!.isRestricted)
    }

    // ==================== 完整场景测试 ====================

    @Test
    fun fullScenario_createRestrictLoginUnrestrictLogin() = runBlocking {
        userDao.register(
            User(
                phone = "13800138009",
                username = "ScenarioUser",
                loginPassword = "test123",
                userPassword = "test123",
                isRestricted = false
            )
        )

        val user = userDao.findByPhone("13800138009")
        assertNotNull("应能查到用户", user)
        val userId = user!!.id

        // 正常登录应成功
        var loginResult = userDao.login("13800138009", "test123")
        assertNotNull("正常登录应成功", loginResult)
        assertFalse("正常登录用户不应被限制", loginResult!!.isRestricted)

        // 管理员限制账号
        userDao.updateUserRestriction(userId, true)

        // 被限制后登录应返回被限制的用户
        loginResult = userDao.login("13800138009", "test123")
        assertNotNull("被限制用户登录应能查到用户", loginResult)
        assertTrue("被限制用户登录应返回 isRestricted=true", loginResult!!.isRestricted)

        // 管理员解除限制
        userDao.updateUserRestriction(userId, false)

        // 解除限制后登录应成功
        loginResult = userDao.login("13800138009", "test123")
        assertNotNull("解除限制后登录应成功", loginResult)
        assertFalse("解除限制后用户不应被限制", loginResult!!.isRestricted)
    }

    @Test
    fun multipleUsers_restrictSome_verifyLoginBehavior() = runBlocking {
        // 创建 10 个用户，每 3 个限制一个
        for (i in 1..10) {
            userDao.register(
                User(
                    phone = "138001381$i",
                    username = "MultiUser$i",
                    loginPassword = "test123",
                    userPassword = "test123",
                    isRestricted = i % 3 == 0
                )
            )
        }

        // 验证所有用户登录行为
        val allUsers = userDao.getAllUsers() ?: emptyList()
        assertEquals("应有 10 个用户", 10, allUsers.size)

        for (user in allUsers) {
            val loginResult = userDao.login(user.phone, "test123")
            assertNotNull("所有用户都应能查到", loginResult)
            assertEquals(
                "用户 ${user.username} 的限制状态应匹配",
                user.isRestricted,
                loginResult!!.isRestricted
            )
        }

        // 统计被限制用户数量
        val restrictedCount = allUsers.count { it.isRestricted }
        assertEquals("每 3 个限制一个，应有 3 个被限制", 3, restrictedCount)
    }
}
