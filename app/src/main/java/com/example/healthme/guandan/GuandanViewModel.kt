package com.example.healthme.guandan

/**
 * 掼蛋游戏 ViewModel
 * 处理游戏状态管理和业务逻辑
 */
object GuandanViewModel {

    /**
     * 创建初始游戏状态
     */
    fun createInitialState(): GameState {
        return GameState(
            phase = GamePhase.NOT_STARTED,
            levelRank = Rank.TWO,
            currentPlayer = PlayerPosition.SELF,
            players = mapOf(
                PlayerPosition.SELF to emptyList(),
                PlayerPosition.RIGHT to emptyList(),
                PlayerPosition.TOP to emptyList(),
                PlayerPosition.LEFT to emptyList()
            ),
            lastPlay = null,
            lastPlayer = null,
            passCount = 0,
            selfSelectedCards = emptyList(),
            message = "",
            roundWinner = null,
            scores = mapOf(
                PlayerPosition.SELF to 0,
                PlayerPosition.RIGHT to 0,
                PlayerPosition.TOP to 0,
                PlayerPosition.LEFT to 0
            )
        )
    }

    /**
     * 开始新游戏
     */
    fun startNewGame(): GameState {
        // 创建并洗牌
        val deck = GuandanEngine.shuffleDeck(GuandanEngine.createDeck())
        // 发牌
        val hands = GuandanEngine.dealCards(deck)

        return GameState(
            phase = GamePhase.PLAYING,
            levelRank = Rank.TWO,
            currentPlayer = PlayerPosition.SELF,
            players = hands,
            lastPlay = null,
            lastPlayer = null,
            passCount = 0,
            selfSelectedCards = emptyList(),
            message = "游戏开始！你是首家，请出牌。",
            roundWinner = null,
            scores = mapOf(
                PlayerPosition.SELF to 0,
                PlayerPosition.RIGHT to 0,
                PlayerPosition.TOP to 0,
                PlayerPosition.LEFT to 0
            ),
            timeRemaining = 30,
            isTimeOut = false
        )
    }

