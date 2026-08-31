package com.example.healthme.chess

import kotlin.math.max
import kotlin.math.min

/**
 * 象棋 AI 引擎 (Minimax + Alpha-Beta 剪枝)
 */
class ChessAI(
    private val difficulty: Difficulty,
    private val aiColor: ChessPieceColor
) {
    enum class Difficulty {
        EASY, MEDIUM, HARD, MASTER
    }

    private var nodesSearched: Int = 0
    private val maxTime: Long = 2000 // 最大思考时间2秒
    private var startTime: Long = 0

    // 棋子价值表
    private val pieceValues = mapOf(
        ChessPieceType.KING to 10000,
        ChessPieceType.ROOK to 600,
        ChessPieceType.CANNON to 300,
        ChessPieceType.HORSE to 270,
        ChessPieceType.ELEPHANT to 120,
        ChessPieceType.ADVISOR to 120,
        ChessPieceType.PAWN to 30
    )

    // 兵/卒位置加成表
    private val pawnPositionBonus = arrayOf(
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(5, 10, 15, 20, 20, 20, 15, 10, 5),
        intArrayOf(10, 20, 30, 40, 50, 40, 30, 20, 10),
        intArrayOf(15, 30, 40, 50, 60, 50, 40, 30, 15),
        intArrayOf(20, 30, 50, 60, 70, 60, 50, 30, 20),
        intArrayOf(25, 35, 55, 65, 75, 65, 55, 35, 25),
        intArrayOf(30, 40, 60, 70, 80, 70, 60, 40, 30),
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0)
    )

    // 马位置加成表
    private val horsePositionBonus = arrayOf(
        intArrayOf(0, -10, 0, 0, 0, 0, 0, -10, 0),
        intArrayOf(0, 5, 10, 10, 15, 10, 10, 5, 0),
        intArrayOf(5, 10, 20, 20, 25, 20, 20, 10, 5),
        intArrayOf(5, 15, 25, 30, 35, 30, 25, 15, 5),
        intArrayOf(10, 20, 30, 35, 40, 35, 30, 20, 10),
        intArrayOf(10, 20, 30, 35, 40, 35, 30, 20, 10),
        intArrayOf(5, 15, 25, 30, 35, 30, 25, 15, 5),
        intArrayOf(5, 10, 20, 20, 25, 20, 20, 10, 5),
        intArrayOf(0, 5, 10, 10, 15, 10, 10, 5, 0),
        intArrayOf(0, -10, 0, 0, 0, 0, 0, -10, 0)
    )

    // 车位置加成表
    private val rookPositionBonus = arrayOf(
        intArrayOf(10, 15, 10, 20, 20, 20, 10, 15, 10),
        intArrayOf(10, 20, 15, 25, 25, 25, 15, 20, 10),
        intArrayOf(10, 20, 20, 30, 35, 30, 20, 20, 10),
        intArrayOf(15, 25, 25, 35, 40, 35, 25, 25, 15),
        intArrayOf(20, 30, 30, 40, 45, 40, 30, 30, 20),
        intArrayOf(20, 30, 30, 40, 45, 40, 30, 30, 20),
        intArrayOf(15, 25, 25, 35, 40, 35, 25, 25, 15),
        intArrayOf(10, 20, 20, 30, 35, 30, 20, 20, 10),
        intArrayOf(10, 20, 15, 25, 25, 25, 15, 20, 10),
        intArrayOf(10, 15, 10, 20, 20, 20, 10, 15, 10)
    )

    // 炮位置加成表
    private val cannonPositionBonus = arrayOf(
        intArrayOf(10, 10, 5, 15, 20, 15, 5, 10, 10),
        intArrayOf(10, 15, 10, 20, 25, 20, 10, 15, 10),
        intArrayOf(5, 10, 15, 20, 25, 20, 15, 10, 5),
        intArrayOf(10, 15, 20, 30, 35, 30, 20, 15, 10),
        intArrayOf(15, 20, 25, 35, 40, 35, 25, 20, 15),
        intArrayOf(15, 20, 25, 35, 40, 35, 25, 20, 15),
        intArrayOf(10, 15, 20, 30, 35, 30, 20, 15, 10),
        intArrayOf(5, 10, 15, 20, 25, 20, 15, 10, 5),
        intArrayOf(10, 15, 10, 20, 25, 20, 10, 15, 10),
        intArrayOf(10, 10, 5, 15, 20, 15, 5, 10, 10)
    )

    data class Move(val from: ChessPosition, val to: ChessPosition)

    /**
     * 获取最佳移动
     */
    fun getBestMove(engine: ChessEngine): Move? {
        nodesSearched = 0
        startTime = System.currentTimeMillis()

        return when (difficulty) {
            Difficulty.EASY -> getRandomMove(engine)
            Difficulty.MEDIUM -> searchBestMove(engine, 2)
            Difficulty.HARD -> searchBestMove(engine, 3)
            Difficulty.MASTER -> searchBestMove(engine, 4)
        }
    }

    /**
     * 随机移动 (简单难度)
     */
    private fun getRandomMove(engine: ChessEngine): Move? {
        val allMoves = getAllMoves(aiColor, engine)
        return if (allMoves.isNotEmpty()) allMoves.random() else null
    }

    /**
     * Minimax 搜索最佳移动
     */
    private fun searchBestMove(engine: ChessEngine, depth: Int): Move? {
        var bestMove: Move? = null
        var bestScore = Int.MIN_VALUE
        val isMaximizing = aiColor == ChessPieceColor.RED

        val allMoves = getAllMoves(aiColor, engine)

        // 移动排序：优先吃子移动
        val sortedMoves = allMoves.sortedByDescending { engine.pieceAt(it.to) != null }

        for (move in sortedMoves) {
            // 超时检查
            if (System.currentTimeMillis() - startTime > maxTime) break

            val tempEngine = engine.copy()
            tempEngine.movePiece(move.from, move.to)

            val score = minimax(tempEngine, depth - 1, Int.MIN_VALUE, Int.MAX_VALUE, !isMaximizing)

            if (score > bestScore) {
                bestScore = score
                bestMove = move
            }
        }

        return bestMove
    }

    /**
     * Minimax 算法 + Alpha-Beta 剪枝
     */
    private fun minimax(
        engine: ChessEngine,
        depth: Int,
        alpha: Int,
        beta: Int,
        isMaximizing: Boolean
    ): Int {
        nodesSearched++

        // 超时检查
        if (System.currentTimeMillis() - startTime > maxTime) {
            return evaluate(engine)
        }

        // 终局检测
        if (engine.isGameOver) {
            return when (engine.winner) {
                aiColor -> 100000 + depth
                if (aiColor == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED -> -100000 - depth
                else -> 0
            }
        }

        // 深度为0，返回评估分数
        if (depth == 0) {
            return evaluate(engine)
        }

        val currentColor = if (isMaximizing) ChessPieceColor.RED else ChessPieceColor.BLACK
        val allMoves = getAllMoves(currentColor, engine)

        // 无合法移动，被将死
        if (allMoves.isEmpty()) {
            return if (isMaximizing) -100000 - depth else 100000 + depth
        }

        return if (isMaximizing) {
            var maxEval = Int.MIN_VALUE
            var alphaVar = alpha

            for (move in allMoves) {
                val tempEngine = engine.copy()
                tempEngine.movePiece(move.from, move.to)

                val eval = minimax(tempEngine, depth - 1, alphaVar, beta, false)
                maxEval = max(maxEval, eval)
                alphaVar = max(alphaVar, eval)

                if (beta <= alphaVar) break // Beta 剪枝
            }

            maxEval
        } else {
            var minEval = Int.MAX_VALUE
            var betaVar = beta

            for (move in allMoves) {
                val tempEngine = engine.copy()
                tempEngine.movePiece(move.from, move.to)

                val eval = minimax(tempEngine, depth - 1, alpha, betaVar, true)
                minEval = min(minEval, eval)
                betaVar = min(betaVar, eval)

                if (betaVar <= alpha) break // Alpha 剪枝
            }

            minEval
        }
    }

    /**
     * 局面评估函数
     */
    private fun evaluate(engine: ChessEngine): Int {
        var score = 0

        // 1. 棋子价值评估
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val piece = engine.pieceAt(ChessPosition(x, y))
                if (piece != null) {
                    val pieceValue = getPieceValue(piece, x, y)
                    if (piece.color == ChessPieceColor.RED) {
                        score += pieceValue
                    } else {
                        score -= pieceValue
                    }
                }
            }
        }

        // 2. 机动性评估
        val redMoves = countAllMoves(ChessPieceColor.RED, engine)
        val blackMoves = countAllMoves(ChessPieceColor.BLACK, engine)
        score += (redMoves - blackMoves) * 5

        // 3. 将军威胁评估
        if (engine.isInCheck(ChessPieceColor.RED)) score -= 50
        if (engine.isInCheck(ChessPieceColor.BLACK)) score += 50

        // 4. 将/帅安全评估
        score += evaluateKingSafety(engine)

        return score
    }

    /**
     * 获取棋子价值 (包含位置加成)
     */
    private fun getPieceValue(piece: ChessPiece, x: Int, y: Int): Int {
        val baseValue = pieceValues[piece.type] ?: 0
        val adjustedY = if (piece.color == ChessPieceColor.RED) (9 - y) else y

        val positionBonus = when (piece.type) {
            ChessPieceType.PAWN -> pawnPositionBonus[adjustedY][x]
            ChessPieceType.HORSE -> horsePositionBonus[adjustedY][x]
            ChessPieceType.ROOK -> rookPositionBonus[adjustedY][x]
            ChessPieceType.CANNON -> cannonPositionBonus[adjustedY][x]
            else -> 0
        }

        return baseValue + positionBonus
    }

    /**
     * 将/帅安全评估
     */
    private fun evaluateKingSafety(engine: ChessEngine): Int {
        var score = 0
        var redKingPos: ChessPosition? = null
        var blackKingPos: ChessPosition? = null

        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val piece = engine.pieceAt(ChessPosition(x, y))
                if (piece?.type == ChessPieceType.KING) {
                    if (piece.color == ChessPieceColor.RED) {
                        redKingPos = ChessPosition(x, y)
                    } else {
                        blackKingPos = ChessPosition(x, y)
                    }
                }
            }
        }

        // 将/帅在九宫中心更安全
        redKingPos?.let { pos ->
            val centerDistance = Math.abs(pos.x - 4) + Math.abs(pos.y - 9)
            score += max(0, 20 - centerDistance * 5)
        }

        blackKingPos?.let { pos ->
            val centerDistance = Math.abs(pos.x - 4) + Math.abs(pos.y - 0)
            score -= max(0, 20 - centerDistance * 5)
        }

        return score
    }

    /**
     * 获取所有合法移动
     */
    private fun getAllMoves(color: ChessPieceColor, engine: ChessEngine): List<Move> {
        val moves = mutableListOf<Move>()

        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val pos = ChessPosition(x, y)
                val piece = engine.pieceAt(pos)
                if (piece?.color == color) {
                    for (toY in 0 until 10) {
                        for (toX in 0 until 9) {
                            val toPos = ChessPosition(toX, toY)
                            if (engine.isValidMove(pos, toPos)) {
                                moves.add(Move(pos, toPos))
                            }
                        }
                    }
                }
            }
        }

        return moves
    }

    /**
     * 计算合法移动数量
     */
    private fun countAllMoves(color: ChessPieceColor, engine: ChessEngine): Int {
        return getAllMoves(color, engine).size
    }

    /**
     * 获取搜索节点数
     */
    fun getSearchedNodes(): Int = nodesSearched
}
