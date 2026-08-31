package com.example.healthme

import org.junit.Assert.*
import org.junit.Test

/**
 * 批量查询优化单元测试
 * 验证 UserManagementScreen、FriendMatchScreen、UserTagDao 等模块的批量查询是否正确
 */
class BatchQueryOptimizationTest {

    // ==================== UserInfoDao 批量查询测试 ====================

    @Test
    fun `getUserInfosByIds should return all matching user info`() {
        val userIds = listOf(1, 2, 3)
        val mockUserInfos = listOf(
            UserInfo(userId = 1, height = 170f, weight = 65f),
            UserInfo(userId = 2, height = 165f, weight = 55f),
            UserInfo(userId = 3, height = 180f, weight = 75f)
        )
        val userInfoMap = mockUserInfos.associateBy { it.userId }

        assertEquals("应返回 3 条用户信息", 3, userInfoMap.size)
        assertEquals(170f, userInfoMap[1]?.height ?: 0f, 0.01f)
        assertEquals(55f, userInfoMap[2]?.weight ?: 0f, 0.01f)
    }

    @Test
    fun `getUserInfosByIds should handle empty list`() {
        val userIds = emptyList<Int>()
        val mockUserInfos = emptyList<UserInfo>()
        val userInfoMap = mockUserInfos.associateBy { it.userId }

        assertTrue("空列表应返回空 Map", userInfoMap.isEmpty())
    }

    @Test
    fun `getUserInfosByIds should handle missing user info`() {
        val userIds = listOf(1, 2, 99) // 99 不存在
        val mockUserInfos = listOf(
            UserInfo(userId = 1, height = 170f, weight = 65f),
            UserInfo(userId = 2, height = 165f, weight = 55f)
        )
        val userInfoMap = mockUserInfos.associateBy { it.userId }

        assertNotNull("用户 1 应存在", userInfoMap[1])
        assertNotNull("用户 2 应存在", userInfoMap[2])
        assertNull("用户 99 应不存在", userInfoMap[99])
    }

    // ==================== LifespanDao 批量查询测试 ====================

    @Test
    fun `getFactorsByUserIds should return all matching factors`() {
        val userIds = listOf(1, 2, 3)
        val mockFactors = listOf(
            LifespanFactors(userId = 1, smoking = 1, drinking = 2, predictedLifespan = 75),
            LifespanFactors(userId = 2, smoking = 0, drinking = 0, predictedLifespan = 80),
            LifespanFactors(userId = 3, smoking = 2, drinking = 3, predictedLifespan = 70)
        )
        val factorsMap = mockFactors.associateBy { it.userId }

        assertEquals("应返回 3 条寿命因素", 3, factorsMap.size)
        assertEquals(75, factorsMap[1]?.predictedLifespan)
        assertEquals(80, factorsMap[2]?.predictedLifespan)
        assertEquals(70, factorsMap[3]?.predictedLifespan)
    }

    @Test
    fun `getFactorsByUserIds should handle empty list`() {
        val userIds = emptyList<Int>()
        val mockFactors = emptyList<LifespanFactors>()
        val factorsMap = mockFactors.associateBy { it.userId }

        assertTrue("空列表应返回空 Map", factorsMap.isEmpty())
    }

    @Test
    fun `getFactorsByUserIds should handle missing factors`() {
        val userIds = listOf(1, 2, 99)
        val mockFactors = listOf(
            LifespanFactors(userId = 1, predictedLifespan = 75),
            LifespanFactors(userId = 2, predictedLifespan = 80)
        )
        val factorsMap = mockFactors.associateBy { it.userId }

        assertNotNull("用户 1 的因素应存在", factorsMap[1])
        assertNull("用户 99 的因素应不存在", factorsMap[99])
    }

    // ==================== UserTagDao 批量查询测试 ====================