    /**
     * 出牌
     */
    fun playCards(gameState: GameState): Pair<GameState, String> {
        if (gameState.currentPlayer != PlayerPosition.SELF) {
            return gameState to "不是你的回合"
        }

        val selectedCards = gameState.selfSelectedCards
        if (selectedCards.isEmpty()) {
            return gameState to "请先选择要出的牌"
        }

        // 验证手牌中是否有选中的牌
        val hand = gameState.players[PlayerPosition.SELF] ?: emptyList()
        val selectedInHand = selectedCards.filter { card ->
            hand.any { h -> h.suit == card.suit && h.rank == card.rank && h.isJoker == card.isJoker }
        }

        if (selectedInHand.size != selectedCards.size) {
            return gameState to "选中的牌不在手牌中"
        }

        // 识别牌型
        val playCombination = GuandanEngine.identifyCardType(selectedInHand, gameState.levelRank)
        if (playCombination == null || playCombination.type == CardType.INVALID) {
            return gameState to "无效的牌型"
        }

        // 验证出牌是否合法
        if (!GuandanEngine.isValidPlay(
                playCombination,
                gameState.lastPlay,
                gameState.lastPlayer,
                PlayerPosition.SELF,
                gameState.levelRank
            )
        ) {
            return gameState to "无法压过上一手牌"
        }

        // 更新手牌
        val newHand = hand.filterNot { card ->
            selectedInHand.any { s -> s.suit == card.suit && s.rank == card.rank && s.isJoker == card.isJoker }
        }

        val newPlayers = gameState.players.toMutableMap()
        newPlayers[PlayerPosition.SELF] = newHand

        // 检查是否出完
        val (gameEnded, winner) = GuandanEngine.checkGameEnd(newPlayers)

        return if (gameEnded) {
            // 游戏结束
            gameState.copy(
                phase = GamePhase.GAME_END,
                players = newPlayers,
                lastPlay = playCombination,
                lastPlayer = PlayerPosition.SELF,
                selfSelectedCards = emptyList(),
                roundWinner = winner,
                message = "游戏结束！${winner?.displayName} 先出完牌！"
            ) to "游戏结束！${winner?.displayName} 先出完牌！"
        } else {
            // 继续游戏，轮到下一个玩家
            val nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)
            gameState.copy(
                players = newPlayers,
                lastPlay = playCombination,
                lastPlayer = PlayerPosition.SELF,
                currentPlayer = nextPlayer,
                passCount = 0,
                selfSelectedCards = emptyList(),
                message = "你出了 ${playCombination.type.displayName}，轮到 ${nextPlayer.displayName}"
            ) to "你出了 ${playCombination.type.displayName}，轮到 ${nextPlayer.displayName}"
        }
    }

    /**
     * 不出（过牌）
     */
    fun passTurn(gameState: GameState): Pair<GameState, String> {
        if (gameState.currentPlayer != PlayerPosition.SELF) {
            return gameState to "不是你的回合"
        }

        if (gameState.lastPlay == null || gameState.lastPlayer == PlayerPosition.SELF) {
            return gameState to "首家不能不出"
        }

        val newPassCount = gameState.passCount + 1

        // 如果其他三家都过了，重新由最后出牌的人出牌
        if (newPassCount >= 3) {
            val nextPlayer = gameState.lastPlayer!!
            return gameState.copy(
                lastPlay = null,
                lastPlayer = null,
                currentPlayer = nextPlayer,
                passCount = 0,
                selfSelectedCards = emptyList(),
                message = "三家都过了，由 ${nextPlayer.displayName} 重新出牌"
            ) to "三家都过了，由 ${nextPlayer.displayName} 重新出牌"
        }

        val nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)
        return gameState.copy(
            currentPlayer = nextPlayer,
            passCount = newPassCount,
            selfSelectedCards = emptyList(),
            message = "你选择了不出，轮到 ${nextPlayer.displayName}"
        ) to "你选择了不出，轮到 ${nextPlayer.displayName}"
    }

    /**
     * 倒计时更新
     */
    fun tickTimer(gameState: GameState): GameState {
        if (gameState.phase != GamePhase.PLAYING) return gameState
        if (gameState.currentPlayer != PlayerPosition.SELF) return gameState

        val newTime = gameState.timeRemaining - 1
        if (newTime <= 0) {
            // 超时，自动不出
            return gameState.copy(
                timeRemaining = 0,
                isTimeOut = true
            )
        }
        return gameState.copy(timeRemaining = newTime)
    }

    /**
     * 处理超时 - 自动不出
     */
    fun handleTimeout(gameState: GameState): Pair<GameState, String> {
        if (gameState.lastPlay == null || gameState.lastPlayer == PlayerPosition.SELF) {
            // 首家超时，自动出最小牌
            val hand = gameState.players[PlayerPosition.SELF] ?: emptyList()
            if (hand.isEmpty()) return gameState to "手牌为空"
            val sortedHand = hand.sortedBy { it.sortValue(gameState.levelRank) }
            val cardToPlay = listOf(sortedHand.first())
            val playCombination = GuandanEngine.identifyCardType(cardToPlay, gameState.levelRank)
                ?: return gameState to "出牌失败"

            val newHand = hand.filterNot { card ->
                cardToPlay.any { c -> c.suit == card.suit && c.rank == card.rank && c.isJoker == card.isJoker }
            }
            val newPlayers = gameState.players.toMutableMap()
            newPlayers[PlayerPosition.SELF] = newHand

            val (gameEnded, winner) = GuandanEngine.checkGameEnd(newPlayers)
            val nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)

            return if (gameEnded) {
                gameState.copy(
                    phase = GamePhase.GAME_END,
                    players = newPlayers,
                    lastPlay = playCombination,
                    lastPlayer = PlayerPosition.SELF,
                    selfSelectedCards = emptyList(),
                    roundWinner = winner,
                    timeRemaining = 30,
                    isTimeOut = false,
                    message = "游戏结束！${winner?.displayName} 先出完牌！"
                ) to "超时自动出牌：${playCombination.type.displayName}"
            } else {
                gameState.copy(
                    players = newPlayers,
                    lastPlay = playCombination,
                    lastPlayer = PlayerPosition.SELF,
                    currentPlayer = nextPlayer,
                    passCount = 0,
                    selfSelectedCards = emptyList(),
                    timeRemaining = 30,
                    isTimeOut = false,
                    message = "超时自动出牌：${playCombination.type.displayName}，轮到 ${nextPlayer.displayName}"
                ) to "超时自动出牌：${playCombination.type.displayName}，轮到 ${nextPlayer.displayName}"
            }
        } else {
            // 非首家超时，自动不出
            val newPassCount = gameState.passCount + 1
            if (newPassCount >= 3) {
                val nextPlayer = gameState.lastPlayer!!
                return gameState.copy(
                    lastPlay = null,
                    lastPlayer = null,
                    currentPlayer = nextPlayer,
                    passCount = 0,
                    selfSelectedCards = emptyList(),
                    timeRemaining = 30,
                    isTimeOut = false,
                    message = "超时自动不出，三家都过了，由 ${nextPlayer.displayName} 重新出牌"
                ) to "超时自动不出，三家都过了，由 ${nextPlayer.displayName} 重新出牌"
            }
            val nextPlayer = GuandanEngine.getNextPlayer(PlayerPosition.SELF)
            return gameState.copy(
                currentPlayer = nextPlayer,
                passCount = newPassCount,
                selfSelectedCards = emptyList(),
                timeRemaining = 30,
                isTimeOut = false,
                message = "超时自动不出，轮到 ${nextPlayer.displayName}"
            ) to "超时自动不出，轮到 ${nextPlayer.displayName}"
        }
    }

    /**
     * 获取出牌提示
     */
    fun getHint(gameState: GameState): String {
        if (gameState.currentPlayer != PlayerPosition.SELF) {
            return "不是你的回合"
        }

        val hand = gameState.players[PlayerPosition.SELF] ?: emptyList()
        if (hand.isEmpty()) return "手牌为空"

        // 如果是首家，建议出最小的单张
        if (gameState.lastPlay == null || gameState.lastPlayer == PlayerPosition.SELF) {
            val sortedHand = hand.sortedBy { it.sortValue(gameState.levelRank) }
            val smallestCard = sortedHand.first()
            return "建议出: ${smallestCard.displayText()}"
        }

        // 尝试找到能压过上一手牌的组合
        val lastPlay = gameState.lastPlay ?: return "没有上一手牌"

        // 简单提示：尝试找更大的单张或对子
        for (card in hand.sortedBy { it.sortValue(gameState.levelRank) }) {
            val singlePlay = GuandanEngine.identifyCardType(listOf(card), gameState.levelRank)
            if (singlePlay != null && singlePlay.canBeat(lastPlay, gameState.levelRank)) {
                return "建议出: ${card.displayText()}"
            }
        }

        // 尝试找对子
        val rankGroups = hand.groupBy { it.rank }
        for ((_, cards) in rankGroups) {
            if (cards.size >= 2 && !cards[0].isJoker) {
                val pairPlay = GuandanEngine.identifyCardType(cards.take(2), gameState.levelRank)
                if (pairPlay != null && pairPlay.canBeat(lastPlay, gameState.levelRank)) {
                    return "建议出对子: ${cards[0].displayText()} ${cards[1].displayText()}"
                }
            }
        }

        return "没有找到合适的牌，建议不出"
    }

    /**
     * 模拟AI出牌（用于测试）
     */
    fun aiPlay(gameState: GameState, position: PlayerPosition): Pair<GameState, String> {
        val hand = gameState.players[position] ?: emptyList()
        if (hand.isEmpty()) return gameState to "${position.displayName} 已出完牌"

        // 简单AI策略
        val playCombination: PlayCombination?

        if (gameState.lastPlay == null || gameState.lastPlayer == position) {
            // 首家出牌：出最小的单张
            val sortedHand = hand.sortedBy { it.sortValue(gameState.levelRank) }
            playCombination = GuandanEngine.identifyCardType(listOf(sortedHand.first()), gameState.levelRank)
        } else {
            // 尝试压过上一手牌
            playCombination = findBeatingPlay(hand, gameState.lastPlay, gameState.levelRank)
        }

        if (playCombination == null) {
            // 不出
            val newPassCount = gameState.passCount + 1
            if (newPassCount >= 3) {
                val nextPlayer = gameState.lastPlayer!!
                return gameState.copy(
                    lastPlay = null,
                    lastPlayer = null,
                    currentPlayer = nextPlayer,
                    passCount = 0,
                    message = "三家都过了，由 ${nextPlayer.displayName} 重新出牌"
                ) to "${position.displayName} 不出，三家都过了"
            }
            val nextPlayer = GuandanEngine.getNextPlayer(position)
            return gameState.copy(
                currentPlayer = nextPlayer,
                passCount = newPassCount,
                message = "${position.displayName} 不出"
            ) to "${position.displayName} 不出"
        }

        // 出牌
        val cardsToPlay = playCombination.cards
        val newHand = hand.filterNot { card ->
            cardsToPlay.any { c -> c.suit == card.suit && c.rank == card.rank && c.isJoker == card.isJoker }
        }

        val newPlayers = gameState.players.toMutableMap()
        newPlayers[position] = newHand

        val (gameEnded, winner) = GuandanEngine.checkGameEnd(newPlayers)

        return if (gameEnded) {
            gameState.copy(
                phase = GamePhase.GAME_END,
                players = newPlayers,
                lastPlay = playCombination,
                lastPlayer = position,
                roundWinner = winner,
                message = "游戏结束！${winner?.displayName} 先出完牌！"
            ) to "游戏结束！${winner?.displayName} 先出完牌！"
        } else {
            val nextPlayer = GuandanEngine.getNextPlayer(position)
            gameState.copy(
                players = newPlayers,
                lastPlay = playCombination,
                lastPlayer = position,
                currentPlayer = nextPlayer,
                passCount = 0,
                message = "${position.displayName} 出了 ${playCombination.type.displayName}"
            ) to "${position.displayName} 出了 ${playCombination.type.displayName}"
        }
    }

    /**
     * 查找能压过上一手牌的组合
     */
    private fun findBeatingPlay(hand: List<Card>, lastPlay: PlayCombination, levelRank: Rank): PlayCombination? {
        // 尝试单张
        if (lastPlay.type == CardType.SINGLE) {
            for (card in hand.sortedBy { it.sortValue(levelRank) }) {
                val play = GuandanEngine.identifyCardType(listOf(card), levelRank)
                if (play != null && play.canBeat(lastPlay, levelRank)) return play
            }
        }

        // 尝试对子
        if (lastPlay.type == CardType.PAIR) {
            val rankGroups = hand.groupBy { it.rank }.filter { it.value.size >= 2 && !it.value[0].isJoker }
            for ((_, cards) in rankGroups) {
                val play = GuandanEngine.identifyCardType(cards.take(2), levelRank)
                if (play != null && play.canBeat(lastPlay, levelRank)) return play
            }
        }

        // 尝试炸弹
        val rankGroups = hand.groupBy { it.rank }
        for ((_, cards) in rankGroups) {
            if (cards.size >= 4) {
                val play = GuandanEngine.identifyCardType(cards.take(4), levelRank)
                if (play != null && play.canBeat(lastPlay, levelRank)) return play
            }
        }

        return null
    }
}

