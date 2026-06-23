package com.example.healthme.guandan

import org.junit.Assert.*
import org.junit.Test

/**
 * 卡牌模型单元测试
 * 测试卡牌比较、排序、显示等基础逻辑
 */
class CardModelsTest {

    // ==================== 卡牌比较值测试 ====================

    @Test
    fun `compareValue should return 100 for big joker`() {
        val card = Card(Suit.JOKER, Rank.BIG_JOKER, isJoker = true, isBigJoker = true)
        assertEquals(100, card.compareValue(Rank.TWO))
    }

    @Test
    fun `compareValue should return 99 for small joker`() {
        val card = Card(Suit.JOKER, Rank.SMALL_JOKER, isJoker = true)
        assertEquals(99, card.compareValue(Rank.TWO))
    }

    @Test
    fun `compareValue should return 50 for level rank`() {
        val card = Card(Suit.SPADE, Rank.FIVE)
        assertEquals(50, card.compareValue(Rank.FIVE))
    }

    @Test
    fun `compareValue should return normal rank value for non-level cards`() {
        val card = Card(Suit.SPADE, Rank.EIGHT)
        assertEquals(8, card.compareValue(Rank.TWO))
    }

    @Test
    fun `compareValue level rank changes with different level`() {
        val card = Card(Suit.SPADE, Rank.FIVE)
        assertEquals(50, card.compareValue(Rank.FIVE))
        assertEquals(5, card.compareValue(Rank.TWO))
    }

    // ==================== 卡牌排序值测试 ====================

    @Test
    fun `sortValue should place level rank after Ace`() {
        val levelCard = Card(Suit.SPADE, Rank.FIVE)
        val aceCard = Card(Suit.SPADE, Rank.ACE)
        assertTrue(levelCard.sortValue(Rank.FIVE) > aceCard.sortValue(Rank.FIVE))
        assertEquals(15, levelCard.sortValue(Rank.FIVE))
        assertEquals(14, aceCard.sortValue(Rank.FIVE))
    }

    @Test
    fun `sortValue should maintain normal order for non-level cards`() {
        val five = Card(Suit.SPADE, Rank.FIVE)
        val eight = Card(Suit.SPADE, Rank.EIGHT)
        assertTrue(five.sortValue(Rank.TWO) < eight.sortValue(Rank.TWO))
    }

    // ==================== 卡牌显示文本测试 ====================

    @Test
    fun `displayText should show 大王 for big joker`() {
        val card = Card(Suit.JOKER, Rank.BIG_JOKER, isJoker = true, isBigJoker = true)
        assertEquals("大王", card.displayText())
    }

    @Test
    fun `displayText should show 小王 for small joker`() {
        val card = Card(Suit.JOKER, Rank.SMALL_JOKER, isJoker = true)
        assertEquals("小王", card.displayText())
    }

    @Test
    fun `displayText should show suit and rank for normal cards`() {
        val card = Card(Suit.SPADE, Rank.FIVE)
        assertEquals("♠5", card.displayText())
    }

    @Test
    fun `displayText should show 10 for ten`() {
        val card = Card(Suit.HEART, Rank.TEN)
        assertEquals("♥10", card.displayText())
    }

    // ==================== 牌型比较测试 ====================

    @Test
    fun `joker bomb should beat everything`() {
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
    fun `bomb should beat non-bomb`() {
        val bomb = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.FIVE),
                Card(Suit.HEART, Rank.FIVE),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.FIVE)
            ),
            type = CardType.BOMB_FOUR,
            mainValue = 5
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
    fun `same type should compare by main value`() {
        val higher = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.EIGHT)),
            type = CardType.SINGLE,
            mainValue = 8
        )
        val lower = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        assertTrue(higher.canBeat(lower, Rank.TWO))
        assertFalse(lower.canBeat(higher, Rank.TWO))
    }

    @Test
    fun `same type with equal value should not beat`() {
        val same1 = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        val same2 = PlayCombination(
            cards = listOf(Card(Suit.HEART, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        assertFalse(same1.canBeat(same2, Rank.TWO))
        assertFalse(same2.canBeat(same1, Rank.TWO))
    }

    @Test
    fun `straight should require same length to compare`() {
        val straight5 = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.THREE),
                Card(Suit.HEART, Rank.FOUR),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.SIX),
                Card(Suit.SPADE, Rank.SEVEN)
            ),
            type = CardType.STRAIGHT,
            mainValue = 7,
            length = 5
        )
        val straight6 = PlayCombination(
            cards = listOf(
                Card(Suit.SPADE, Rank.THREE),
                Card(Suit.HEART, Rank.FOUR),
                Card(Suit.CLUB, Rank.FIVE),
                Card(Suit.DIAMOND, Rank.SIX),
                Card(Suit.SPADE, Rank.SEVEN),
                Card(Suit.HEART, Rank.EIGHT)
            ),
            type = CardType.STRAIGHT,
            mainValue = 8,
            length = 6
        )
        // Different lengths cannot beat each other
        assertFalse(straight6.canBeat(straight5, Rank.TWO))
        assertFalse(straight5.canBeat(straight6, Rank.TWO))
    }

    @Test
    fun `invalid type should never beat`() {
        val invalid = PlayCombination(
            cards = emptyList(),
            type = CardType.INVALID,
            mainValue = 0
        )
        val single = PlayCombination(
            cards = listOf(Card(Suit.SPADE, Rank.FIVE)),
            type = CardType.SINGLE,
            mainValue = 5
        )
        assertFalse(invalid.canBeat(single, Rank.TWO))
    }

    // ==================== ServerCard 转换测试 ====================

    @Test
    fun `ServerCard toCard should convert correctly`() {
        val serverCard = ServerCard("spade", 5, isJoker = false)
        val card = serverCard.toCard()
        assertEquals(Suit.SPADE, card.suit)
        assertEquals(Rank.FIVE, card.rank)
        assertFalse(card.isJoker)
    }

    @Test
    fun `ServerCard toCard should handle jokers`() {
        val serverCard = ServerCard("joker", 17, isJoker = true)
        val card = serverCard.toCard()
        assertTrue(card.isJoker)
        assertTrue(card.isBigJoker)
        assertEquals(Rank.BIG_JOKER, card.rank)
    }

    @Test
    fun `ServerCard toCard should handle suit case insensitivity`() {
        val serverCard = ServerCard("SPADE", 5, isJoker = false)
        val card = serverCard.toCard()
        assertEquals(Suit.SPADE, card.suit)
    }

    // ==================== Rank 转换测试 ====================

    @Test
    fun `Rank fromValue should convert correctly`() {
        assertEquals(Rank.FIVE, Rank.fromValue(5))
        assertEquals(Rank.ACE, Rank.fromValue(14))
        assertEquals(Rank.SMALL_JOKER, Rank.fromValue(16))
        assertEquals(Rank.BIG_JOKER, Rank.fromValue(17))
    }

    @Test
    fun `Rank fromValue should default to TWO for invalid value`() {
        assertEquals(Rank.TWO, Rank.fromValue(0))
        assertEquals(Rank.TWO, Rank.fromValue(99))
    }
}
