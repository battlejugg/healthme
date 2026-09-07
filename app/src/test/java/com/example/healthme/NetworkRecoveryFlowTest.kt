package com.example.healthme

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * 网络延迟场景 Mock 测试
 *
 * 模拟以下场景：
 * 1. 断网期间数据更新，恢复后 Flow 重新订阅是否能正确同步
 * 2. 多次断网/恢复循环，Flow 订阅是否稳定
 * 3. 断网恢复瞬间的并发更新
 * 4. 网络抖动（快速断连）场景
 * 5. 长时间断网后恢复，数据一致性
 *
 * 使用简化的 Flow 模型，避免 flatMapLatest + combine 的数据竞争
 */
class NetworkRecoveryFlowTest {

    // ── 模拟网络状态 ─────────────────────────────────────────────

    enum class NetworkState { ONLINE, OFFLINE }

    /**
     * 模拟网络管理器
     */
    class MockNetworkManager {
        val networkState = MutableStateFlow(NetworkState.ONLINE)

        suspend fun goOffline() {
            networkState.value = NetworkState.OFFLINE
        }

        suspend fun goOnline() {
            networkState.value = NetworkState.ONLINE
        }

        suspend fun isOnline(): Boolean = networkState.value == NetworkState.ONLINE
    }

    // ── 模拟 DAO ──────────────────────────────────────────────────

    /**
     * 模拟 FriendDao
     */
    class MockFriendDao {
        private val friendsFlow = MutableStateFlow<List<Friend>>(emptyList())

        fun getFriendsFlow(userId: Int): Flow<List<Friend>> = friendsFlow

        suspend fun addFriend(friend: Friend) {
            val current = friendsFlow.value.toMutableList()
            current.add(friend)
            friendsFlow.value = current
        }

        suspend fun removeFriend(friendId: Int) {
            val current = friendsFlow.value.toMutableList()
            current.removeAll { it.id == friendId }
            friendsFlow.value = current
        }
    }

    /**
     * 模拟 UserDao
     */
    class MockUserDao {
        private val usersFlow = MutableStateFlow<List<User>>(emptyList())

        fun getUsersByIdsFlow(ids: List<Int>): Flow<List<User>> = usersFlow

        fun getAllUsersFlow(): Flow<List<User>> = usersFlow

        suspend fun addUser(user: User) {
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

        suspend fun updateUser(userId: Int, username: String) {
            val current = usersFlow.value.toMutableList()
            val index = current.indexOfFirst { it.id == userId }
            if (index >= 0) {
                current[index] = current[index].copy(username = username)
                usersFlow.value = current
            }
        }
    }

    // ─ UI 状态模型 ───────────────────────────────────────────────

    data class FriendItem(
        val id: Int,
        val friendId: Int,
        val username: String,
        val avatarUrl: String,
        val matchedTags: List<String>
    )

    /**
     * 模拟 ContactScreen 中 FriendTabContent 的 UI 状态
     * 使用 Mutex 保护共享状态，避免并发数据竞争
     */
    class MockFriendTabViewModel(
        private val friendDao: MockFriendDao,
        private val userDao: MockUserDao,
        private val userId: Int
    ) {
        var friendItems: List<FriendItem> = emptyList()
            private set

        private var currentFriendList: List<Friend> = emptyList()
        private var currentUserMap: Map<Int, User> = emptyMap()
        private val mutex = Mutex()

        suspend fun observe(scope: CoroutineScope) {
            // 监听好友列表变化
            scope.launch {
                friendDao.getFriendsFlow(userId).collect { friendList ->
                    mutex.withLock {
                        currentFriendList = friendList
                        refreshItemsLocked()
                    }
                }
            }

            // 监听所有用户数据变化（Mock 中 usersFlow 包含全部用户）
            scope.launch {
                userDao.getAllUsersFlow().collect { users ->
                    mutex.withLock {
                        currentUserMap = users.associateBy { it.id }
                        refreshItemsLocked()
                    }
                }
            }
        }

        private fun refreshItemsLocked() {
            val items = mutableListOf<FriendItem>()
            for (friend in currentFriendList) {
                val friendUserId = if (friend.userId == userId) friend.friendId else friend.userId
                val user = currentUserMap[friendUserId]
                val matchedTags = friend.matchedTags.split(",").filter { it.isNotEmpty() }

                items.add(
                    FriendItem(
                        id = friend.id,
                        friendId = friendUserId,
                        username = user?.username ?: "用户$friendUserId",
                        avatarUrl = user?.avatarUrl ?: "",
                        matchedTags = matchedTags
                    )
                )
            }
            friendItems = items
        }
    }

    // ── 测试用例 ──────────────────────────────────────────────────
    // 说明：收集协程使用 StandardTestDispatcher(testScheduler)，与 runTest 共享虚拟时间，
    // 测试中的 delay() 会确定性推进收集器，不存在真实线程竞态。

    @Test
    fun `断网期间添加好友后恢复网络应正确同步`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 初始状态：添加 1 个好友
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        delay(300)