/**
 * PlayerPosition 显示名称
 */
val PlayerPosition.displayName: String
    get() = when (this) {
        PlayerPosition.SELF -> "我"
        PlayerPosition.RIGHT -> "右家"
        PlayerPosition.TOP -> "上家"
        PlayerPosition.LEFT -> "左家"
    }

/**
 * CardType 显示名称
 */
val CardType.displayName: String
    get() = when (this) {
        CardType.SINGLE -> "单张"
        CardType.PAIR -> "对子"
        CardType.TRIPLE -> "三张"
        CardType.TRIPLE_WITH_SINGLE -> "三带一"
        CardType.TRIPLE_WITH_PAIR -> "三带二"
        CardType.STRAIGHT -> "顺子"
        CardType.STRAIGHT_PAIR -> "连对"
        CardType.FULL_HOUSE -> "钢板"
        CardType.BOMB_FOUR -> "四张炸弹"
        CardType.BOMB_FIVE -> "五张炸弹"
        CardType.BOMB_SIX -> "六张炸弹"
        CardType.BOMB_SEVEN -> "七张炸弹"
        CardType.BOMB_EIGHT -> "八张炸弹"
        CardType.STRAIGHT_FLUSH -> "同花顺"
        CardType.JOKER_BOMB -> "王炸"
        CardType.INVALID -> "无效"
    }
