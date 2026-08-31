package com.example.healthme

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * 断网场景 Mock 测试
 *
 * 模拟 ContactScreen 中 FriendTabContent 的双层 Flow 收集逻辑：
 *   getFriendsFlow(userId).collect { friendList ->
 *       getUsersByIdsFlow(ids).collect { users ->
 *           重建 FriendItem 列表
 *       }
 *   }
 *
 * 所有数据均为本地存储（Room 数据库），不依赖网络。
 * 验证断网状态下添加/删除好友时，Flow 是否自动触发 UI 刷新。
 */
class OfflineFriendFlowTest {

    // ── Mock DAO 层 ───────────────────────────────────────────────

    /**
     * 模拟 FriendDao — 好友关系数据源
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
     * 模拟 UserDao — 用户数据源
     */
    class MockUserDao {
        private val usersFlow = MutableStateFlow<List<User>>(emptyList())

        fun getUsersByIdsFlow(ids: List<Int>): Flow<List<User>> = usersFlow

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
    }

    // ─── UI 状态模型 ───────────────────────────────────────────────

    data class FriendItem(
        val id: Int,
        val friendId: Int,
        val username: String,
        val avatarUrl: String,
        val matchedTags: List<String>
    )

    /**
     * 模拟 ContactScreen 中 FriendTabContent 的 UI 状态
     * 使用 flatMapLatest：好友列表变化时重新订阅用户数据 Flow
     * 好友列表不变时，用户数据 Flow 持续发射（头像更新等）
     */
    class MockFriendTabViewModel(
        private val friendDao: MockFriendDao,
        private val userDao: MockUserDao,
        private val userId: Int
    ) {
        var friendItems: List<FriendItem> = emptyList()
            private set

        suspend fun observe() {
            friendDao.getFriendsFlow(userId)
                .flatMapLatest { friendList ->
                    val friendUserIds = friendList.map { friend ->
                        if (friend.userId == userId) friend.friendId else friend.userId
                    }.distinct()
                    userDao.getUsersByIdsFlow(friendUserIds)
                        .combine(MutableStateFlow(friendList)) { users, friends -> users to friends }
                }
                .collect { (users, friendList) ->
                    val usersMap = users.associateBy { it.id }
                    val items = mutableListOf<FriendItem>()

                    for (friend in friendList) {
                        val friendUserId = if (friend.userId == userId) friend.friendId else friend.userId
                        val user = usersMap[friendUserId]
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
    }

    // ─── 测试用例 ──────────────────────────────────────────────────

    @Test
    fun `断网时初始好友列表应正常加载`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = "https://picsum.photos/200"))
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = "https://picsum.photos/201"))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步,游泳"))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "瑜伽"))

        // 启动观察
        val job = launch { viewModel.observe() }
        delay(200)

        assertEquals("应显示 2 个好友", 2, viewModel.friendItems.size)
        assertEquals("好友1 用户名应为李四", "李四", viewModel.friendItems[0].username)
        assertEquals("好友1 头像应已加载", "https://picsum.photos/200", viewModel.friendItems[0].avatarUrl)
        assertEquals("好友2 用户名应为王五", "王五", viewModel.friendItems[1].username)
        assertEquals("好友2 标签应正确解析", listOf("瑜伽"), viewModel.friendItems[1].matchedTags)

        job.cancel()
    }

    @Test
    fun `断网时添加好友应自动刷新列表`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))

        val emissions = mutableListOf<List<FriendItem>>()
        val job = launch {
            viewModel.observe()
        }

        // 收集初始状态
        delay(100)
        emissions.add(viewModel.friendItems.toList())
        assertEquals("初始应有 1 个好友", 1, emissions[0].size)

        // 模拟断网状态下添加新好友
        userDao.addUser(User(id = 3, phone = "13900003333", username = "赵六", loginPassword = "123", userPassword = "123", email = "zhao@example.com", avatarUrl = "https://picsum.photos/300"))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "骑行,游泳"))
        delay(200)

        emissions.add(viewModel.friendItems.toList())
        assertEquals("添加后应有 2 个好友", 2, emissions[1].size)
        assertEquals("新好友用户名应为赵六", "赵六", emissions[1][1].username)
        assertEquals("新好友头像应已加载", "https://picsum.photos/300", emissions[1][1].avatarUrl)
        assertEquals("新好友标签应正确解析", listOf("骑行", "游泳"), emissions[1][1].matchedTags)

        job.cancel()
    }

    @Test
    fun `断网时删除好友应自动刷新列表`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        // 预置数据
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = ""))
        userDao.addUser(User(id = 4, phone = "13900004444", username = "赵六", loginPassword = "123", userPassword = "123", email = "zhao@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = "瑜伽"))
        friendDao.addFriend(Friend(id = 3, userId = 1, friendId = 4, matchedTags = "游泳"))

        val job = launch { viewModel.observe() }
        delay(100)

        assertEquals("初始应有 3 个好友", 3, viewModel.friendItems.size)

        // 模拟断网状态下删除好友（friendId = 3，即王五）
        friendDao.removeFriend(friendId = 2)
        delay(200)

        assertEquals("删除后应有 2 个好友", 2, viewModel.friendItems.size)
        assertTrue("李四应仍在列表中", viewModel.friendItems.any { it.username == "李四" })
        assertFalse("王五应从列表中移除", viewModel.friendItems.any { it.username == "王五" })
        assertTrue("赵六应仍在列表中", viewModel.friendItems.any { it.username == "赵六" })

        job.cancel()
    }

    @Test
    fun `断网时连续添加多个好友应逐个刷新`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val emissions = mutableListOf<Int>()
        val job = launch { viewModel.observe() }

        delay(100)
        emissions.add(viewModel.friendItems.size)
        assertEquals("初始应为 0", 0, emissions[0])

        // 连续添加 3 个好友
        userDao.addUser(User(id = 2, phone = "13900002222", username = "User2", loginPassword = "123", userPassword = "123", email = "u2@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = ""))
        delay(100)
        emissions.add(viewModel.friendItems.size)

        userDao.addUser(User(id = 3, phone = "13900003333", username = "User3", loginPassword = "123", userPassword = "123", email = "u3@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 2, userId = 1, friendId = 3, matchedTags = ""))
        delay(100)
        emissions.add(viewModel.friendItems.size)

        userDao.addUser(User(id = 4, phone = "13900004444", username = "User4", loginPassword = "123", userPassword = "123", email = "u4@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 3, userId = 1, friendId = 4, matchedTags = ""))
        delay(100)
        emissions.add(viewModel.friendItems.size)

        assertEquals("第1次添加后应有 1 个好友", 1, emissions[1])
        assertEquals("第2次添加后应有 2 个好友", 2, emissions[2])
        assertEquals("第3次添加后应有 3 个好友", 3, emissions[3])

        job.cancel()
    }

    @Test
    fun `断网时添加好友后更新头像应自动刷新`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        // 预置：好友无头像
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))

        val emissions = mutableListOf<String>()
        val job = launch { viewModel.observe() }

        delay(100)
        emissions.add(viewModel.friendItems[0].avatarUrl)
        assertEquals("初始头像应为空", "", emissions[0])

        // 模拟断网状态下设置头像（本地数据库更新）
        userDao.updateAvatar(2, "https://picsum.photos/200")
        delay(200)

        emissions.add(viewModel.friendItems[0].avatarUrl)
        assertEquals("头像应自动更新", "https://picsum.photos/200", emissions[1])

        job.cancel()
    }

    @Test
    fun `断网时添加好友但用户数据不存在应显示默认名`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        val job = launch { viewModel.observe() }
        delay(100)

        // 只添加好友关系，不添加用户数据（模拟数据不一致）
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 99, matchedTags = "跑步"))
        delay(200)

        assertEquals("应有 1 个好友", 1, viewModel.friendItems.size)
        assertEquals("用户不存在应显示默认名", "用户99", viewModel.friendItems[0].username)
        assertEquals("头像应为空", "", viewModel.friendItems[0].avatarUrl)

        // 后续补充用户数据
        userDao.addUser(User(id = 99, phone = "13900099999", username = "新用户", loginPassword = "123", userPassword = "123", email = "new@example.com", avatarUrl = "https://picsum.photos/999"))
        delay(200)

        assertEquals("用户名应自动更新", "新用户", viewModel.friendItems[0].username)
        assertEquals("头像应自动更新", "https://picsum.photos/999", viewModel.friendItems[0].avatarUrl)

        job.cancel()
    }

    @Test
    fun `断网时双向好友关系应正确解析 friendId`() = runTest {
        val friendDao = MockFriendDao()
        val userDao = MockUserDao()
        val viewModel = MockFriendTabViewModel(friendDao, userDao, userId = 1)

        // 预置用户
        userDao.addUser(User(id = 2, phone = "13900002222", username = "李四", loginPassword = "123", userPassword = "123", email = "li@example.com", avatarUrl = ""))
        userDao.addUser(User(id = 3, phone = "13900003333", username = "王五", loginPassword = "123", userPassword = "123", email = "wang@example.com", avatarUrl = ""))

        // userId=1 主动添加 userId=2（userId 在左）
        friendDao.addFriend(Friend(id = 1, userId = 1, friendId = 2, matchedTags = "跑步"))
        // userId=3 主动添加 userId=1（userId 在右，即别人加的我）
        friendDao.addFriend(Friend(id = 2, userId = 3, friendId = 1, matchedTags = "瑜伽"))

        val job = launch { viewModel.observe() }
        delay(200)

        assertEquals("应有 2 个好友", 2, viewModel.friendItems.size)
        assertEquals("好友1 应为李四", "李四", viewModel.friendItems[0].username)
        assertEquals("好友1 friendId 应为 2", 2, viewModel.friendItems[0].friendId)
        assertEquals("好友2 应为王五", "王五", viewModel.friendItems[1].username)
        assertEquals("好友2 friendId 应为 3", 3, viewModel.friendItems[1].friendId)

        job.cancel()
    }
}