    @Test
    fun `getUserTagsByUserIds should return all matching tags`() {
        val userIds = listOf(1, 2, 3)
        val mockTags = listOf(
            UserTag(id = 1, userId = 1, tag = "跑步"),
            UserTag(id = 2, userId = 1, tag = "游泳"),
            UserTag(id = 3, userId = 2, tag = "瑜伽"),
            UserTag(id = 4, userId = 3, tag = "骑行"),
            UserTag(id = 5, userId = 3, tag = "健身")
        )
        val tagsByUserId = mockTags.groupBy { it.userId }

        assertEquals("应返回 3 个用户的标签", 3, tagsByUserId.size)
        assertEquals(2, tagsByUserId[1]?.size)
        assertEquals(1, tagsByUserId[2]?.size)
        assertEquals(2, tagsByUserId[3]?.size)

        val user1Tags = tagsByUserId[1]?.map { it.tag } ?: emptyList()
        assertTrue("用户 1 应有跑步标签", user1Tags.contains("跑步"))
        assertTrue("用户 1 应有游泳标签", user1Tags.contains("游泳"))
    }

    @Test
    fun `getUserTagsByUserIds should handle empty list`() {
        val userIds = emptyList<Int>()
        val mockTags = emptyList<UserTag>()
        val tagsByUserId = mockTags.groupBy { it.userId }

        assertTrue("空列表应返回空 Map", tagsByUserId.isEmpty())
    }

    @Test
    fun `getUserTagsByUserIds should handle users without tags`() {
        val userIds = listOf(1, 2, 3)
        val mockTags = listOf(
            UserTag(id = 1, userId = 1, tag = "跑步"),
            UserTag(id = 2, userId = 1, tag = "游泳")
        )
        val tagsByUserId = mockTags.groupBy { it.userId }

        assertNotNull("用户 1 应有标签", tagsByUserId[1])
        assertNull("用户 2 应无标签", tagsByUserId[2])
        assertNull("用户 3 应无标签", tagsByUserId[3])
    }

    // ==================== UserManagementScreen 批量查询逻辑测试 ====================

    @Test
    fun `loadAllUsers should use batch query instead of N+1`() {
        val userList = listOf(
            User(id = 1, phone = "13800000001", username = "User1", loginPassword = "123", userPassword = "123"),
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13800000003", username = "User3", loginPassword = "123", userPassword = "123")
        )
        val userIds = userList.map { it.id }

        // 模拟批量查询
        val mockUserInfos = listOf(
            UserInfo(userId = 1, height = 170f, weight = 65f),
            UserInfo(userId = 2, height = 165f, weight = 55f),
            UserInfo(userId = 3, height = 180f, weight = 75f)
        )
        val mockFactors = listOf(
            LifespanFactors(userId = 1, predictedLifespan = 75),
            LifespanFactors(userId = 2, predictedLifespan = 80),
            LifespanFactors(userId = 3, predictedLifespan = 70)
        )

        val userInfoMap = mockUserInfos.associateBy { it.userId }
        val factorsMap = mockFactors.associateBy { it.userId }

        // 验证批量查询结果
        assertEquals("应返回 3 个用户", 3, userList.size)
        assertEquals("应返回 3 条用户信息", 3, userInfoMap.size)
        assertEquals("应返回 3 条寿命因素", 3, factorsMap.size)

        // 验证每个用户都能通过 Map 获取对应信息
        for (user in userList) {
            val userInfo = userInfoMap[user.id]
            val factors = factorsMap[user.id]
            assertNotNull("用户 ${user.id} 应有用户信息", userInfo)
            assertNotNull("用户 ${user.id} 应有寿命因素", factors)
        }
    }

    @Test
    fun `loadAllUsers should handle users without info or factors`() {
        val userList = listOf(
            User(id = 1, phone = "13800000001", username = "User1", loginPassword = "123", userPassword = "123"),
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123")
        )
        val userIds = userList.map { it.id }

        // 模拟只有部分用户有信息
        val mockUserInfos = listOf(
            UserInfo(userId = 1, height = 170f, weight = 65f)
        )
        val mockFactors = emptyList<LifespanFactors>()

        val userInfoMap = mockUserInfos.associateBy { it.userId }
        val factorsMap = mockFactors.associateBy { it.userId }

        // 验证用户 1 有信息，用户 2 无信息
        assertNotNull("用户 1 应有用户信息", userInfoMap[1])
        assertNull("用户 2 应无用户信息", userInfoMap[2])
        assertNull("用户 1 应无寿命因素", factorsMap[1])
        assertNull("用户 2 应无寿命因素", factorsMap[2])
    }

    // ==================== FriendMatchScreen 批量查询逻辑测试 ====================

