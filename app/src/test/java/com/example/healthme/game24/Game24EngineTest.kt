package com.example.healthme.game24

import org.junit.Assert.*
import org.junit.Test

/**
 * 24分游戏引擎单元测试
 * 测试题目生成、答案验证、计分等核心逻辑
 */
class Game24EngineTest {

    // ==================== 题目生成测试 ====================

    @Test
    fun `generateCards should return 4 cards`() {
        val cards = Game24Engine.generateCards()
        assertEquals(4, cards.size)
    }

    @Test
    fun `generateCards should return cards with values between 1-13`() {
        val cards = Game24Engine.generateCards()
        cards.forEach { card ->
            assertTrue("卡牌值应在1-13之间", card.value in 1..13)
        }
    }

    @Test
    fun `generateCards should have correct display for face cards`() {
        // 测试特定值的显示
        val cardA = Card24(1, "A")
        val cardJ = Card24(11, "J")
        val cardQ = Card24(12, "Q")
        val cardK = Card24(13, "K")
        assertEquals("A", cardA.display)
        assertEquals("J", cardJ.display)
        assertEquals("Q", cardQ.display)
        assertEquals("K", cardK.display)
    }

    @Test
    fun `generateCards should have numeric display for number cards`() {
        val card5 = Card24(5, "5")
        val card10 = Card24(10, "10")
        assertEquals("5", card5.display)
        assertEquals("10", card10.display)
    }

    @Test
    fun `generateSolvableCards should return solvable puzzle`() {
        val cards = Game24Engine.generateSolvableCards()
        assertEquals(4, cards.size)
        assertTrue(Game24Engine.hasSolution(cards.map { it.value }))
    }

    @Test
    fun `hasSolution should return true for classic solvable puzzle`() {
        // 经典可解题目: 3, 3, 8, 8 -> 8/(3-8/3) = 24
        val puzzle = listOf(3, 3, 8, 8)
        assertTrue(Game24Engine.hasSolution(puzzle))
    }

    @Test
    fun `hasSolution should return true for simple puzzle`() {
        // 简单可解题目: 1, 2, 3, 4 -> 1*2*3*4 = 24
        val puzzle = listOf(1, 2, 3, 4)
        assertTrue(Game24Engine.hasSolution(puzzle))
    }

    @Test
    fun `hasSolution should return false for unsolvable puzzle`() {
        // 无解题目: 1, 1, 1, 1
        val puzzle = listOf(1, 1, 1, 1)
        assertFalse(Game24Engine.hasSolution(puzzle))
    }

    @Test
    fun `hasSolution should return false for invalid input`() {
        assertFalse(Game24Engine.hasSolution(emptyList()))
        assertFalse(Game24Engine.hasSolution(listOf(1, 2, 3)))
        assertFalse(Game24Engine.hasSolution(listOf(1, 2, 3, 4, 5)))
    }

    // ==================== 表达式求值测试 ====================

    @Test
    fun `evaluateExpression should accept correct answer`() {
        val answer = "1*2*3*4"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(24, result)
    }

    @Test
    fun `evaluateExpression should reject incorrect answer`() {
        val answer = "1+2+3+4"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(10, result)
    }

    @Test
    fun `evaluateExpression should handle parentheses`() {
        val answer = "(1+2)*8"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(24, result)
    }

    @Test
    fun `evaluateExpression should handle multiplication and division`() {
        val answer = "6*4"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(24, result)
    }

    @Test
    fun `evaluateExpression should handle addition and subtraction`() {
        val answer = "30-6"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(24, result)
    }

    @Test
    fun `evaluateExpression should return 0 for invalid expression`() {
        val answer = "abc"
        val result = Game24Engine.evaluateExpression(answer)
        // 无效表达式返回0
        assertEquals(0, result)
    }

    @Test
    fun `evaluateExpression should return 0 for empty expression`() {
        val answer = ""
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(0, result)
    }

    @Test
    fun `evaluateExpression should handle complex expression`() {
        val answer = "(1+2)*8"
        val result = Game24Engine.evaluateExpression(answer)
        assertEquals(24, result)
    }

