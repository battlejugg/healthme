package com.example.healthme

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * 头像 Flow 响应式更新测试
 * 
 * 模拟 ContactScreen 中 getUsersByIdsFlow 的行为：
 * 当数据库中的头像数据变化时，Flow 自动发射新数据，UI 自动刷新。
 * 
 * 这个测试验证了 Flow 响应式查询的核心逻辑，
 * 不依赖 Room 数据库，使用 MutableStateFlow 模拟数据源。
 */
class AvatarFlowReactiveTest {

    /**
     * 模拟 UserDao 的 Flow 查询
     * 使用 MutableStateFlow 模拟 Room 的 Flow 查询行为
     */
    class MockUserDao {
        private val usersFlow = MutableStateFlow<List<User>>(emptyList())

        fun getUsersByIdsFlow(ids: List<Int>): Flow<List<User>> {
            return usersFlow
        }

        suspend fun insertUser(user: User) {
            val current = usersFlow.value.toMutableList()
            current.add(user)
            usersFlow.value = current
        }

        suspend fun updateAvatar(userId: Int, avatarUrl: String) {
            val current = usersFlow.value.toMutableList()
            val index = current.indexOfFirst { it.id == userId }
            if (index >= 0) {
                current[index] = current[index].copy(avatarUrl = avatarUrl)
                usersFlow.value = current
            }
        }

        suspend fun updatePassword(phone: String, newPassword: String) {
            val current = usersFlow.value.toMutableList()
            val index = current.indexOfFirst { it.phone == phone }
            if (index >= 0) {
                current[index] = current[index].copy(loginPassword = newPassword)
                usersFlow.value = current
            }
        }
    }

    @Test
    fun `Flow query should emit initial data without avatars`() = runTest {
        val mockDao = MockUserDao()
        mockDao.insertUser(User(
            id = 1, phone = "13800001111", username = "TestUser1",
            loginPassword = "test123", userPassword = "test123", email = "test1@example.com"
        ))

        val result = mockDao.getUsersByIdsFlow(listOf(1)).first()

        assertEquals("应返回 1 个用户", 1, result.size)
        assertEquals("头像应为空", "", result[0].avatarUrl)
    }

    @Test
    fun `Flow query should emit updated data after avatar update`() = runTest {
        val mockDao = MockUserDao()
        mockDao.insertUser(User(
            id = 2, phone = "13800002222", username = "TestUser2",
            loginPassword = "test123", userPassword = "test123", email = "test2@example.com"
        ))

        // 收集 Flow 的前 2 次发射
        val emissions = mutableListOf<List<User>>()
        val job = launch {
            mockDao.getUsersByIdsFlow(listOf(2))
                .take(2)
                .toList(emissions)
        }

        // 等待初始发射
        delay(100)

        // 更新头像
        mockDao.updateAvatar(2, "https://picsum.photos/200")

        // 等待 Flow 完成
        job.join()

        assertEquals("应有 2 次发射", 2, emissions.size)
        assertEquals("第一次发射头像应为空", "", emissions[0][0].avatarUrl)
        assertEquals("第二次发射头像应已更新", "https://picsum.photos/200", emissions[1][0].avatarUrl)
    }

    @Test
    fun `Flow query should handle multiple users avatar updates`() = runTest {
        val mockDao = MockUserDao()
        val users = listOf(
            User(id = 3, phone = "13800003333", username = "User3", loginPassword = "test123", userPassword = "test123", email = "user3@example.com"),
            User(id = 4, phone = "13800004444", username = "User4", loginPassword = "test123", userPassword = "test123", email = "user4@example.com"),
            User(id = 5, phone = "13800005555", username = "User5", loginPassword = "test123", userPassword = "test123", email = "user5@example.com")
        )
        users.forEach { mockDao.insertUser(it) }

        // 收集 Flow 发射
        val emissions = mutableListOf<List<User>>()
        val job = launch {
            mockDao.getUsersByIdsFlow(listOf(3, 4, 5))
                .take(4)
                .toList(emissions)
        }

        delay(100)

        // 逐个更新头像
        mockDao.updateAvatar(3, "https://picsum.photos/seed/user1/200")
        delay(50)
        mockDao.updateAvatar(4, "https://picsum.photos/seed/user2/200")
        delay(50)
        mockDao.updateAvatar(5, "https://picsum.photos/seed/user3/200")

        job.join()

        assertEquals("应有 4 次发射（初始 + 3 次更新）", 4, emissions.size)

        // 验证第一次所有头像为空
        assertTrue("第一次所有头像应为空", emissions[0].all { it.avatarUrl.isEmpty() })

        // 验证最后一次所有头像已更新
        val lastEmission = emissions[3]
        assertEquals("User3 头像应已更新", "https://picsum.photos/seed/user1/200", lastEmission[0].avatarUrl)
        assertEquals("User4 头像应已更新", "https://picsum.photos/seed/user2/200", lastEmission[1].avatarUrl)
        assertEquals("User5 头像应已更新", "https://picsum.photos/seed/user3/200", lastEmission[2].avatarUrl)
    }