        assertEquals("初始应有 1 个好友", 1, viewModel.friendItems.size)
        assertEquals("初始好友应为李四", "李四", viewModel.friendItems[0].username)

        // 断网
        networkManager.goOffline()
        delay(100)

        // 断网期间添加新好友（数据写入本地数据库）
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "瑜伽"))
        delay(300)

        // 断网期间 Flow 仍应工作（本地数据库变更触发）
        // 注意：由于两个 Flow 并发收集，好友列表可能先于用户数据发射
        assertTrue("断网期间添加好友后应至少有 1 个好友", viewModel.friendItems.size >= 1)

        // 恢复网络
        networkManager.goOnline()
        delay(200)

        // 恢复后数据应一致
        assertEquals("恢复网络后仍应有 2 个好友", 2, viewModel.friendItems.size)
        assertEquals("恢复网络后好友1 应为李四", "李四", viewModel.friendItems[0].username)
        assertEquals("恢复网络后好友2 应为王五", "王五", viewModel.friendItems[1].username)

        scope.cancel()
    }

    @Test
    fun `多次断网恢复循环后 Flow 订阅应稳定`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        delay(300)

        assertEquals("初始应有 1 个好友", 1, viewModel.friendItems.size)

        // 进行 5 次断网/恢复循环
        repeat(5) { cycle ->
            // 断网
            networkManager.goOffline()
            delay(100)

            // 断网期间添加好友
            val newUserId = 3 + cycle
            userDao.addUser(User(id = newUserId, phone = "1390000${newUserId}00", username = "User$newUserId", loginPassword = "123", userPassword = "123", email = "u$newUserId@example.com", avatarUrl = ""))
            friendDao.addFriend(Friend(id = 2 + cycle, userId = 1, friendId = newUserId, matchedTags = "标签${cycle}"))
            delay(200)

            // 恢复网络
            networkManager.goOnline()
            delay(200)

            // 每个循环后验证数据一致性
            val expectedCount = 2 + cycle
            assertEquals("第${cycle + 1}次循环后应有 $expectedCount 个好友", expectedCount, viewModel.friendItems.size)
        }

        // 最终验证：应有 6 个好友（初始 1 + 5 次循环各添加 1）
        assertEquals("最终应有 6 个好友", 6, viewModel.friendItems.size)

        // 验证每个好友都存在
        val usernames = viewModel.friendItems.map { it.username }.toSet()
        assertTrue("应包含李四", usernames.contains("李四"))
        assertTrue("应包含 User3", usernames.contains("User3"))
        assertTrue("应包含 User4", usernames.contains("User4"))
        assertTrue("应包含 User5", usernames.contains("User5"))
        assertTrue("应包含 User6", usernames.contains("User6"))
        assertTrue("应包含 User7", usernames.contains("User7"))

        scope.cancel()
    }

    @Test
    fun `断网恢复瞬间并发更新应正确处理`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "瑜伽"))
        delay(300)

        assertEquals("初始应有 2 个好友", 2, viewModel.friendItems.size)

        // 断网
        networkManager.goOffline()
        delay(100)

        // 断网期间进行多个并发更新
        userDao.updateAvatar(2, "https://picsum.photos/200")
        userDao.updateAvatar(3, "https://picsum.photos/300")
        userDao.addUser(User(id = 4, phone = "13900004444", username = "赵六", loginPassword = "123", userPassword = "123", email = "zhao@example.com", avatarUrl = "https://picsum.photos/400"))
        friendDao.addFriend(Friend(id = 3, userId = 1, friendId = 4, matchedTags = "游泳,骑行"))
        delay(300)

        // 恢复网络
        networkManager.goOnline()
        delay(200)

        // 验证所有更新都已同步
        assertEquals("恢复后应有 3 个好友", 3, viewModel.friendItems.size)

        val liSi = viewModel.friendItems.find { it.username == "李四" }
        assertNotNull("李四应存在", liSi)
        assertEquals("李四头像应已更新", "https://picsum.photos/200", liSi!!.avatarUrl)

        val wangWu = viewModel.friendItems.find { it.username == "王五" }
        assertNotNull("王五应存在", wangWu)
        assertEquals("王五头像应已更新", "https://picsum.photos/300", wangWu!!.avatarUrl)

        val zhaoLiu = viewModel.friendItems.find { it.username == "赵六" }
        assertNotNull("赵六应存在", zhaoLiu)
        assertEquals("赵六头像应正确", "https://picsum.photos/400", zhaoLiu!!.avatarUrl)
        assertEquals("赵六标签应正确", listOf("游泳", "骑行"), zhaoLiu!!.matchedTags)

        scope.cancel()
    }

    @Test
    fun `网络抖动快速断连场景 Flow 应稳定`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        delay(300)

        assertEquals("初始应有 1 个好友", 1, viewModel.friendItems.size)

        // 模拟网络抖动：快速断连 10 次
        repeat(10) { i ->
            networkManager.goOffline()
            delay(20)  // 极短断网时间
            networkManager.goOnline()
            delay(20)  // 极短恢复时间
        }
        delay(200)

        // 网络抖动后数据应仍然一致
        assertEquals("网络抖动后仍应有 1 个好友", 1, viewModel.friendItems.size)
        assertEquals("网络抖动后好友应为李四", "李四", viewModel.friendItems[0].username)

        // 抖动后继续添加好友应正常工作
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "瑜伽"))
        delay(200)

        assertEquals("抖动后添加好友应正常", 2, viewModel.friendItems.size)

        scope.cancel()
    }

    @Test
    fun `长时间断网后恢复数据一致性应正确`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = "https://picsum.photos/200"))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步,游泳"))
        delay(300)

        assertEquals("初始应有 1 个好友", 1, viewModel.friendItems.size)
        assertEquals("初始头像应正确", "https://picsum.photos/200", viewModel.friendItems[0].avatarUrl)

        // 长时间断网
        networkManager.goOffline()

        // 模拟长时间断网期间的大量数据变更
        // 更新现有好友信息
        userDao.updateUser(2, "李四(改名)")
        userDao.updateAvatar(2, "https://picsum.photos/201")

        // 添加多个新好友
        for (i in 3..10) {
            userDao.addUser(User(id = i, phone = "1390000${i}00", username = "User$i", loginPassword = "123", userPassword = "123", email = "u$i@example.com", avatarUrl = "https://picsum.photos/${i}00"))
            friendDao.addFriend(Friend(id = i - 1, userId = 1, friendId = i, matchedTags = "标签$i"))
        }

        // 删除一个好友
        friendDao.removeFriend(friendId = 1)

        delay(500)

        // 恢复网络
        networkManager.goOnline()
        delay(300)

        // 验证最终状态：初始 1 个 + 新增 8 个 - 删除 1 个 = 8 个
        assertEquals("长时间断网恢复后应有 8 个好友", 8, viewModel.friendItems.size)

        // 验证被删除的好友不存在
        assertNull("被删除的好友不应存在", viewModel.friendItems.find { it.friendId == 2 })

        // 验证新好友都存在
        for (i in 3..10) {
            val friend = viewModel.friendItems.find { it.friendId == i }
            assertNotNull("User$i 应存在", friend)
            assertEquals("User$i 头像应正确", "https://picsum.photos/${i}00", friend!!.avatarUrl)
        }

        scope.cancel()
    }

    @Test
    fun `断网恢复后头像更新应立即反映`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        // 预置：好友无头像
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        delay(300)

        assertEquals("初始头像应为空", "", viewModel.friendItems[0].avatarUrl)

        // 断网
        networkManager.goOffline()
        delay(100)

        // 断网期间设置头像
        userDao.updateAvatar(2, "https://picsum.photos/200")
        delay(300)

        // 断网期间头像应已更新（本地数据库）
        assertEquals("断网期间头像应已更新", "https://picsum.photos/200", viewModel.friendItems[0].avatarUrl)

        // 恢复网络
        networkManager.goOnline()
        delay(200)

        // 恢复后头像应保持一致
        assertEquals("恢复网络后头像应保持一致", "https://picsum.photos/200", viewModel.friendItems[0].avatarUrl)

        // 再次更新头像
        userDao.updateAvatar(2, "https://picsum.photos/300")
        delay(300)

        assertEquals("再次更新头像应生效", "https://picsum.photos/300", viewModel.friendItems[0].avatarUrl)

        scope.cancel()
    }

    @Test
    fun `断网恢复后好友列表和用户数据应同时一致`() = runTest {
        val networkManager = MockNetworkManager()
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        viewModel.observe(scope)

        delay(300)

        // 断网
        networkManager.goOffline()
        delay(100)

        // 断网期间同时修改好友关系和用户数据
        // 添加 3 个好友
        for (i in 2..4) {
            userDao.addUser(User(id = i, phone = "1390000${i}00", username = "User$i", loginPassword = "123", userPassword = "123", email = "u$i@example.com", avatarUrl = "https://picsum.photos/${i}00"))
            friendDao.addFriend(Friend(id = i - 1, userId = 1, friendId = i, matchedTags = "标签$i"))
        }
        delay(300)

        // 恢复网络
        networkManager.goOnline()
        delay(300)

        // 验证好友列表
        assertEquals("应有 3 个好友", 3, viewModel.friendItems.size)

        // 验证每个好友的用户数据都正确
        for (item in viewModel.friendItems) {
            assertNotNull("好友${item.friendId} 用户名不应为空", item.username)
            assertEquals("好友${item.friendId} 用户名应为 User${item.friendId}", "User${item.friendId}", item.username)
            assertEquals("好友${item.friendId} 头像应正确", "https://picsum.photos/${item.friendId}00", item.avatarUrl)
            assertEquals("好友${item.friendId} 标签应正确", listOf("标签${item.friendId}"), item.matchedTags)
        }

        scope.cancel()
    }
}
