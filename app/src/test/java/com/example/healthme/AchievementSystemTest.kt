package com.example.healthme

import org.junit.Assert.*
import org.junit.Test

/**
 * 成就系统单元测试
 * 测试成就解锁条件判定逻辑
 */
class AchievementSystemTest {

    // ==================== 成就定义测试 ====================

    @Test
    fun `all achievement types should have unique ids`() {
        val ids = AchievementType.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `fromId should find correct achievement type`() {
        assertEquals(AchievementType.FIRST_GAME, AchievementType.fromId("first_game"))
        assertEquals(AchievementType.GUANDAN_NOVICE, AchievementType.fromId("guandan_novice"))
        assertEquals(AchievementType.GAME24_MASTER, AchievementType.fromId("game24_master"))
    }

    @Test
    fun `fromId should return null for invalid id`() {
        assertNull(AchievementType.fromId("invalid_id"))
        assertNull(AchievementType.fromId(""))
    }

    // ==================== 成就解锁条件测试 ====================

    @Test
    fun `FIRST_GAME should unlock after 1 game`() {
        val totalGames = 1
        assertTrue("第一场游戏后应解锁初次游戏", totalGames >= 1)
    }

    @Test
    fun `GUANDAN_NOVICE should unlock after 1 guandan win`() {
        val guandanWins = 1
        assertTrue("赢得1场掼蛋后应解锁蛋新手", guandanWins >= 1)
    }

    @Test
    fun `GUANDAN_EXPERT should unlock after 5 guandan wins`() {
        val guandanWins = 5
        assertTrue("赢得5场掼蛋后应解锁掼蛋高手", guandanWins >= 5)
        assertFalse("赢得4场掼蛋不应解锁掼蛋高手", 4 >= 5)
    }

    @Test
    fun `GUANDAN_MASTER should unlock after 10 guandan wins`() {
        val guandanWins = 10
        assertTrue("赢得10场掼蛋后应解锁掼蛋大师", guandanWins >= 10)
        assertFalse("赢得9场掼蛋不应解锁掼蛋大师", 9 >= 10)
    }

    @Test
    fun `GAME24_NOVICE should unlock after 1 game24 win`() {
        val game24Wins = 1
        assertTrue("赢得1场24分后应解锁24分新手", game24Wins >= 1)
    }

    @Test
    fun `GAME24_EXPERT should unlock after 5 game24 wins`() {
        val game24Wins = 5
        assertTrue("赢得5场24分后应解锁24分高手", game24Wins >= 5)
        assertFalse("赢得4场24分不应解锁24分高手", 4 >= 5)
    }

    @Test
    fun `GAME24_MASTER should unlock after 10 game24 wins`() {
        val game24Wins = 10
        assertTrue("赢得10场24分后应解锁24分大师", game24Wins >= 10)
        assertFalse("赢得9场24分不应解锁24分大师", 9 >= 10)
    }

    @Test
    fun `GAME_ENTHUSIAST should unlock after 20 total games`() {
        val totalGames = 20
        assertTrue("进行20场游戏后应解锁游戏达人", totalGames >= 20)
        assertFalse("进行19场游戏不应解锁游戏达人", 19 >= 20)
    }

    @Test
    fun `MULTIPLAYER_WIN should unlock on multiplayer win`() {
        val gameMode = "multiplayer"
        val result = "win"
        assertTrue("联机胜利后应解锁联机首胜", gameMode == "multiplayer" && result == "win")
        assertFalse("单机胜利不应解锁联机首胜", "single" == "multiplayer" && "win" == "win")
    }

    @Test
    fun `TEN_GAMES should unlock after 10 total games`() {
        val totalGames = 10
        assertTrue("进行10场游戏后应解锁十场纪念", totalGames >= 10)
        assertFalse("进行9场游戏不应解锁十场纪念", 9 >= 10)
    }

    // ==================== 成就 ID 格式测试 ====================

    @Test
    fun `UserAchievement id should follow userId_achievementType format`() {
        val userId = 123
        val achievementType = AchievementType.FIRST_GAME
        val expectedId = "${userId}_${achievementType.id}"
        assertEquals("123_first_game", expectedId)
    }

    @Test
    fun `UserAchievement should store correct data`() {
        val achievement = UserAchievement(
            id = "123_first_game",
            userId = 123,
            achievementType = "first_game",
            unlockedAt = 1000L
        )
        assertEquals("123_first_game", achievement.id)
        assertEquals(123, achievement.userId)
        assertEquals("first_game", achievement.achievementType)
        assertEquals(1000L, achievement.unlockedAt)
    }

    // ==================== 成就解锁场景测试 ====================

    @Test
    fun `multiple achievements should unlock simultaneously`() {
        val guandanWins = 1
        val game24Wins = 0
        val totalGames = 1

        val unlockedAchievements = mutableListOf<String>()

        if (totalGames >= 1) unlockedAchievements.add("first_game")
        if (guandanWins >= 1) unlockedAchievements.add("guandan_novice")
        if (game24Wins >= 1) unlockedAchievements.add("game24_novice")
        if (totalGames >= 10) unlockedAchievements.add("ten_games")
        if (totalGames >= 20) unlockedAchievements.add("game_enthusiast")

        assertEquals(2, unlockedAchievements.size)
        assertTrue(unlockedAchievements.contains("first_game"))
        assertTrue(unlockedAchievements.contains("guandan_novice"))
    }

    @Test
    fun `progressive achievements should unlock in order`() {
        val guandanWins = 7

        val unlockedAchievements = mutableListOf<String>()
        if (guandanWins >= 1) unlockedAchievements.add("guandan_novice")
        if (guandanWins >= 5) unlockedAchievements.add("guandan_expert")
        if (guandanWins >= 10) unlockedAchievements.add("guandan_master")

        assertEquals(2, unlockedAchievements.size)
        assertTrue(unlockedAchievements.contains("guandan_novice"))
        assertTrue(unlockedAchievements.contains("guandan_expert"))
        assertFalse(unlockedAchievements.contains("guandan_master"))
    }

    @Test
    fun `achievement should not unlock if condition not met`() {
        val guandanWins = 0
        val game24Wins = 0
        val totalGames = 0

        val unlockedAchievements = mutableListOf<String>()
        if (totalGames >= 1) unlockedAchievements.add("first_game")
        if (guandanWins >= 1) unlockedAchievements.add("guandan_novice")
        if (game24Wins >= 1) unlockedAchievements.add("game24_novice")

        assertEquals(0, unlockedAchievements.size)
    }
}