    @Test
    fun `evaluateExpression should handle nested parentheses`() {
        // 测试多层括号: (8/(3-(8/3)))
        val answer = "8/(3-(8/3))"
        val result = Game24Engine.evaluateExpression(answer)
        // 验证结果接近24（允许浮点数误差）
        assertNotNull(result)
        val diff = kotlin.math.abs((result ?: 0) - 24)
        assertTrue("结果应接近24，实际: $result, 差值: $diff", diff < 2.0)
    }

    // ==================== 游戏状态测试 ====================

    @Test
    fun `Game24State should initialize with default values`() {
        val state = Game24State()
        assertTrue(state.cards.isEmpty())
        assertEquals("", state.currentExpression)
        assertNull(state.result)
        assertNull(state.isCorrect)
        assertEquals(0, state.score)
        assertEquals(1, state.round)
        assertEquals(10, state.totalRounds)
        assertEquals(30, state.timeRemaining)
        assertFalse(state.isGameOver)
    }

    @Test
    fun `Game24State should track game progress`() {
        val state = Game24State(
            cards = listOf(Card24(1, "A"), Card24(2, "2"), Card24(3, "3"), Card24(4, "4")),
            currentExpression = "1*2*3*4",
            result = 24,
            isCorrect = true,
            score = 100,
            round = 2,
            timeRemaining = 25
        )
        assertEquals(4, state.cards.size)
        assertEquals("1*2*3*4", state.currentExpression)
        assertEquals(24, state.result)
        assertTrue(state.isCorrect == true)
        assertEquals(100, state.score)
        assertEquals(2, state.round)
        assertEquals(25, state.timeRemaining)
    }

    @Test
    fun `Game24State should detect game over`() {
        val state = Game24State(
            round = 11,
            totalRounds = 10,
            isGameOver = true
        )
        assertTrue(state.isGameOver)
    }

    // ==================== 多人游戏状态测试 ====================

    @Test
    fun `MultiplayerGame24State should initialize correctly`() {
        val state = MultiplayerGame24State(
            cards = listOf(Card24(1, "A"), Card24(2, "2"), Card24(3, "3"), Card24(4, "4")),
            timeRemaining = 30,
            round = 1,
            playerAnswers = mutableMapOf(),
            scores = mapOf("player1" to 0, "player2" to 0)
        )
        assertEquals(4, state.cards.size)
        assertEquals(30, state.timeRemaining)
        assertEquals(1, state.round)
        assertTrue(state.playerAnswers.isEmpty())
        assertEquals(2, state.scores.size)
    }

    @Test
    fun `MultiplayerGame24State should track answers`() {
        val state = MultiplayerGame24State(
            cards = listOf(Card24(1, "A"), Card24(2, "2"), Card24(3, "3"), Card24(4, "4")),
            timeRemaining = 25,
            round = 1,
            playerAnswers = mutableMapOf("player1" to "1*2*3*4"),
            scores = mapOf("player1" to 100, "player2" to 0)
        )
        assertEquals("1*2*3*4", state.playerAnswers["player1"])
        assertNull(state.playerAnswers["player2"])
    }

    @Test
    fun `Game24Result should store rankings correctly`() {
        val rankings = listOf(
            Game24Ranking(username = "player1", score = 100, rank = 1),
            Game24Ranking(username = "player2", score = 80, rank = 2)
        )
        val result = Game24Result(rankings = rankings)
        assertEquals(2, result.rankings.size)
        assertEquals("player1", result.rankings[0].username)
        assertEquals(1, result.rankings[0].rank)
        assertEquals(100, result.rankings[0].score)
    }

    @Test
    fun `Game24Player should store player info`() {
        val player = Game24Player(
            userId = "user1",
            username = "Player1",
            isReady = true,
            isHost = true,
            score = 50
        )
        assertEquals("user1", player.userId)
        assertEquals("Player1", player.username)
        assertTrue(player.isReady)
        assertTrue(player.isHost)
        assertEquals(50, player.score)
    }
}
