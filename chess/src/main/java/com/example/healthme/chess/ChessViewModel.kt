package com.example.healthme.chess

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 象棋单人模式 ViewModel
 */
class ChessViewModel : ViewModel() {
    val engine = ChessEngine()
    var selectedPosition by mutableStateOf<ChessPosition?>(null)
        private set
    var validMoves by mutableStateOf<List<ChessPosition>>(emptyList())
        private set
    var isGameOver by mutableStateOf(false)
        private set
    var winner by mutableStateOf<ChessPieceColor?>(null)
        private set
    var isInCheck by mutableStateOf(false)
        private set
    var moveHistory by mutableStateOf<List<ChessMove>>(emptyList())
        private set
    var showGameOverDialog by mutableStateOf(false)
        private set
    var gameResultMessage by mutableStateOf("")
        private set

    // 游戏模式
    var isSinglePlayer by mutableStateOf(true)
        private set
    var playerColor by mutableStateOf(ChessPieceColor.RED)
        private set

    // AI 难度 (0: 简单, 1: 中等, 2: 困难, 3: 大师)
    var aiDifficulty by mutableStateOf(0)
        private set

    // 游戏统计
    var gamesPlayed by mutableStateOf(0)
        private set
    var gamesWon by mutableStateOf(0)
        private set
    var gamesLost by mutableStateOf(0)
        private set

    // 棋谱记录
    private var gameStartTime: Long = 0
    private var currentRecordId: String? = null
    val recordManager = ChessRecordManager()

    init {
        startNewGame()
    }

    /**
     * 开始新游戏
     */
    fun startNewGame(singlePlayer: Boolean = true, color: ChessPieceColor = ChessPieceColor.RED, difficulty: Int = 0) {
        engine.setupBoard()
        selectedPosition = null
        validMoves = emptyList()
        isGameOver = false
        winner = null
        isInCheck = false
        moveHistory = emptyList()
        showGameOverDialog = false
        gameResultMessage = ""

        isSinglePlayer = singlePlayer
        playerColor = color
        aiDifficulty = difficulty

        gamesPlayed++

        // 初始化棋谱记录
        gameStartTime = System.currentTimeMillis()
        currentRecordId = java.util.UUID.randomUUID().toString()

        // 如果玩家选择黑方，AI 先走
        if (singlePlayer && color == ChessPieceColor.BLACK) {
            viewModelScope.launch {
                delay(500)
                makeAIMove()
            }
        }
    }

    /**
     * 选择位置
     */
    fun selectPosition(position: ChessPosition) {
        if (isGameOver) return

        // 单人模式下，只能移动自己的棋子
        if (isSinglePlayer) {
            val piece = engine.pieceAt(position)
            if (piece != null && piece.color != playerColor) {
                // 点击对方棋子，尝试吃子
                if (selectedPosition != null) {
                    attemptMove(position)
                }
                return
            }
        }

        val piece = engine.pieceAt(position)
        if (piece != null) {
            // 点击有棋子的位置
            if (selectedPosition == null) {
                // 第一次选择棋子
                if (canSelectPiece(position)) {
                    selectedPosition = position
                    validMoves = calculateValidMoves(position)
                }
            } else if (selectedPosition == position) {
                // 取消选择
                selectedPosition = null
                validMoves = emptyList()
            } else {
                // 选择另一颗自己的棋子
                if (canSelectPiece(position)) {
                    selectedPosition = position
                    validMoves = calculateValidMoves(position)
                }
            }
        } else {
            // 点击空位置
            if (selectedPosition != null) {
                attemptMove(position)
            }
        }
    }

    /**
     * 检查是否可以选择该棋子
     */
    private fun canSelectPiece(position: ChessPosition): Boolean {
        val piece = engine.pieceAt(position) ?: return false

        // 单人模式下，只能选择自己的棋子
        if (isSinglePlayer) {
            return piece.color == playerColor && piece.color == engine.currentTurn
        }

        // 双人模式下，只能选择当前回合的棋子
        return piece.color == engine.currentTurn
    }

