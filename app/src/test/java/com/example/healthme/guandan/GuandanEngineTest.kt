package com.example.healthme.guandan

import org.junit.Assert.*
import org.junit.Test

/**
 * 掼蛋游戏引擎单元测试
 * 测试发牌、牌型识别、出牌验证、胜负判定等核心逻辑
 */
class GuandanEngineTest {

    // ==================== 发牌逻辑测试 ====================

    @Test
    fun `createDeck should return 108 cards`() {
        val deck = GuandanEngine.createDeck()
        assertEquals(108, deck.size)
    }

    @Test
    fun `createDeck should contain two jokers of each type`() {
        val deck = GuandanEngine.createDeck()
        val smallJokers = deck.count { it.isJoker && !it.isBigJoker }
        val bigJokers = deck.count { it.isBigJoker }
        assertEquals(2, smallJokers)
        assertEquals(2, bigJokers)
    }

    @Test
    fun `createDeck should have 8 cards for each rank per deck`() {
        val deck = GuandanEngine.createDeck()
        val nonJokers = deck.filter { !it.isJoker }
        // Each rank should appear 8 times (4 suits × 2 decks)
        assertEquals(8, nonJokers.count { it.rank == Rank.FIVE })
        assertEquals(8, nonJokers.count { it.rank == Rank.ACE })
    }

    @Test
    fun `shuffleDeck should return same number of cards`() {
        val deck = GuandanEngine.createDeck()
        val shuffled = GuandanEngine.shuffleDeck(deck)
        assertEquals(deck.size, shuffled.size)
    }

    @Test
    fun `shuffleDeck should produce different order`() {
        val deck = GuandanEngine.createDeck()
        var different = false
        repeat(10) {
            val shuffled = GuandanEngine.shuffleDeck(deck)
            if (shuffled != deck) {
                different = true
            }
        }
        assertTrue("洗牌后应该有不同的顺序", different)
    }

    @Test
    fun `dealCards should distribute 27 cards to each of 4 players`() {
        val deck = GuandanEngine.createDeck()
        val hands = GuandanEngine.dealCards(deck)
        assertEquals(4, hands.size)
        assertEquals(27, hands[PlayerPosition.SELF]?.size)
        assertEquals(27, hands[PlayerPosition.RIGHT]?.size)
        assertEquals(27, hands[PlayerPosition.TOP]?.size)
        assertEquals(27, hands[PlayerPosition.LEFT]?.size)
    }

    @Test
    fun `dealCards should distribute all 108 cards`() {
        val deck = GuandanEngine.createDeck()
        val hands = GuandanEngine.dealCards(deck)
        val totalCards = hands.values.sumOf { it.size }
        assertEquals(108, totalCards)
    }

    @Test
    fun `dealCards should sort each player hand`() {
        val deck = GuandanEngine.createDeck()
        val hands = GuandanEngine.dealCards(deck)
        hands.values.forEach { hand ->
            for (i in 1 until hand.size) {
                assertTrue(hand[i].sortValue(Rank.TWO) >= hand[i - 1].sortValue(Rank.TWO))
            }
        }
    }

    // ==================== 牌型识别测试 ====================

    @Test
    fun `identifyCardType should recognize single card`() {
        val card = Card(Suit.SPADE, Rank.FIVE)
        val result = GuandanEngine.identifyCardType(listOf(card), Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.SINGLE, result!!.type)
    }

