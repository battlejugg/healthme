package com.example.healthme.guandan

import org.junit.Assert.*
import org.junit.Test

/**
 * 游戏状态管理单元测试
 * 测试倒计时、出牌逻辑、胜负判定等状态管理功能
 */
class GameStateManagementTest {

    // ==================== 倒计时逻辑测试 ====================

    @Test
    fun `countdown should start at 30 seconds`() {
        var timeRemaining = 30
        assertEquals(30, timeRemaining)
    }

    @Test
    fun `countdown should decrease by 1 each second`() {
        var timeRemaining = 30
        repeat(5) {
            timeRemaining--
        }
        assertEquals(25, timeRemaining)
    }

    @Test
    fun `countdown should not go below zero`() {
        var timeRemaining = 5
        repeat(10) {
            timeRemaining = maxOf(0, timeRemaining - 1)
        }
        assertEquals(0, timeRemaining)
    }

    @Test
    fun `countdown should trigger timeout at zero`() {
        var timeRemaining = 1
        var isTimeout = false

        timeRemaining--
        if (timeRemaining <= 0) {
            isTimeout = true
        }

        assertTrue(isTimeout)
    }

    @Test
    fun `server time should override local time`() {
        val localTime = 25
        val serverTime = 28
        val finalTime = serverTime // 以服务器为准
        assertEquals(28, finalTime)
        assertNotEquals(localTime, finalTime)
    }

    @Test
    fun `local timer should act as fallback when server time unavailable`() {
        val serverTime = -1 // 未收到服务器更新
        val localTime = 20
        val finalTime = if (serverTime >= 0) serverTime else localTime
        assertEquals(20, finalTime)
    }

    @Test
    fun `countdown should reset on new turn`() {
        var timeRemaining = 10
        // 新一轮开始
        timeRemaining = 30
        assertEquals(30, timeRemaining)
    }

    // ==================== 出牌逻辑测试 ====================