    /**
     * 计算合法移动位置
     */
    private fun calculateValidMoves(position: ChessPosition): List<ChessPosition> {
        val moves = mutableListOf<ChessPosition>()

        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val targetPos = ChessPosition(x, y)
                if (engine.isValidMove(position, targetPos)) {
                    moves.add(targetPos)
                }
            }
        }

        return moves
    }

    /**
     * 尝试移动
     */
    private fun attemptMove(position: ChessPosition) {
        val from = selectedPosition ?: return

        if (engine.movePiece(from, position)) {
            moveHistory = engine.moveHistory.toList()
            selectedPosition = null
            validMoves = emptyList()

            // 检查游戏状态
            checkGameState()

            // 如果是单人模式且轮到 AI
            if (isSinglePlayer && !isGameOver && engine.currentTurn != playerColor) {
                viewModelScope.launch {
                    delay(500)
                    makeAIMove()
                }
            }
        }
    }

    /**
     * 检查游戏状态
     */
    private fun checkGameState() {
        isInCheck = engine.isInCheck(engine.currentTurn)

        if (engine.isCheckmate(engine.currentTurn)) {
            isGameOver = true
            winner = if (engine.currentTurn == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED

            if (isSinglePlayer) {
                if (winner == playerColor) {
                    gamesWon++
                    gameResultMessage = "恭喜你赢了！"
                } else {
                    gamesLost++
                    gameResultMessage = "AI 获胜，再接再厉！"
                }
            } else {
                gameResultMessage = if (winner == ChessPieceColor.RED) "红方获胜！" else "黑方获胜！"
            }

            // 保存棋谱记录
            saveGameRecord(if (winner == playerColor) GameResult.WIN else GameResult.LOSE)

            showGameOverDialog = true
        } else if (engine.isGameOver) {
            isGameOver = true
            winner = engine.winner

            if (isSinglePlayer) {
                if (winner == playerColor) {
                    gamesWon++
                    gameResultMessage = "恭喜你赢了！"
                } else {
                    gamesLost++
                    gameResultMessage = "AI 获胜，再接再厉！"
                }
            } else {
                gameResultMessage = if (winner == ChessPieceColor.RED) "红方获胜！" else "黑方获胜！"
            }

            // 保存棋谱记录
            saveGameRecord(if (winner == playerColor) GameResult.WIN else GameResult.LOSE)

            showGameOverDialog = true
        }
    }

    /**
     * 保存棋谱记录
     */
    private fun saveGameRecord(result: GameResult) {
        val duration = System.currentTimeMillis() - gameStartTime
        val moveRecords = convertMovesToRecords(engine.moveHistory)

        val record = ChessGameRecord(
            id = currentRecordId ?: java.util.UUID.randomUUID().toString(),
            date = gameStartTime,
            playerColor = playerColor,
            aiDifficulty = aiDifficulty,
            moves = moveRecords,
            result = result,
            totalMoves = moveRecords.size,
            duration = duration
        )

        recordManager.saveRecord(record)
    }

    /**
     * 转换移动记录
     */
    private fun convertMovesToRecords(moves: List<ChessMove>): List<ChessMoveRecord> {
        return moves.mapIndexed { index, move ->
            ChessMoveRecord(
                moveNumber = index + 1,
                fromX = move.from.x,
                fromY = move.from.y,
                toX = move.to.x,
                toY = move.to.y,
                pieceType = move.piece.type,
                pieceColor = move.piece.color,
                capturedPieceType = move.capturedPiece?.type,
                isCheck = false,
                timestamp = System.currentTimeMillis()
            )
        }
    }

    /**
     * AI 移动
     */
    private suspend fun makeAIMove() {
        if (isGameOver) return

        val aiDifficultyLevel = when (aiDifficulty) {
            0 -> ChessAI.Difficulty.EASY
            1 -> ChessAI.Difficulty.MEDIUM
            2 -> ChessAI.Difficulty.HARD
            else -> ChessAI.Difficulty.MASTER
        }

        val ai = ChessAI(aiDifficultyLevel, engine.currentTurn)

        withContext(Dispatchers.Default) {
            val bestMove = ai.getBestMove(engine)
            if (bestMove != null) {
                withContext(Dispatchers.Main) {
                    engine.movePiece(bestMove.from, bestMove.to)
                    moveHistory = engine.moveHistory.toList()
                    checkGameState()
                }
            }
        }
    }

    /**
     * 悔棋
     */
    fun undoMove() {
        if (moveHistory.isEmpty()) return

        // 单人模式下悔棋两步（玩家和 AI）
        if (isSinglePlayer && moveHistory.size >= 2) {
            engine.undoMove()
            engine.undoMove()
            moveHistory = engine.moveHistory.toList()
        } else if (!isSinglePlayer) {
            engine.undoMove()
            moveHistory = engine.moveHistory.toList()
        }

        selectedPosition = null
        validMoves = emptyList()
        isGameOver = false
        winner = null
        isInCheck = false
    }

    /**
     * 认输
     */
    fun resign() {
        isGameOver = true
        if (isSinglePlayer) {
            winner = if (playerColor == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
            gamesLost++
            gameResultMessage = "你认输了，AI 获胜！"
        } else {
            winner = if (engine.currentTurn == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
            gameResultMessage = if (winner == ChessPieceColor.RED) "红方获胜！" else "黑方获胜！"
        }
        showGameOverDialog = true
    }

    /**
     * 获取当前回合颜色
     */
    val currentTurnColor: ChessPieceColor
        get() = engine.currentTurn

    /**
     * 获取胜率
     */
    val winRate: String
        get() = if (gamesPlayed > 0) {
            val rate = gamesWon.toDouble() / gamesPlayed * 100
            "%.1f%%".format(rate)
        } else {
            "0%"
        }
}