    @Test
    fun `Flow query should emit when any user data changes`() = runTest {
        val mockDao = MockUserDao()
        mockDao.insertUser(User(
            id = 6, phone = "13800006666", username = "TestUser6",
            loginPassword = "test123", userPassword = "test123", email = "test6@example.com"
        ))

        // 收集 Flow 发射
        val emissions = mutableListOf<List<User>>()
        val job = launch {
            mockDao.getUsersByIdsFlow(listOf(6))
                .take(3)
                .toList(emissions)
        }

        delay(100)

        // 更新密码（非头像字段）
        mockDao.updatePassword("13800006666", "newpassword123")
        delay(50)

        // 更新头像
        mockDao.updateAvatar(6, "https://picsum.photos/200")

        job.join()

        assertEquals("应有 3 次发射（初始 + 密码更新 + 头像更新）", 3, emissions.size)
        assertEquals("第二次发射头像仍应为空", "", emissions[1][0].avatarUrl)
        assertEquals("第三次发射头像应已更新", "https://picsum.photos/200", emissions[2][0].avatarUrl)
    }

    @Test
    fun `Flow query should handle empty user list`() = runTest {
        val mockDao = MockUserDao()
        val result = mockDao.getUsersByIdsFlow(emptyList()).first()
        assertTrue("空列表应返回空结果", result.isEmpty())
    }

    @Test
    fun `Avatar update should be reflected in subsequent Flow emissions`() = runTest {
        val mockDao = MockUserDao()
        mockDao.insertUser(User(
            id = 7, phone = "13800007777", username = "TestUser7",
            loginPassword = "test123", userPassword = "test123", email = "test7@example.com"
        ))

        // 第一次查询 - 无头像
        val firstResult = mockDao.getUsersByIdsFlow(listOf(7)).first()
        assertEquals("初始头像应为空", "", firstResult[0].avatarUrl)

        // 更新头像
        mockDao.updateAvatar(7, "https://picsum.photos/200")

        // 第二次查询 - 有头像
        val secondResult = mockDao.getUsersByIdsFlow(listOf(7)).first()
        assertEquals("更新后头像应已设置", "https://picsum.photos/200", secondResult[0].avatarUrl)
    }

    @Test
    fun `Multiple avatar updates should each trigger Flow emission`() = runTest {
        val mockDao = MockUserDao()
        mockDao.insertUser(User(
            id = 8, phone = "13800008888", username = "TestUser8",
            loginPassword = "test123", userPassword = "test123", email = "test8@example.com"
        ))

        val emissions = mutableListOf<List<User>>()
        val job = launch {
            mockDao.getUsersByIdsFlow(listOf(8))
                .take(4)
                .toList(emissions)
        }

        delay(100)

        // 多次更新头像
        mockDao.updateAvatar(8, "https://picsum.photos/100")
        delay(50)
        mockDao.updateAvatar(8, "https://picsum.photos/200")
        delay(50)
        mockDao.updateAvatar(8, "https://picsum.photos/300")

        job.join()

        assertEquals("应有 4 次发射", 4, emissions.size)
        assertEquals("第一次为空", "", emissions[0][0].avatarUrl)
        assertEquals("第二次为 100", "https://picsum.photos/100", emissions[1][0].avatarUrl)
        assertEquals("第三次为 200", "https://picsum.photos/200", emissions[2][0].avatarUrl)
        assertEquals("第四次为 300", "https://picsum.photos/300", emissions[3][0].avatarUrl)
    }
}