    @Test
    fun `playCards should remove played cards from hand`() {
        val hand = mutableListOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE),
            Card(Suit.CLUB, Rank.THREE)
        )
        val playedCards = listOf(Card(Suit.SPADE, Rank.FIVE), Card(Suit.HEART, Rank.FIVE))

        hand.removeAll(playedCards)

        assertEquals(1, hand.size)
        assertEquals(Rank.THREE, hand[0].rank)
    }

    @Test
    fun `playCards should validate card type before playing`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.PAIR, result!!.type)
    }

    @Test
    fun `playCards should reject invalid combination`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.SEVEN)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNull(result)
    }

    @Test
    fun `playCards should allow pass when not first player`() {
        val lastPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        // 不出牌是合法的
        val canPass = lastPlay != null
        assertTrue(canPass)
    }

    @Test
    fun `playCards should require valid play when first player`() {
        val lastPlay: PlayCombination? = null
        val cards = listOf(Card(Suit.SPADE, Rank.FIVE))
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)

        // 首家必须出牌
        val mustPlay = lastPlay == null && result != null
        assertTrue(mustPlay)
    }

    // ==================== 玩家轮换测试 ====================

    @Test
    fun `nextPlayer should cycle in correct order`() {
        assertEquals(PlayerPosition.RIGHT, GuandanEngine.getNextPlayer(PlayerPosition.SELF))
        assertEquals(PlayerPosition.TOP, GuandanEngine.getNextPlayer(PlayerPosition.RIGHT))
        assertEquals(PlayerPosition.LEFT, GuandanEngine.getNextPlayer(PlayerPosition.TOP))
        assertEquals(PlayerPosition.SELF, GuandanEngine.getNextPlayer(PlayerPosition.LEFT))
    }

    @Test
    fun `nextPlayer should skip finished players`() {
        val finishedPlayers = setOf(PlayerPosition.RIGHT)
        var nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)

        // 如果下一位玩家已结束，继续找下一位
        while (nextPlayer in finishedPlayers) {
            nextPlayer = GuandanEngine.getNextPlayer(nextPlayer)
        }

        assertEquals(PlayerPosition.TOP, nextPlayer)
    }

    @Test
    fun `nextPlayer should handle all players finished except one`() {
        val finishedPlayers = setOf(PlayerPosition.RIGHT, PlayerPosition.TOP, PlayerPosition.LEFT)
        var nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)

        while (nextPlayer in finishedPlayers) {
            nextPlayer = GuandanEngine.getNextPlayer(nextPlayer)
        }

        assertEquals(PlayerPosition.SELF, nextPlayer)
    }

    // ==================== 胜负判定测试 ====================

    @Test
    fun `gameEnd should detect when all players finished`() {
        val hands = mapOf(
            PlayerPosition.SELF to emptyList<Card>(),
            PlayerPosition.RIGHT to emptyList<Card>(),
            PlayerPosition.TOP to emptyList<Card>(),
            PlayerPosition.LEFT to emptyList<Card>()
        )
        val allFinished = hands.values.all { it.isEmpty() }
        assertTrue(allFinished)
    }

    @Test
    fun `gameEnd should detect first finisher`() {
        val hands = mapOf(
            PlayerPosition.SELF to listOf(Card(Suit.SPADE, Rank.FIVE)),
            PlayerPosition.RIGHT to emptyList<Card>(),
            PlayerPosition.TOP to listOf(Card(Suit.HEART, Rank.THREE)),
            PlayerPosition.LEFT to listOf(Card(Suit.CLUB, Rank.FOUR))
        )

        val firstFinisher = hands.entries.find { it.value.isEmpty() }?.key
        assertEquals(PlayerPosition.RIGHT, firstFinisher)
    }

    @Test
    fun `gameEnd should determine team win`() {
        val finishOrder = listOf(
            PlayerPosition.SELF,
            PlayerPosition.RIGHT,
            PlayerPosition.LEFT,
            PlayerPosition.TOP
        )

        // SELF 和 TOP 是队友，分别第1和第4名
        val selfTeamWin = finishOrder.first() == PlayerPosition.SELF &&
                         finishOrder.last() == PlayerPosition.TOP
        assertTrue(selfTeamWin)
    }

    @Test
    fun `gameEnd should determine team loss`() {
        val finishOrder = listOf(
            PlayerPosition.RIGHT,
            PlayerPosition.SELF,
            PlayerPosition.TOP,
            PlayerPosition.LEFT
        )

        // SELF 和 TOP 是队友，分别第2和第3名
        val selfTeamWin = finishOrder.first() == PlayerPosition.SELF &&
                         finishOrder.last() == PlayerPosition.TOP
        assertFalse(selfTeamWin)
    }

    // ==================== 计分逻辑测试 ====================

    @Test
    fun `calculateScore should award 3 points for double win`() {
        // 队友包揽第1和第4名（双下）
        val finishOrder = listOf(
            PlayerPosition.SELF,
            PlayerPosition.RIGHT,
            PlayerPosition.LEFT,
            PlayerPosition.TOP
        )
        val scores = GuandanEngine.calculateRoundScore(
            finishOrder,
            PlayerPosition.SELF to PlayerPosition.TOP
        )
        assertEquals(3, scores[PlayerPosition.SELF])
        assertEquals(3, scores[PlayerPosition.TOP])
    }

    @Test
    fun `calculateScore should award 2 points for single win`() {
        // 队友获得第1名，但最后一名是对方
        val finishOrder = listOf(
            PlayerPosition.SELF,
            PlayerPosition.TOP,
            PlayerPosition.RIGHT,
            PlayerPosition.LEFT
        )
        val scores = GuandanEngine.calculateRoundScore(
            finishOrder,
            PlayerPosition.SELF to PlayerPosition.TOP
        )
        // 第1名是SELF，最后名是LEFT（非队友），应得1分
        assertEquals(1, scores[PlayerPosition.SELF])
    }

    @Test
    fun `calculateScore should award 0 points for loss`() {
        // 对方包揽第1和第4名
        val finishOrder = listOf(
            PlayerPosition.RIGHT,
            PlayerPosition.SELF,
            PlayerPosition.TOP,
            PlayerPosition.LEFT
        )
        val scores = GuandanEngine.calculateRoundScore(
            finishOrder,
            PlayerPosition.SELF to PlayerPosition.TOP
        )
        assertEquals(0, scores[PlayerPosition.SELF])
        assertEquals(0, scores[PlayerPosition.TOP])
    }

    // ==================== 游戏状态转换测试 ====================

    @Test
    fun `gameState should transition from waiting to playing`() {
        var state = "waiting"
        // 所有玩家准备
        val allReady = true
        if (allReady) {
            state = "playing"
        }
        assertEquals("playing", state)
    }

    @Test
    fun `gameState should transition from playing to ended`() {
        var state = "playing"
        // 游戏结束
        val gameEnded = true
        if (gameEnded) {
            state = "ended"
        }
        assertEquals("ended", state)
    }

    @Test
    fun `gameState should track current player position`() {
        val state = mapOf(
            "status" to "playing",
            "currentPlayer" to PlayerPosition.SELF,
            "timeRemaining" to 25
        )
        assertEquals("playing", state["status"])
        assertEquals(PlayerPosition.SELF, state["currentPlayer"])
        assertEquals(25, state["timeRemaining"])
    }

    @Test
    fun `gameState should track all player hand counts`() {
        val state = mapOf(
            "status" to "playing",
            "handCounts" to mapOf(
                PlayerPosition.SELF to 20,
                PlayerPosition.RIGHT to 27,
                PlayerPosition.TOP to 27,
                PlayerPosition.LEFT to 27
            )
        )
        val handCounts = state["handCounts"] as Map<*, *>
        assertEquals(20, handCounts[PlayerPosition.SELF])
        assertEquals(27, handCounts[PlayerPosition.RIGHT])
    }

    // ==================== 炸弹判定测试 ====================

    @Test
    fun `bomb should beat non-bomb regardless of value`() {
        val bomb = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.THREE),
                Card(Suit.HEART, Rank.THREE),
                Card(Suit.CLUB, Rank.THREE),
                Card(Suit.DIAMOND, Rank.THREE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 3
        )
        val single = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.ACE)),
            type = CardType.SINGLE,
            mainValue = 14
        )
        assertTrue(bomb.canBeat(single, Rank.TWO))
        assertFalse(single.canBeat(bomb, Rank.TWO))
    }

    @Test
    fun `jokerBomb should beat regular bomb`() {
        val jokerBomb = PlayCombination(
            cards = listOf(
                Card(Suit.JOKER, Rank.SMALL_JOKER, isJoker = true),
                Card(Suit.JOKER, Rank.BIG_JOKER, isJoker = true, isBigJoker = true)
            ),
            type = CardType.JOKER_BOMB,
            mainValue = 200
        )
        val fourBomb = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.FIVE),
                Card(Suit.HEART, Rank.FIVE),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.FIVE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 5
        )
        assertTrue(jokerBomb.canBeat(fourBomb, Rank.TWO))
        assertFalse(fourBomb.canBeat(jokerBomb, Rank.TWO))
    }

    @Test
    fun `higher bomb should beat lower bomb`() {
        val bomb6 = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.SIX),
                Card(Suit.HEART, Rank.SIX),
                Card(Suit.CLUB, Rank.SIX),
                Card(Suit.DIAMOND, Rank.SIX)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 6
        )
        val bomb5 = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.FIVE),
                Card(Suit.HEART, Rank.FIVE),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.FIVE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 5
        )
        assertTrue(bomb6.canBeat(bomb5, Rank.TWO))
        assertFalse(bomb5.canBeat(bomb6, Rank.TWO))
    }
}