    @Test
    fun `identifyCardType should recognize pair`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.PAIR, result!!.type)
    }

    @Test
    fun `identifyCardType should recognize joker bomb`() {
        val cards = listOf(
            Card(Suit.JOKER, Rank.SMALL_JOKER, isJoker = true),
            Card(Suit.JOKER, Rank.BIG_JOKER, isJoker = true, isBigJoker = true)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.JOKER_BOMB, result!!.type)
        assertEquals(200, result.mainValue)
    }

    @Test
    fun `identifyCardType should recognize triple`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE),
            Card(Suit.CLUB, Rank.FIVE)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.TRIPLE, result!!.type)
    }

    @Test
    fun `identifyCardType should recognize four card bomb`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE),
            Card(Suit.CLUB, Rank.FIVE),
            Card(Suit.DIAMOND, Rank.FIVE)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.BOMB_FOUR, result!!.type)
    }

    @Test
    fun `identifyCardType should recognize triple with single`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.FIVE),
            Card(Suit.CLUB, Rank.FIVE),
            Card(Suit.SPADE, Rank.THREE)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNotNull(result)
        assertEquals(CardType.TRIPLE_WITH_SINGLE, result!!.type)
    }

    @Test
    fun `identifyCardType should return null for invalid combination`() {
        val cards = listOf(
            Card(Suit.SPADE, Rank.FIVE),
            Card(Suit.HEART, Rank.SEVEN)
        )
        val result = GuandanEngine.identifyCardType(cards, Rank.TWO)
        assertNull(result)
    }

    // ==================== 出牌验证测试 ====================

    @Test
    fun `isValidPlay should allow first play`() {
        val play = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        assertTrue(GuandanEngine.isValidPlay(play, null, null, PlayerPosition.SELF, Rank.TWO))
    }

    @Test
    fun `isValidPlay should allow higher single card`() {
        val lastPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        val newPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.EIGHT)),
            type = CardType.SINGLE,
            mainValue = 8
        )
        assertTrue(GuandanEngine.isValidPlay(newPlay, lastPlay, PlayerPosition.RIGHT, PlayerPosition.SELF, Rank.TWO))
    }

    @Test
    fun `isValidPlay should reject lower single card`() {
        val lastPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.EIGHT)),
            type = CardType.SINGLE,
            mainValue = 8
        )
        val newPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        assertFalse(GuandanEngine.isValidPlay(newPlay, lastPlay, PlayerPosition.RIGHT, PlayerPosition.SELF, Rank.TWO))
    }

    @Test
    fun `isValidPlay should allow bomb over non-bomb`() {
        val lastPlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.KING)),
            type = CardType.SINGLE,
            mainValue = 13
        )
        val bombPlay = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.FIVE),
                Card(Suit.HEART, Rank.FIVE),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.FIVE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 5
        )
        assertTrue(GuandanEngine.isValidPlay(bombPlay, lastPlay, PlayerPosition.RIGHT, PlayerPosition.SELF, Rank.TWO))
    }

    @Test
    fun `isValidPlay should reject non-bomb over bomb`() {
        val bombPlay = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.FIVE),
                Card(Suit.HEART, Rank.FIVE),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.FIVE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 5
        )
        val singlePlay = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.ACE)),
            type = CardType.SINGLE,
            mainValue = 14
        )
        assertFalse(GuandanEngine.isValidPlay(singlePlay, bombPlay, PlayerPosition.RIGHT, PlayerPosition.SELF, Rank.TWO))
    }

    @Test
    fun `isValidPlay should reject invalid card type`() {
        val invalidPlay = PlayCombination(
            cards = emptyList(),
            type = CardType.INVALID,
            mainValue = 0
        )
        assertFalse(GuandanEngine.isValidPlay(invalidPlay, null, null, PlayerPosition.SELF, Rank.TWO))
    }

    // ==================== 玩家轮换测试 ====================

    @Test
    fun `getNextPlayer should cycle through positions`() {
        assertEquals(PlayerPosition.RIGHT, GuandanEngine.getNextPlayer(PlayerPosition.SELF))
        assertEquals(PlayerPosition.TOP, GuandanEngine.getNextPlayer(PlayerPosition.RIGHT))
        assertEquals(PlayerPosition.LEFT, GuandanEngine.getNextPlayer(PlayerPosition.TOP))
        assertEquals(PlayerPosition.SELF, GuandanEngine.getNextPlayer(PlayerPosition.LEFT))
    }

    // ==================== 队友关系测试 ====================

    @Test
    fun `isTeammate should identify correct teammates`() {
        assertTrue(GuandanEngine.isTeammate(PlayerPosition.SELF, PlayerPosition.TOP))
        assertTrue(GuandanEngine.isTeammate(PlayerPosition.TOP, PlayerPosition.SELF))
        assertTrue(GuandanEngine.isTeammate(PlayerPosition.RIGHT, PlayerPosition.LEFT))
        assertTrue(GuandanEngine.isTeammate(PlayerPosition.LEFT, PlayerPosition.RIGHT))
    }

    @Test
    fun `isTeammate should reject non-teammates`() {
        assertFalse(GuandanEngine.isTeammate(PlayerPosition.SELF, PlayerPosition.RIGHT))
        assertFalse(GuandanEngine.isTeammate(PlayerPosition.SELF, PlayerPosition.LEFT))
        assertFalse(GuandanEngine.isTeammate(PlayerPosition.TOP, PlayerPosition.RIGHT))
        assertFalse(GuandanEngine.isTeammate(PlayerPosition.TOP, PlayerPosition.LEFT))
    }

    // ==================== 胜负判定测试 ====================

    @Test
    fun `isPlayerFinished should return true for empty hand`() {
        assertTrue(GuandanEngine.isPlayerFinished(emptyList()))
    }

    @Test
    fun `isPlayerFinished should return false for non-empty hand`() {
        assertFalse(GuandanEngine.isPlayerFinished(listOf(Card(Suit.SPADE, Rank.FIVE))))
    }

    @Test
    fun `checkGameEnd should detect finished player`() {
        val hands = mapOf(
            PlayerPosition.SELF to listOf(Card(Suit.SPADE, Rank.FIVE)),
            PlayerPosition.RIGHT to emptyList<Card>(),
            PlayerPosition.TOP to listOf(Card(Suit.HEART, Rank.THREE)),
            PlayerPosition.LEFT to listOf(Card(Suit.CLUB, Rank.FOUR))
        )
        val (ended, winner) = GuandanEngine.checkGameEnd(hands)
        assertTrue(ended)
        assertEquals(PlayerPosition.RIGHT, winner)
    }

    @Test
    fun `checkGameEnd should return false when no player finished`() {
        val hands = mapOf(
            PlayerPosition.SELF to listOf(Card(Suit.SPADE, Rank.FIVE)),
            PlayerPosition.RIGHT to listOf(Card(Suit.HEART, Rank.THREE)),
            PlayerPosition.TOP to listOf(Card(Suit.CLUB, Rank.FOUR)),
            PlayerPosition.LEFT to listOf(Card(Suit.DIAMOND, Rank.SIX))
        )
        val (ended, winner) = GuandanEngine.checkGameEnd(hands)
        assertFalse(ended)
        assertNull(winner)
    }

    // ==================== 计分逻辑测试 ====================

    @Test
    fun `calculateRoundScore should award 3 points when first and last are teammates`() {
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
        // SELF and TOP are teammates, they got 1st and 4th
        assertEquals(3, scores[PlayerPosition.SELF])
        assertEquals(3, scores[PlayerPosition.TOP])
        assertEquals(0, scores[PlayerPosition.RIGHT])
        assertEquals(0, scores[PlayerPosition.LEFT])
    }

    @Test
    fun `calculateRoundScore should award 1 point when teams split`() {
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
        // First place is SELF, last is LEFT - not teammates
        assertEquals(1, scores[PlayerPosition.SELF])
        assertEquals(1, scores[PlayerPosition.TOP])
        assertEquals(0, scores[PlayerPosition.RIGHT])
        assertEquals(0, scores[PlayerPosition.LEFT])
    }
}
