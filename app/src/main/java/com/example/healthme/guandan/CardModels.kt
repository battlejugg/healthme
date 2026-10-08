package com.example.healthme.guandan

// 花色
enum class Suit(val symbol: String) {
    SPADE("♠"),
    HEART("♥"),
    CLUB("♣"),
    DIAMOND("♦"),
    JOKER("🃏");

    val isRed: Boolean
        get() = this == HEART || this == DIAMOND || this == JOKER
}

// 牌面值
enum class Rank(val displayName: String, val sortOrder: Int) {
    TWO("2", 2),
    THREE("3", 3),
    FOUR("4", 4),
    FIVE("5", 5),
    SIX("6", 6),
    SEVEN("7", 7),
    EIGHT("8", 8),
    NINE("9", 9),
    TEN("10", 10),
    JACK("J", 11),
    QUEEN("Q", 12),
    KING("K", 13),
    ACE("A", 14),
    SMALL_JOKER("小王", 16),
    BIG_JOKER("大王", 17);

    companion object {
        fun fromValue(value: Int): Rank {
            return entries.find { it.sortOrder == value } ?: TWO
        }
    }
}

// 单张牌
data class Card(
    val suit: Suit,
    val rank: Rank,
    val isJoker: Boolean = false,
    val isBigJoker: Boolean = false
) {
    // 实际比较值（级牌作为百搭时特殊处理）
    fun compareValue(levelRank: Rank): Int {
        return when {
            isBigJoker -> 100
            isJoker -> 99
            rank == levelRank -> 50 // 级牌作为百搭，比较值特殊
            else -> rank.sortOrder
        }
    }

    fun displayText(): String {
        return when {
            isBigJoker -> "大王"
            isJoker -> "小王"
            else -> "${suit.symbol}${rank.displayName}"
        }
    }

    // 用于排序的实际值
    fun sortValue(levelRank: Rank): Int {
        return when {
            isBigJoker -> 100
            isJoker -> 99
            rank == levelRank -> 15 // 级牌排在A之后
            else -> rank.sortOrder
        }
    }
}

// 牌型
enum class CardType {
    SINGLE,       // 单张
    PAIR,         // 对子
    TRIPLE,       // 三张
    TRIPLE_WITH_SINGLE,  // 三带一
    TRIPLE_WITH_PAIR,    // 三带二
    STRAIGHT,     // 顺子（5张及以上连续单牌）
    STRAIGHT_PAIR, // 连对（3对及以上连续对子）
    FULL_HOUSE,   // 钢板（2个及以上连续三张）
    BOMB_FOUR,    // 四张炸弹
    BOMB_FIVE,    // 五张炸弹
    BOMB_SIX,     // 六张炸弹
    BOMB_SEVEN,   // 七张炸弹
    BOMB_EIGHT,   // 八张炸弹
    STRAIGHT_FLUSH, // 同花顺
    JOKER_BOMB,   // 王炸（四王）
    INVALID       // 无效牌型
}

// 出牌组合
data class PlayCombination(
    val cards: List<Card>,
    val type: CardType,
    val mainValue: Int,    // 主牌值（用于比较大小）
    val length: Int = 0    // 牌型长度（顺子、连对等）
) {
    // 判断是否能压过另一个组合
    fun canBeat(other: PlayCombination, @Suppress("UNUSED_PARAMETER") levelRank: Rank): Boolean {
        if (type == CardType.INVALID) return false

        // 王炸最大
        if (type == CardType.JOKER_BOMB) return true
        if (other.type == CardType.JOKER_BOMB) return false

        // 炸弹可以压非炸弹
        val isBomb = isBombType(type)
        val otherIsBomb = isBombType(other.type)

        if (isBomb && !otherIsBomb) return true
        if (!isBomb && otherIsBomb) return false

        // 同类型比较
        if (type == other.type) {
            if (type == CardType.SINGLE || type == CardType.PAIR || type == CardType.TRIPLE) {
                return mainValue > other.mainValue
            }
            if (type == CardType.STRAIGHT || type == CardType.STRAIGHT_PAIR || type == CardType.FULL_HOUSE) {
                return length == other.length && mainValue > other.mainValue
            }
            if (isBomb) {
                // 炸弹张数多的更大，张数相同比较牌值
                if (cards.size != other.cards.size) return cards.size > other.cards.size
                return mainValue > other.mainValue
            }
        }

        // 炸弹压非炸弹（已处理）
        return false
    }

    private fun isBombType(type: CardType): Boolean {
        return type in listOf(
            CardType.BOMB_FOUR, CardType.BOMB_FIVE, CardType.BOMB_SIX,
            CardType.BOMB_SEVEN, CardType.BOMB_EIGHT, CardType.STRAIGHT_FLUSH, CardType.JOKER_BOMB
        )
    }
}

// 玩家位置
enum class PlayerPosition {
    SELF,       // 自己（下方）
    RIGHT,      // 右侧队友
    TOP,        // 上方对手
    LEFT        // 左侧对手
}

// 玩家
data class Player(
    val position: PlayerPosition,
    val name: String,
    val isTeammate: Boolean = false
)

// 服务端卡牌（用于网络传输）
data class ServerCard(
    val suit: String,
    val rank: Int,
    val isJoker: Boolean = false
) {
    fun toCard(): Card {
        val cardSuit = when (suit.lowercase()) {
            "spade" -> Suit.SPADE
            "heart" -> Suit.HEART
            "club" -> Suit.CLUB
            "diamond" -> Suit.DIAMOND
            "joker" -> Suit.JOKER
            else -> Suit.SPADE
        }
        val cardRank = Rank.fromValue(rank)
        return Card(cardSuit, cardRank, isJoker = isJoker, isBigJoker = isJoker && rank == 17)
    }
}

// 多人游戏状态
data class MultiplayerGameState(
    val roomId: String = "",
    val levelRank: Int = 2,
    val currentPlayer: String = "",
    val lastPlayer: String = "",
    val lastPlay: List<ServerCard> = emptyList(),
    val hands: Map<String, List<ServerCard>> = emptyMap(),
    val round: Int = 1,
    val status: String = "waiting"
)

// 游戏阶段
enum class GamePhase {
    NOT_STARTED,
    PLAYING,
    ROUND_END,
    GAME_END
}

// 游戏状态
data class GameState(
    val phase: GamePhase = GamePhase.NOT_STARTED,
    val levelRank: Rank = Rank.TWO,  // 当前级牌
    val currentPlayer: PlayerPosition = PlayerPosition.SELF,
    val players: Map<PlayerPosition, List<Card>> = emptyMap(),
    val lastPlay: PlayCombination? = null,  // 上一手牌
    val lastPlayer: PlayerPosition? = null,  // 上一手牌的玩家
    val passCount: Int = 0,  // 连续不出牌次数
    val selfSelectedCards: List<Card> = emptyList(),  // 自己选中的牌
    val message: String = "",
    val roundWinner: PlayerPosition? = null,
    val scores: Map<PlayerPosition, Int> = mapOf(
        PlayerPosition.SELF to 0,
        PlayerPosition.RIGHT to 0,
        PlayerPosition.TOP to 0,
        PlayerPosition.LEFT to 0
    ),
    val timeRemaining: Int = 30,  // 出牌倒计时（秒）
    val isTimeOut: Boolean = false  // 是否超时
)