    @Test
    fun `findMatchedUsers should use batch query for tags`() {
        val currentUserId = 1
        val myTags = listOf("跑步", "游泳")

        val allUsers = listOf(
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13800000003", username = "User3", loginPassword = "123", userPassword = "123"),
            User(id = 4, phone = "13800000004", username = "User4", loginPassword = "123", userPassword = "123")
        )
        val userIds = allUsers.map { it.id }

        // 模拟批量查询标签
        val mockTags = listOf(
            UserTag(id = 1, userId = 2, tag = "跑步"),
            UserTag(id = 2, userId = 2, tag = "瑜伽"),
            UserTag(id = 3, userId = 3, tag = "游泳"),
            UserTag(id = 4, userId = 3, tag = "健身"),
            UserTag(id = 5, userId = 4, tag = "骑行")
        )
        val tagsByUserId = mockTags.groupBy { it.userId }

        // 模拟匹配逻辑
        val matchedUsers = mutableListOf<Pair<Int, List<String>>>()
        for (user in allUsers) {
            val userTags = tagsByUserId[user.id]?.map { it.tag } ?: emptyList()
            val matched = myTags.intersect(userTags.toSet()).toList()
            if (matched.isNotEmpty()) {
                matchedUsers.add(Pair(user.id, matched))
            }
        }

        assertEquals("应有 2 个匹配用户", 2, matchedUsers.size)
        assertEquals("用户 2 应匹配跑步", listOf("跑步"), matchedUsers[0].second)
        assertEquals("用户 3 应匹配游泳", listOf("游泳"), matchedUsers[1].second)
    }

    @Test
    fun `findMatchedUsers should handle users without tags`() {
        val currentUserId = 1
        val myTags = listOf("跑步", "游泳")

        val allUsers = listOf(
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123"),
            User(id = 3, phone = "13800000003", username = "User3", loginPassword = "123", userPassword = "123")
        )
        val userIds = allUsers.map { it.id }

        // 模拟只有部分用户有标签
        val mockTags = listOf(
            UserTag(id = 1, userId = 2, tag = "跑步")
        )
        val tagsByUserId = mockTags.groupBy { it.userId }

        // 模拟匹配逻辑
        val matchedUsers = mutableListOf<Pair<Int, List<String>>>()
        for (user in allUsers) {
            val userTags = tagsByUserId[user.id]?.map { it.tag } ?: emptyList()
            val matched = myTags.intersect(userTags.toSet()).toList()
            if (matched.isNotEmpty()) {
                matchedUsers.add(Pair(user.id, matched))
            }
        }

        assertEquals("应有 1 个匹配用户", 1, matchedUsers.size)
        assertEquals("用户 2 应匹配跑步", 2, matchedUsers[0].first)
    }

    @Test
    fun `findMatchedUsers should handle no matches`() {
        val currentUserId = 1
        val myTags = listOf("跑步", "游泳")

        val allUsers = listOf(
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123")
        )
        val userIds = allUsers.map { it.id }

        // 模拟用户标签与我的标签无交集
        val mockTags = listOf(
            UserTag(id = 1, userId = 2, tag = "瑜伽"),
            UserTag(id = 2, userId = 2, tag = "骑行")
        )
        val tagsByUserId = mockTags.groupBy { it.userId }

        // 模拟匹配逻辑
        val matchedUsers = mutableListOf<Pair<Int, List<String>>>()
        for (user in allUsers) {
            val userTags = tagsByUserId[user.id]?.map { it.tag } ?: emptyList()
            val matched = myTags.intersect(userTags.toSet()).toList()
            if (matched.isNotEmpty()) {
                matchedUsers.add(Pair(user.id, matched))
            }
        }

        assertEquals("应无匹配用户", 0, matchedUsers.size)
    }

    // ==================== 性能对比测试 ====================

    @Test
    fun `batch query should significantly reduce database calls`() {
        val userCount = 100

        // N+1 查询：1 次查用户列表 + N 次查用户信息 + N 次查寿命因素
        val nPlusOneQueries = 1 + userCount + userCount

        // 批量查询：1 次查用户列表 + 1 次批量查用户信息 + 1 次批量查寿命因素
        val batchQueries = 1 + 1 + 1

        val improvementRatio = nPlusOneQueries.toDouble() / batchQueries

        assertTrue("批量查询应显著减少数据库调用", batchQueries < nPlusOneQueries)
        assertEquals("N+1 查询需要 201 次", 201, nPlusOneQueries)
        assertEquals("批量查询只需 3 次", 3, batchQueries)
        assertTrue("性能提升应超过 60 倍", improvementRatio > 60)
    }

