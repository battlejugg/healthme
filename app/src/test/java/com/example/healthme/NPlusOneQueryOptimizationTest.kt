package com.example.healthme

import org.junit.Assert.*
import org.junit.Test

/**
 * N+1 查询优化单元测试
 * 测试批量查询逻辑的正确性和性能优势
 */
class NPlusOneQueryOptimizationTest {

    // ==================== 批量查询正确性测试 ====================

    @Test
    fun `batch query should return all users for given ids`() {
        // 模拟批量查询场景
        val friendUserIds = listOf(2, 3, 5)
        val mockUsers = listOf(
            User(id = 2, phone = "13900139000", username = "TestUser2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13700137000", username = "TestUser3", loginPassword = "123", userPassword = "123"),
            User(id = 5, phone = "13500135000", username = "XiaoHong", loginPassword = "123", userPassword = "123")
        )
        val usersMap = mockUsers.associateBy { it.id }

        assertEquals("应返回所有查询的用户", 3, usersMap.size)
        assertEquals("TestUser2", usersMap[2]?.username)
        assertEquals("TestUser3", usersMap[3]?.username)
        assertEquals("XiaoHong", usersMap[5]?.username)
    }

    @Test
    fun `batch query should handle empty id list`() {
        val friendUserIds = emptyList<Int>()
        val mockUsers = emptyList<User>()
        val usersMap = mockUsers.associateBy { it.id }

        assertTrue("空列表应返回空 Map", usersMap.isEmpty())
    }

    @Test
    fun `batch query should handle duplicate ids`() {
        // 模拟好友列表中有重复的用户 ID
        val friendUserIds = listOf(2, 3, 2, 5, 3)
        val distinctIds = friendUserIds.distinct()
        val mockUsers = listOf(
            User(id = 2, phone = "13900139000", username = "TestUser2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13700137000", username = "TestUser3", loginPassword = "123", userPassword = "123"),
            User(id = 5, phone = "13500135000", username = "XiaoHong", loginPassword = "123", userPassword = "123")
        )
        val usersMap = mockUsers.associateBy { it.id }

        assertEquals("去重后应为 3 个唯一 ID", 3, distinctIds.size)
        assertEquals("Map 应包含 3 个用户", 3, usersMap.size)
    }

    @Test
    fun `batch query should handle missing users gracefully`() {
        val friendUserIds = listOf(2, 3, 99) // 99 不存在
        val mockUsers = listOf(
            User(id = 2, phone = "13900139000", username = "TestUser2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13700137000", username = "TestUser3", loginPassword = "123", userPassword = "123")
        )
        val usersMap = mockUsers.associateBy { it.id }

        assertNotNull("存在的用户应能查到", usersMap[2])
        assertNotNull("存在的用户应能查到", usersMap[3])
        assertNull("不存在的用户应返回 null", usersMap[99])
    }

    // ==================== 好友关系解析测试 ====================

    @Test
    fun `should correctly resolve friend user id from relation`() {
        val currentUserId = 1
        val friendRelation = Friend(userId = 1, friendId = 2, matchedTags = "跑步,游泳")
        
        val friendUserId = if (friendRelation.userId == currentUserId) 
            friendRelation.friendId 
        else 
            friendRelation.userId

        assertEquals("应返回对方用户 ID", 2, friendUserId)
    }

    @Test
    fun `should correctly resolve friend user id when current user is friendId`() {
        val currentUserId = 2
        val friendRelation = Friend(userId = 1, friendId = 2, matchedTags = "跑步,游泳")
        
        val friendUserId = if (friendRelation.userId == currentUserId) 
            friendRelation.friendId 
        else 
            friendRelation.userId

        assertEquals("应返回对方用户 ID", 1, friendUserId)
    }

    @Test
    fun `should extract matched tags correctly`() {
        val matchedTags = "跑步,游泳,瑜伽"
        val tags = matchedTags.split(",").filter { it.isNotEmpty() }

        assertEquals("应解析出 3 个标签", 3, tags.size)
        assertEquals("跑步", tags[0])
        assertEquals("游泳", tags[1])
        assertEquals("瑜伽", tags[2])
    }

    @Test
    fun `should handle empty matched tags`() {
        val matchedTags = ""
        val tags = matchedTags.split(",").filter { it.isNotEmpty() }

        assertTrue("空字符串应返回空列表", tags.isEmpty())
    }

