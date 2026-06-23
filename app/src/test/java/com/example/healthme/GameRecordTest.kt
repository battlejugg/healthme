package com.example.healthme

import org.junit.Assert.*
import org.junit.Test

/**
 * 游戏记录保存单元测试
 * 测试数据持久化、查询等功能
 */
class GameRecordTest {

    // ==================== 游戏记录模型测试 ====================

    @Test
    fun `GameRecord should store basic info`() {
        val record = GameRecord(
            id = 1,
            userId = 123,
            gameType = "guandan",
            gameMode = "multiplayer",
            result = "win",
            score = 100,
            timestamp = System.currentTimeMillis()
        )
        assertEquals(1, record.id)
        assertEquals(123, record.userId)
        assertEquals("guandan", record.gameType)
        assertEquals("multiplayer", record.gameMode)
        assertEquals("win", record.result)
        assertEquals(100, record.score)
    }

    @Test
    fun `GameRecord should have default timestamp`() {
        val beforeTime = System.currentTimeMillis()
        val record = GameRecord(
            id = 1,
            userId = 123,
            gameType = "guandan",
            gameMode = "single",
            result = "lose",
            score = 0
        )
        val afterTime = System.currentTimeMillis()
        assertTrue(record.timestamp in beforeTime..afterTime)
    }

    @Test
    fun `GameRecord should support different game types`() {
        val guandanRecord = GameRecord(
            id = 1,
            userId = 123,
            gameType = "guandan",
            gameMode = "single",
            result = "win",
            score = 100
        )
        val game24Record = GameRecord(
            id = 2,
            userId = 123,
            gameType = "game24",
            gameMode = "single",
            result = "win",
            score = 150
        )
        assertEquals("guandan", guandanRecord.gameType)
        assertEquals("game24", game24Record.gameType)
    }

    @Test
    fun `GameRecord should support different game modes`() {
        val singleRecord = GameRecord(
            id = 1,
            userId = 123,
            gameType = "guandan",
            gameMode = "single",
            result = "win",
            score = 100
        )
        val multiplayerRecord = GameRecord(
            id = 2,
            userId = 123,
            gameType = "guandan",
            gameMode = "multiplayer",
            result = "win",
            score = 100
        )
        assertEquals("single", singleRecord.gameMode)
        assertEquals("multiplayer", multiplayerRecord.gameMode)
    }

    // ==================== 记录查询测试 ====================

    @Test
    fun `filter records by game type`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "win", score = 150),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0)
        )

        val guandanRecords = records.filter { it.gameType == "guandan" }
        assertEquals(2, guandanRecords.size)
        assertTrue(guandanRecords.all { it.gameType == "guandan" })
    }

    @Test
    fun `filter records by game mode`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "multiplayer", result = "win", score = 150),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0)
        )

        val multiplayerRecords = records.filter { it.gameMode == "multiplayer" }
        assertEquals(2, multiplayerRecords.size)
        assertTrue(multiplayerRecords.all { it.gameMode == "multiplayer" })
    }

    @Test
    fun `filter records by result`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "lose", score = 0),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "win", score = 100)
        )

        val winRecords = records.filter { it.result == "win" }
        assertEquals(2, winRecords.size)
        assertTrue(winRecords.all { it.result == "win" })
    }

    @Test
    fun `calculate win rate from records`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "guandan", gameMode = "single", result = "lose", score = 0),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "win", score = 100),
            GameRecord(id = 4, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0)
        )

        val totalGames = records.size
        val winGames = records.count { it.result == "win" }
        val winRate = winGames.toDouble() / totalGames

        assertEquals(4, totalGames)
        assertEquals(2, winGames)
        assertEquals(0.5, winRate, 0.01)
    }

    @Test
    fun `calculate total score from records`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "win", score = 150),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0)
        )

        val totalScore = records.sumOf { it.score }
        assertEquals(250, totalScore)
    }

    @Test
    fun `get recent records`() {
        val now = System.currentTimeMillis()
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100, timestamp = now - 100000),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "win", score = 150, timestamp = now - 50000),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0, timestamp = now)
        )

        val recentRecords = records.sortedByDescending { it.timestamp }.take(2)
        assertEquals(2, recentRecords.size)
        assertEquals(now, recentRecords[0].timestamp)
        assertEquals(now - 50000, recentRecords[1].timestamp)
    }

    // ==================== 统计功能测试 ====================

    @Test
    fun `count games by type`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "win", score = 150),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "lose", score = 0),
            GameRecord(id = 4, userId = 123, gameType = "game24", gameMode = "multiplayer", result = "win", score = 200)
        )

        val guandanCount = records.count { it.gameType == "guandan" }
        val game24Count = records.count { it.gameType == "game24" }

        assertEquals(2, guandanCount)
        assertEquals(2, game24Count)
    }

    @Test
    fun `count wins by game type`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "game24", gameMode = "single", result = "lose", score = 0),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "win", score = 100),
            GameRecord(id = 4, userId = 123, gameType = "game24", gameMode = "multiplayer", result = "win", score = 200)
        )

        val guandanWins = records.count { it.gameType == "guandan" && it.result == "win" }
        val game24Wins = records.count { it.gameType == "game24" && it.result == "win" }

        assertEquals(2, guandanWins)
        assertEquals(1, game24Wins)
    }

    @Test
    fun `calculate average score`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "guandan", gameMode = "single", result = "lose", score = 0),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "multiplayer", result = "win", score = 150)
        )

        val totalScore = records.sumOf { it.score }
        val averageScore = totalScore.toDouble() / records.size

        assertEquals(250, totalScore)
        assertEquals(83.33, averageScore, 0.1)
    }

    @Test
    fun `get longest win streak`() {
        val records = listOf(
            GameRecord(id = 1, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 2, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 3, userId = 123, gameType = "guandan", gameMode = "single", result = "lose", score = 0),
            GameRecord(id = 4, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 5, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100),
            GameRecord(id = 6, userId = 123, gameType = "guandan", gameMode = "single", result = "win", score = 100)
        )

        var maxStreak = 0
        var currentStreak = 0
        for (record in records) {
            if (record.result == "win") {
                currentStreak++
                maxStreak = maxOf(maxStreak, currentStreak)
            } else {
                currentStreak = 0
            }
        }

        assertEquals(3, maxStreak)
    }
}