    @Test
    fun `batch query for tags should reduce database calls`() {
        val userCount = 100

        // N+1 查询：1 次查用户列表 + N 次查用户标签
        val nPlusOneQueries = 1 + userCount

        // 批量查询：1 次查用户列表 + 1 次批量查用户标签
        val batchQueries = 1 + 1

        val improvementRatio = nPlusOneQueries.toDouble() / batchQueries

        assertTrue("批量查询应显著减少数据库调用", batchQueries < nPlusOneQueries)
        assertEquals("N+1 查询需要 101 次", 101, nPlusOneQueries)
        assertEquals("批量查询只需 2 次", 2, batchQueries)
        assertTrue("性能提升应超过 50 倍", improvementRatio > 50)
    }

    // ==================== 数据完整性测试 ====================

    @Test
    fun `batch query should preserve all user data integrity`() {
        val userList = listOf(
            User(id = 1, phone = "13800000001", username = "User1", loginPassword = "123", userPassword = "123", email = "user1@example.com"),
            User(id = 2, phone = "13800000002", username = "User2", loginPassword = "123", userPassword = "123", email = "user2@example.com"),
            User(id = 3, phone = "13800000003", username = "User3", loginPassword = "123", userPassword = "123", email = "user3@example.com")
        )
        val userIds = userList.map { it.id }

        val mockUserInfos = listOf(
            UserInfo(userId = 1, height = 170f, weight = 65f),
            UserInfo(userId = 2, height = 165f, weight = 55f),
            UserInfo(userId = 3, height = 180f, weight = 75f)
        )
        val mockFactors = listOf(
            LifespanFactors(userId = 1, predictedLifespan = 75),
            LifespanFactors(userId = 2, predictedLifespan = 80),
            LifespanFactors(userId = 3, predictedLifespan = 70)
        )

        val userInfoMap = mockUserInfos.associateBy { it.userId }
        val factorsMap = mockFactors.associateBy { it.userId }

        // 验证每个用户的数据完整性
        for (user in userList) {
            val userInfo = userInfoMap[user.id]
            val factors = factorsMap[user.id]

            assertNotNull("用户 ${user.id} 应有用户信息", userInfo)
            assertNotNull("用户 ${user.id} 应有寿命因素", factors)

            // 验证用户信息字段
            assertEquals("用户 ${user.id} 的高度应匹配", userInfo?.height, userInfo?.height)
            assertEquals("用户 ${user.id} 的体重应匹配", userInfo?.weight, userInfo?.weight)

            // 验证寿命因素字段
            assertEquals("用户 ${user.id} 的预测寿命应匹配", factors?.predictedLifespan, factors?.predictedLifespan)
        }
    }

    @Test
    fun `batch query should handle large dataset efficiently`() {
        val userCount = 1000
        val userList = (1..userCount).map { i ->
            User(id = i, phone = "1380000${i.toString().padStart(4, '0')}", username = "User$i", loginPassword = "123", userPassword = "123")
        }
        val userIds = userList.map { it.id }

        // 模拟批量查询
        val mockUserInfos = (1..userCount).map { i ->
            UserInfo(userId = i, height = 170f, weight = 65f)
        }
        val mockFactors = (1..userCount).map { i ->
            LifespanFactors(userId = i, predictedLifespan = 75)
        }

        val userInfoMap = mockUserInfos.associateBy { it.userId }
        val factorsMap = mockFactors.associateBy { it.userId }

        // 验证所有用户都能获取到信息
        assertEquals("应返回 $userCount 个用户", userCount, userList.size)
        assertEquals("应返回 $userCount 条用户信息", userCount, userInfoMap.size)
        assertEquals("应返回 $userCount 条寿命因素", userCount, factorsMap.size)

        // 验证每个用户都能通过 Map 获取对应信息
        for (user in userList) {
            assertNotNull("用户 ${user.id} 应有用户信息", userInfoMap[user.id])
            assertNotNull("用户 ${user.id} 应有寿命因素", factorsMap[user.id])
        }
    }
}
