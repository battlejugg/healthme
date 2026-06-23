package com.example.healthme.guandan

import kotlin.random.Random

/**
 * 掼蛋游戏引擎
 * 实现发牌、牌型判断、出牌验证、胜负判定等核心逻辑
 */
object GuandanEngine {

    /**
     * 创建一副完整的扑克牌（两副牌，共108张）
     * 掼蛋使用两副牌，包含大小王
     */
    fun createDeck(): List<Card> {
        val deck = mutableListOf<Card>()
        // 两副牌
        repeat(2) {
            for (suit in listOf(Suit.SPADE, Suit.HEART, Suit.CLUB, Suit.DIAMOND)) {
                for (rank in listOf(
                    Rank.TWO, Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX,
                    Rank.SEVEN, Rank.EIGHT, Rank.NINE, Rank.TEN,
                    Rank.JACK, Rank.QUEEN, Rank.KING, Rank.ACE
                )) {
                    deck.add(Card(suit, rank))
                }
            }
            // 大小王
            deck.add(Card(Suit.JOKER, Rank.SMALL_JOKER, isJoker = true))
            deck.add(Card(Suit.JOKER, Rank.BIG_JOKER, isJoker = true, isBigJoker = true))
        }
        return deck
    }

    /**
     * 洗牌
     */
    fun shuffleDeck(deck: List<Card>): List<Card> {
        return deck.shuffled(Random.Default)
    }

    /**
     * 发牌：4个玩家，每人27张
     */
    fun dealCards(deck: List<Card>): Map<PlayerPosition, List<Card>> {
        require(deck.size == 108) { "牌数必须为108张" }
        val positions = listOf(
            PlayerPosition.SELF,
            PlayerPosition.RIGHT,
            PlayerPosition.TOP,
            PlayerPosition.LEFT
        )
        val hands = mutableMapOf<PlayerPosition, MutableList<Card>>()
        positions.forEach { hands[it] = mutableListOf() }

        deck.forEachIndexed { index, card ->
            hands[positions[index % 4]]!!.add(card)
        }

        // 按牌值排序每个玩家的手牌
        positions.forEach { pos ->
            hands[pos] = hands[pos]!!.sortedBy { it.sortValue(Rank.TWO) }.toMutableList()
        }

        return hands
    }

    /**
     * 识别牌型
     */
    fun identifyCardType(cards: List<Card>, levelRank: Rank): PlayCombination? {
        if (cards.isEmpty()) return null

        val sortedCards = cards.sortedBy { it.sortValue(levelRank) }

        return when (cards.size) {
            1 -> identifySingle(sortedCards, levelRank)
            2 -> identifyPairOrJokerBomb(sortedCards, levelRank)
            3 -> identifyTriple(sortedCards, levelRank)
            4 -> identifyFourCards(sortedCards, levelRank)
            5 -> identifyFiveCards(sortedCards, levelRank)
            6 -> identifySixCards(sortedCards, levelRank)
            7 -> identifySevenCards(sortedCards, levelRank)
            8 -> identifyEightCards(sortedCards, levelRank)
            else -> identifyLargerCombination(sortedCards, levelRank)
        }
    }

    /**
     * 单张
     */
    private fun identifySingle(cards: List<Card>, levelRank: Rank): PlayCombination? {
        return PlayCombination(
            cards = cards,
            type = CardType.SINGLE,
            mainValue = cards[0].compareValue(levelRank)
        )
    }

    /**
     * 对子 或 王炸
     */
    private fun identifyPairOrJokerBomb(cards: List<Card>, levelRank: Rank): PlayCombination? {
        // 王炸：两张都是王
        if (cards.all { it.isJoker }) {
            return PlayCombination(cards = cards, type = CardType.JOKER_BOMB, mainValue = 200)
        }
        // 对子：两张牌值相同
        if (cards[0].rank == cards[1].rank && !cards[0].isJoker && !cards[1].isJoker) {
            return PlayCombination(
                cards = cards,
                type = CardType.PAIR,
                mainValue = cards[0].compareValue(levelRank)
            )
        }
        return null
    }

    /**
     * 三张
     */
    private fun identifyTriple(cards: List<Card>, levelRank: Rank): PlayCombination? {
        if (cards.all { it.rank == cards[0].rank && !it.isJoker }) {
            return PlayCombination(
                cards = cards,
                type = CardType.TRIPLE,
                mainValue = cards[0].compareValue(levelRank)
            )
        }
        return null
    }

    /**
     * 四张牌：四张炸弹 或 三带一
     */
    private fun identifyFourCards(cards: List<Card>, levelRank: Rank): PlayCombination? {
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }

        // 四张炸弹
        if (rankCounts.size == 1 && rankCounts.values.first() == 4) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_FOUR,
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 三带一
        if (rankCounts.size == 2) {
            val tripleRank = rankCounts.entries.find { it.value == 3 }?.key
            if (tripleRank != null) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.TRIPLE_WITH_SINGLE,
                    mainValue = Card(Suit.SPADE, tripleRank).compareValue(levelRank)
                )
            }
        }

        return null
    }

    /**
     * 五张牌：顺子 或 五张炸弹
     */
    private fun identifyFiveCards(cards: List<Card>, levelRank: Rank): PlayCombination? {
        // 五张炸弹
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }
        if (rankCounts.size == 1 && rankCounts.values.first() == 5) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_FIVE,
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 顺子：5张连续的单牌（不能有级牌和王）
        if (isStraight(cards, levelRank)) {
            return PlayCombination(
                cards = cards,
                type = CardType.STRAIGHT,
                mainValue = cards.last().compareValue(levelRank),
                length = 5
            )
        }

        return null
    }

    /**
     * 六张牌：连对 或 六张炸弹 或 钢板
     */
    private fun identifySixCards(cards: List<Card>, levelRank: Rank): PlayCombination? {
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }

        // 六张炸弹
        if (rankCounts.size == 1 && rankCounts.values.first() == 6) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_SIX,
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 连对：3对连续的对子
        if (rankCounts.size == 3 && rankCounts.values.all { it == 2 }) {
            val ranks = rankCounts.keys.sortedBy { it.sortOrder }
            if (isConsecutiveRanks(ranks, levelRank)) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.STRAIGHT_PAIR,
                    mainValue = Card(Suit.SPADE, ranks.last()).compareValue(levelRank),
                    length = 3
                )
            }
        }

        // 钢板：2个连续的三张
        if (rankCounts.size == 2 && rankCounts.values.all { it == 3 }) {
            val ranks = rankCounts.keys.sortedBy { it.sortOrder }
            if (isConsecutiveRanks(ranks, levelRank)) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.FULL_HOUSE,
                    mainValue = Card(Suit.SPADE, ranks.last()).compareValue(levelRank),
                    length = 2
                )
            }
        }

        return null
    }

    /**
     * 七张牌：七张炸弹 或 三带二（满）
     */
    private fun identifySevenCards(cards: List<Card>, levelRank: Rank): PlayCombination? {
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }

        // 七张炸弹
        if (rankCounts.size == 1 && rankCounts.values.first() == 7) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_SEVEN,
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 三带二（三张+对子）
        if (rankCounts.size == 2) {
            val tripleRank = rankCounts.entries.find { it.value == 3 }?.key
            val pairRank = rankCounts.entries.find { it.value == 2 }?.key
            if (tripleRank != null && pairRank != null) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.TRIPLE_WITH_PAIR,
                    mainValue = Card(Suit.SPADE, tripleRank).compareValue(levelRank)
                )
            }
        }

        return null
    }

    /**
     * 八张牌：八张炸弹 或 连对（4对）
     */
    private fun identifyEightCards(cards: List<Card>, levelRank: Rank): PlayCombination? {
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }

        // 八张炸弹
        if (rankCounts.size == 1 && rankCounts.values.first() == 8) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_EIGHT,
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 连对：4对连续的对子
        if (rankCounts.size == 4 && rankCounts.values.all { it == 2 }) {
            val ranks = rankCounts.keys.sortedBy { it.sortOrder }
            if (isConsecutiveRanks(ranks, levelRank)) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.STRAIGHT_PAIR,
                    mainValue = Card(Suit.SPADE, ranks.last()).compareValue(levelRank),
                    length = 4
                )
            }
        }

        return null
    }

    /**
     * 识别更大的组合（9张及以上）
     */
    private fun identifyLargerCombination(cards: List<Card>, levelRank: Rank): PlayCombination? {
        val rankCounts = cards.groupBy { it.rank }.mapValues { it.value.size }

        // 炸弹（9张及以上同点数）
        if (rankCounts.size == 1 && rankCounts.values.first() >= 9) {
            return PlayCombination(
                cards = cards,
                type = CardType.BOMB_EIGHT, // 统称为大炸弹
                mainValue = cards[0].compareValue(levelRank)
            )
        }

        // 顺子（5张及以上连续单牌）
        if (cards.size >= 5 && isStraight(cards, levelRank)) {
            return PlayCombination(
                cards = cards,
                type = CardType.STRAIGHT,
                mainValue = cards.last().compareValue(levelRank),
                length = cards.size
            )
        }

        // 连对（3对及以上连续对子）
        if (cards.size >= 6 && rankCounts.values.all { it == 2 }) {
            val ranks = rankCounts.keys.sortedBy { it.sortOrder }
            if (ranks.size >= 3 && isConsecutiveRanks(ranks, levelRank)) {
                return PlayCombination(
                    cards = cards,
                    type = CardType.STRAIGHT_PAIR,
                    mainValue = Card(Suit.SPADE, ranks.last()).compareValue(levelRank),
                    length = ranks.size
                )
            }
        }

        return null
    }

    /**
     * 判断是否为顺子（连续单牌）
     */
    private fun isStraight(cards: List<Card>, levelRank: Rank): Boolean {
        // 不能有王和重复的牌
        if (cards.any { it.isJoker }) return false
        if (cards.groupBy { it.rank }.any { it.value.size > 1 }) return false

        val ranks = cards.map { it.rank }.sortedBy { it.sortOrder }

        // 检查是否连续（排除级牌）
        val validRanks = ranks.filter { it != levelRank }
        if (validRanks.size != ranks.size) return false // 顺子不能包含级牌

        for (i in 1 until validRanks.size) {
            if (validRanks[i].sortOrder != validRanks[i - 1].sortOrder + 1) {
                return false
            }
        }

        // 顺子最大到A，不能包含2
        if (ranks.any { it == Rank.TWO }) return false

        return true
    }

    /**
     * 判断牌值是否连续
     */
    private fun isConsecutiveRanks(ranks: List<Rank>, levelRank: Rank): Boolean {
        // 排除级牌
        if (ranks.contains(levelRank)) return false

        for (i in 1 until ranks.size) {
            if (ranks[i].sortOrder != ranks[i - 1].sortOrder + 1) {
                return false
            }
        }

        // 不能包含2
        if (ranks.contains(Rank.TWO)) return false

        return true
    }

    /**
     * 验证出牌是否合法（能否压过上一手牌）
     */
    fun isValidPlay(
        play: PlayCombination,
        lastPlay: PlayCombination?,
        lastPlayer: PlayerPosition?,
        currentPlayer: PlayerPosition,
        levelRank: Rank
    ): Boolean {
        if (play.type == CardType.INVALID) return false

        // 如果是首家出牌（上一手是自己出的，或者没有人出过牌）
        if (lastPlay == null || lastPlayer == currentPlayer) {
            return true
        }

        // 判断是否能压过上一手牌
        return play.canBeat(lastPlay, levelRank)
    }

    /**
     * 判断玩家是否出完牌
     */
    fun isPlayerFinished(hand: List<Card>): Boolean {
        return hand.isEmpty()
    }

    /**
     * 判断游戏是否结束（有玩家出完牌）
     */
    fun checkGameEnd(hands: Map<PlayerPosition, List<Card>>): Pair<Boolean, PlayerPosition?> {
        for ((position, hand) in hands) {
            if (hand.isEmpty()) {
                return true to position
            }
        }
        return false to null
    }

    /**
     * 获取下一个玩家
     */
    fun getNextPlayer(current: PlayerPosition): PlayerPosition {
        return when (current) {
            PlayerPosition.SELF -> PlayerPosition.RIGHT
            PlayerPosition.RIGHT -> PlayerPosition.TOP
            PlayerPosition.TOP -> PlayerPosition.LEFT
            PlayerPosition.LEFT -> PlayerPosition.SELF
        }
    }

    /**
     * 判断两个玩家是否为队友
     * 掼蛋规则：对家为队友（SELF和TOP，RIGHT和LEFT）
     */
    fun isTeammate(pos1: PlayerPosition, pos2: PlayerPosition): Boolean {
        return (pos1 == PlayerPosition.SELF && pos2 == PlayerPosition.TOP) ||
                (pos1 == PlayerPosition.TOP && pos2 == PlayerPosition.SELF) ||
                (pos1 == PlayerPosition.RIGHT && pos2 == PlayerPosition.LEFT) ||
                (pos1 == PlayerPosition.LEFT && pos2 == PlayerPosition.RIGHT)
    }

    /**
     * 计算回合得分
     * 掼蛋计分规则：
     * - 头游+末游：3分
     * - 头游+三游：2分
     * - 头游+二游：1分
     * - 双下（对手包揽一二游）：对手得3分
     */
    fun calculateRoundScore(
        finishOrder: List<PlayerPosition>,
        selfTeam: Pair<PlayerPosition, PlayerPosition>
    ): Map<PlayerPosition, Int> {
        val scores = mutableMapOf(
            PlayerPosition.SELF to 0,
            PlayerPosition.RIGHT to 0,
            PlayerPosition.TOP to 0,
            PlayerPosition.LEFT to 0
        )

        if (finishOrder.size < 4) return scores

        val firstPlace = finishOrder[0]
        val lastPlace = finishOrder[3]

        // 判断哪队获胜
        val selfTeamPositions = listOf(selfTeam.first, selfTeam.second)

        // 如果头游和末游是同一队，则该队得3分
        if (isTeammate(firstPlace, lastPlace)) {
            if (selfTeamPositions.contains(firstPlace)) {
                scores[PlayerPosition.SELF] = 3
                scores[PlayerPosition.TOP] = 3
            } else {
                scores[PlayerPosition.RIGHT] = 3
                scores[PlayerPosition.LEFT] = 3
            }
        } else {
            // 头游所在队得分
            val firstPlaceTeam = if (selfTeamPositions.contains(firstPlace)) selfTeamPositions else listOf(PlayerPosition.RIGHT, PlayerPosition.LEFT)
            firstPlaceTeam.forEach { scores[it] = 1 }
        }

        return scores
    }
}