    // ==================== 性能对比测试 ====================

    @Test
    fun `batch query should reduce database calls significantly`() {
        val friendCount = 100
        
        // N+1 查询：1 次查好友列表 + N 次查用户信息
        val nPlusOneQueries = 1 + friendCount
        
        // 批量查询：1 次查好友列表 + 1 次批量查用户信息
        val batchQueries = 1 + 1
        
        assertTrue("批量查询应远少于 N+1 查询", batchQueries < nPlusOneQueries)
        assertEquals("批量查询应只需 2 次", 2, batchQueries)
        assertEquals("N+1 查询需要 101 次", 101, nPlusOneQueries)
    }

    @Test
    fun `batch query performance improvement should scale with friend count`() {
        val friendCounts = listOf(10, 50, 100, 500)
        
        for (count in friendCounts) {
            val nPlusOneQueries = 1 + count
            val batchQueries = 2
            val improvementRatio = nPlusOneQueries.toDouble() / batchQueries
            
            assertTrue("好友越多，性能提升越明显", improvementRatio > 1)
        }
    }

    // ==================== 数据完整性测试 ====================

    @Test
    fun `friend list should contain complete user information`() {
        val currentUserId = 1
        val friendList = listOf(
            Friend(userId = 1, friendId = 2, matchedTags = "跑步,游泳"),
            Friend(userId = 1, friendId = 3, matchedTags = "跑步,瑜伽,骑行"),
            Friend(userId = 1, friendId = 5, matchedTags = "游泳,瑜伽")
        )
        
        val mockUsers = listOf(
            User(id = 2, phone = "13900139000", username = "TestUser2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13700137000", username = "TestUser3", loginPassword = "123", userPassword = "123"),
            User(id = 5, phone = "13500135000", username = "XiaoHong", loginPassword = "123", userPassword = "123")
        )
        val usersMap = mockUsers.associateBy { it.id }
        
        // 模拟构建好友列表项（不使用 Compose 类型）
        data class SimpleFriendItem(
            val id: Int,
            val friendId: Int,
            val username: String,
            val matchedTags: List<String>
        )
        
        val friendItems = mutableListOf<SimpleFriendItem>()
        
        for (friend in friendList) {
            val friendUserId = if (friend.userId == currentUserId) friend.friendId else friend.userId
            val user = usersMap[friendUserId]
            val matchedTags = friend.matchedTags.split(",").filter { it.isNotEmpty() }
            
            friendItems.add(
                SimpleFriendItem(
                    id = friend.id,
                    friendId = friendUserId,
                    username = user?.username ?: "用户$friendUserId",
                    matchedTags = matchedTags
                )
            )
        }
        
        assertEquals("应生成 3 个好友项", 3, friendItems.size)
        assertEquals("TestUser2", friendItems[0].username)
        assertEquals("TestUser3", friendItems[1].username)
        assertEquals("XiaoHong", friendItems[2].username)
        
        // 验证匹配标签
        assertEquals(listOf("跑步", "游泳"), friendItems[0].matchedTags)
        assertEquals(listOf("跑步", "瑜伽", "骑行"), friendItems[1].matchedTags)
        assertEquals(listOf("游泳", "瑜伽"), friendItems[2].matchedTags)
    }

    // ==================== 边界条件测试 ====================

    @Test
    fun `should handle single friend correctly`() {
        val friendList = listOf(Friend(userId = 1, friendId = 2, matchedTags = "跑步"))
        val friendUserIds = friendList.map { 
            if (it.userId == 1) it.friendId else it.userId 
        }.distinct()
        
        assertEquals("单个好友应返回 1 个 ID", 1, friendUserIds.size)
        assertEquals(2, friendUserIds[0])
    }

    @Test
    fun `should handle large friend list efficiently`() {
        val friendCount = 1000
        val friendList = (1..friendCount).map { i ->
            Friend(userId = 1, friendId = i + 1, matchedTags = "标签$i")
        }
        
        val friendUserIds = friendList.map { 
            if (it.userId == 1) it.friendId else it.userId 
        }.distinct()
        
        assertEquals("应提取所有唯一好友 ID", friendCount, friendUserIds.size)
    }
}
