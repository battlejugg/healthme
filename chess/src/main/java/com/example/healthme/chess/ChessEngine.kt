package com.example.healthme.chess

import java.util.UUID

// 棋子类型
enum class ChessPieceType {
    KING, ADVISOR, ELEPHANT, HORSE, ROOK, CANNON, PAWN
}

// 棋子颜色
enum class ChessPieceColor {
    RED, BLACK
}

// 棋盘位置
data class ChessPosition(val x: Int, val y: Int) {
    val isValid: Boolean get() = x in 0..8 && y in 0..9

    // 是否在红方区域 (y: 5-9)
    val isRedArea: Boolean get() = y in 5..9

    // 是否在黑方区域 (y: 0-4)
    val isBlackArea: Boolean get() = y in 0..4

    // 是否在九宫格内
    fun isInPalace(color: ChessPieceColor): Boolean {
        if (x < 3 || x > 5) return false
        return if (color == ChessPieceColor.RED) {
            y in 7..9
        } else {
            y in 0..2
        }
    }

    // 是否在自己的区域
    fun isInOwnArea(color: ChessPieceColor): Boolean {
        return if (color == ChessPieceColor.RED) isRedArea else isBlackArea
    }
}

// 棋子
data class ChessPiece(
    val id: String = UUID.randomUUID().toString(),
    val type: ChessPieceType,
    val color: ChessPieceColor,
    var position: ChessPosition
) {
    val displayName: String
        get() = when (type to color) {
            ChessPieceType.KING to ChessPieceColor.RED -> "帅"
            ChessPieceType.KING to ChessPieceColor.BLACK -> "将"
            ChessPieceType.ADVISOR to ChessPieceColor.RED -> "仕"
            ChessPieceType.ADVISOR to ChessPieceColor.BLACK -> "士"
            ChessPieceType.ELEPHANT to ChessPieceColor.RED -> "相"
            ChessPieceType.ELEPHANT to ChessPieceColor.BLACK -> "象"
            ChessPieceType.HORSE to ChessPieceColor.RED -> "马"
            ChessPieceType.HORSE to ChessPieceColor.BLACK -> "馬"
            ChessPieceType.ROOK to ChessPieceColor.RED -> "车"
            ChessPieceType.ROOK to ChessPieceColor.BLACK -> "車"
            ChessPieceType.CANNON to ChessPieceColor.RED -> "炮"
            ChessPieceType.CANNON to ChessPieceColor.BLACK -> "砲"
            ChessPieceType.PAWN to ChessPieceColor.RED -> "兵"
            ChessPieceType.PAWN to ChessPieceColor.BLACK -> "卒"
            else -> ""
        }
}

// 移动记录
data class ChessMove(
    val piece: ChessPiece,
    val from: ChessPosition,
    val to: ChessPosition,
    var capturedPiece: ChessPiece? = null
)

// 象棋游戏引擎
class ChessEngine {
    // 棋盘 10x9 (y: 0-9, x: 0-8)
    var board: Array<Array<ChessPiece?>> = Array(10) { Array(9) { null } }
        private set

    var currentTurn: ChessPieceColor = ChessPieceColor.RED
        private set

    var moveHistory: MutableList<ChessMove> = mutableListOf()
        private set

    var isGameOver: Boolean = false
        private set

    var winner: ChessPieceColor? = null
        private set

    // 初始化棋盘
    fun setupBoard() {
        board = Array(10) { Array(9) { null } }

        // 黑方棋子 (上方, y: 0-4)
        board[0][0] = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.BLACK, position = ChessPosition(0, 0))
        board[0][1] = ChessPiece(type = ChessPieceType.HORSE, color = ChessPieceColor.BLACK, position = ChessPosition(1, 0))
        board[0][2] = ChessPiece(type = ChessPieceType.ELEPHANT, color = ChessPieceColor.BLACK, position = ChessPosition(2, 0))
        board[0][3] = ChessPiece(type = ChessPieceType.ADVISOR, color = ChessPieceColor.BLACK, position = ChessPosition(3, 0))
        board[0][4] = ChessPiece(type = ChessPieceType.KING, color = ChessPieceColor.BLACK, position = ChessPosition(4, 0))
        board[0][5] = ChessPiece(type = ChessPieceType.ADVISOR, color = ChessPieceColor.BLACK, position = ChessPosition(5, 0))
        board[0][6] = ChessPiece(type = ChessPieceType.ELEPHANT, color = ChessPieceColor.BLACK, position = ChessPosition(6, 0))
        board[0][7] = ChessPiece(type = ChessPieceType.HORSE, color = ChessPieceColor.BLACK, position = ChessPosition(7, 0))
        board[0][8] = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.BLACK, position = ChessPosition(8, 0))
        board[2][1] = ChessPiece(type = ChessPieceType.CANNON, color = ChessPieceColor.BLACK, position = ChessPosition(1, 2))
        board[2][7] = ChessPiece(type = ChessPieceType.CANNON, color = ChessPieceColor.BLACK, position = ChessPosition(7, 2))
        board[3][0] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.BLACK, position = ChessPosition(0, 3))
        board[3][2] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.BLACK, position = ChessPosition(2, 3))
        board[3][4] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.BLACK, position = ChessPosition(4, 3))
        board[3][6] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.BLACK, position = ChessPosition(6, 3))
        board[3][8] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.BLACK, position = ChessPosition(8, 3))

        // 红方棋子 (下方, y: 5-9)
        board[9][0] = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.RED, position = ChessPosition(0, 9))
        board[9][1] = ChessPiece(type = ChessPieceType.HORSE, color = ChessPieceColor.RED, position = ChessPosition(1, 9))
        board[9][2] = ChessPiece(type = ChessPieceType.ELEPHANT, color = ChessPieceColor.RED, position = ChessPosition(2, 9))
        board[9][3] = ChessPiece(type = ChessPieceType.ADVISOR, color = ChessPieceColor.RED, position = ChessPosition(3, 9))
        board[9][4] = ChessPiece(type = ChessPieceType.KING, color = ChessPieceColor.RED, position = ChessPosition(4, 9))
        board[9][5] = ChessPiece(type = ChessPieceType.ADVISOR, color = ChessPieceColor.RED, position = ChessPosition(5, 9))
        board[9][6] = ChessPiece(type = ChessPieceType.ELEPHANT, color = ChessPieceColor.RED, position = ChessPosition(6, 9))
        board[9][7] = ChessPiece(type = ChessPieceType.HORSE, color = ChessPieceColor.RED, position = ChessPosition(7, 9))
        board[9][8] = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.RED, position = ChessPosition(8, 9))
        board[7][1] = ChessPiece(type = ChessPieceType.CANNON, color = ChessPieceColor.RED, position = ChessPosition(1, 7))
        board[7][7] = ChessPiece(type = ChessPieceType.CANNON, color = ChessPieceColor.RED, position = ChessPosition(7, 7))
        board[6][0] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(0, 6))
        board[6][2] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(2, 6))
        board[6][4] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(4, 6))
        board[6][6] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(6, 6))
        board[6][8] = ChessPiece(type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(8, 6))

        currentTurn = ChessPieceColor.RED
        moveHistory.clear()
        isGameOver = false
        winner = null
    }

    // 获取指定位置的棋子
    fun pieceAt(position: ChessPosition): ChessPiece? {
        if (!position.isValid) return null
        return board[position.y][position.x]
    }

    // 快照恢复重入：清空棋盘并按服务端权威数据重建棋子（不产生走子记录）
    fun loadPieces(pieces: List<ChessPiece>) {
        board = Array(10) { Array<ChessPiece?>(9) { null } }
        for (piece in pieces) {
            val pos = piece.position
            if (!pos.isValid) continue
            board[pos.y][pos.x] = piece
        }
    }

    // 快照恢复重入：设置服务端当前行棋方
    fun setTurn(color: ChessPieceColor) {
        currentTurn = color
    }

    // 验证移动是否合法
    fun isValidMove(from: ChessPosition, to: ChessPosition): Boolean {
        if (!from.isValid || !to.isValid) return false
        val piece = pieceAt(from) ?: return false

        // 不能吃自己的棋子
        val targetPiece = pieceAt(to)
        if (targetPiece != null && targetPiece.color == piece.color) return false

        // 检查是否符合该棋子的移动规则
        val validMove = checkPieceMoveRule(piece, from, to)

        // 检查移动后是否会被将军（送将）
        if (validMove) {
            return !wouldBeInCheck(from, to, piece.color)
        }

        return false
    }

    // 检查棋子移动规则
    private fun checkPieceMoveRule(piece: ChessPiece, from: ChessPosition, to: ChessPosition): Boolean {
        return when (piece.type) {
            ChessPieceType.KING -> checkKingMove(from, to, piece.color)
            ChessPieceType.ADVISOR -> checkAdvisorMove(from, to, piece.color)
            ChessPieceType.ELEPHANT -> checkElephantMove(from, to, piece.color)
            ChessPieceType.HORSE -> checkHorseMove(from, to)
            ChessPieceType.ROOK -> checkRookMove(from, to)
            ChessPieceType.CANNON -> checkCannonMove(from, to)
            ChessPieceType.PAWN -> checkPawnMove(from, to, piece.color)
        }
    }

    // 将/帅：只能在九宫格内移动，每次一步
    private fun checkKingMove(from: ChessPosition, to: ChessPosition, color: ChessPieceColor): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 只能移动一步
        if (!((dx == 1 && dy == 0) || (dx == 0 && dy == 1))) return false

        // 必须在九宫格内
        return to.isInPalace(color)
    }

    // 士/仕：只能在九宫格内斜走一步
    private fun checkAdvisorMove(from: ChessPosition, to: ChessPosition, color: ChessPieceColor): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 只能斜走一步
        if (!(dx == 1 && dy == 1)) return false

        // 必须在九宫格内
        return to.isInPalace(color)
    }

    // 象/相：走"田"字，不能过河，需要检查象眼
    private fun checkElephantMove(from: ChessPosition, to: ChessPosition, color: ChessPieceColor): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 必须走"田"字
        if (!(dx == 2 && dy == 2)) return false

        // 不能过河
        if (!to.isInOwnArea(color)) return false

        // 检查象眼（田字中心）
        val eyeX = (from.x + to.x) / 2
        val eyeY = (from.y + to.y) / 2
        val eyePosition = ChessPosition(eyeX, eyeY)

        return pieceAt(eyePosition) == null
    }

    // 马：走"日"字，需要检查马脚
    private fun checkHorseMove(from: ChessPosition, to: ChessPosition): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 必须走"日"字
        if (!((dx == 1 && dy == 2) || (dx == 2 && dy == 1))) return false

        // 检查马脚
        val legPosition = if (dx == 2) {
            ChessPosition((from.x + to.x) / 2, from.y)
        } else {
            ChessPosition(from.x, (from.y + to.y) / 2)
        }

        return pieceAt(legPosition) == null
    }

    // 车：直线走，不能跳过棋子
    private fun checkRookMove(from: ChessPosition, to: ChessPosition): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 必须直线走
        if (!((dx == 0 && dy > 0) || (dx > 0 && dy == 0))) return false

        // 检查路径上是否有棋子
        return isPathClear(from, to)
    }

    // 炮：直线走，吃子必须跳过一个棋子
    private fun checkCannonMove(from: ChessPosition, to: ChessPosition): Boolean {
        val dx = Math.abs(to.x - from.x)
        val dy = Math.abs(to.y - from.y)

        // 必须直线走
        if (!((dx == 0 && dy > 0) || (dx > 0 && dy == 0))) return false

        val piecesBetween = countPiecesBetween(from, to)
        val targetPiece = pieceAt(to)

        return if (targetPiece == null) {
            // 移动不吃子，路径必须为空
            piecesBetween == 0
        } else {
            // 吃子，必须跳过一个棋子（炮架）
            piecesBetween == 1
        }
    }

    // 兵/卒：过河前只能向前，过河后可以左右
    private fun checkPawnMove(from: ChessPosition, to: ChessPosition, color: ChessPieceColor): Boolean {
        val dx = to.x - from.x
        val dy = to.y - from.y

        return if (color == ChessPieceColor.RED) {
            // 红方向上走
            if (from.isRedArea) {
                // 未过河，只能向前
                dx == 0 && dy == -1
            } else {
                // 已过河，可以向前或左右
                (dx == 0 && dy == -1) || (dy == 0 && Math.abs(dx) == 1)
            }
        } else {
            // 黑方向下走
            if (from.isBlackArea) {
                // 未过河，只能向前
                dx == 0 && dy == 1
            } else {
                // 已过河，可以向前或左右
                (dx == 0 && dy == 1) || (dy == 0 && Math.abs(dx) == 1)
            }
        }
    }

    // 检查路径是否畅通
    private fun isPathClear(from: ChessPosition, to: ChessPosition): Boolean {
        return countPiecesBetween(from, to) == 0
    }

    // 计算两点之间的棋子数量
    private fun countPiecesBetween(from: ChessPosition, to: ChessPosition): Int {
        var count = 0

        if (from.x == to.x) {
            // 纵向移动
            val minY = Math.min(from.y, to.y)
            val maxY = Math.max(from.y, to.y)
            for (y in (minY + 1) until maxY) {
                if (board[y][from.x] != null) {
                    count++
                }
            }
        } else if (from.y == to.y) {
            // 横向移动
            val minX = Math.min(from.x, to.x)
            val maxX = Math.max(from.x, to.x)
            for (x in (minX + 1) until maxX) {
                if (board[from.y][x] != null) {
                    count++
                }
            }
        }

        return count
    }

    // 检查移动后是否会被将军
    private fun wouldBeInCheck(from: ChessPosition, to: ChessPosition, color: ChessPieceColor): Boolean {
        // 模拟移动
        val tempBoard = board.map { row -> row.map { it?.copy() }.toTypedArray() }.toTypedArray()
        val piece = tempBoard[from.y][from.x]!!
        piece.position = to
        tempBoard[to.y][to.x] = piece
        tempBoard[from.y][from.x] = null

        // 找到对方的将/帅位置
        val opponentColor = if (color == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
        var opponentKingPosition: ChessPosition? = null

        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val p = tempBoard[y][x]
                if (p != null && p.type == ChessPieceType.KING && p.color == opponentColor) {
                    opponentKingPosition = ChessPosition(x, y)
                    break
                }
            }
            if (opponentKingPosition != null) break
        }

        // 检查对方的将/帅是否被攻击
        if (opponentKingPosition != null) {
            for (y in 0 until 10) {
                for (x in 0 until 9) {
                    val p = tempBoard[y][x]
                    if (p != null && p.color == color) {
                        val piecePos = ChessPosition(x, y)
                        if (checkPieceMoveRule(p, piecePos, opponentKingPosition)) {
                            return true
                        }
                    }
                }
            }
        }

        return false
    }

    // 执行移动
    fun movePiece(from: ChessPosition, to: ChessPosition): Boolean {
        if (!isValidMove(from, to)) return false

        val piece = pieceAt(from) ?: return false
        val capturedPiece = pieceAt(to)

        // 更新棋盘
        piece.position = to
        board[to.y][to.x] = piece
        board[from.y][from.x] = null

        // 记录移动
        val move = ChessMove(piece.copy(), from, to, capturedPiece)
        moveHistory.add(move)

        // 检查是否吃掉将/帅
        if (capturedPiece?.type == ChessPieceType.KING) {
            isGameOver = true
            winner = currentTurn
        }

        // 切换回合
        currentTurn = if (currentTurn == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED

        return true
    }

    // 悔棋
    fun undoMove(): Boolean {
        val lastMove = moveHistory.lastOrNull() ?: return false
        moveHistory.removeAt(moveHistory.size - 1)

        // 恢复被吃的棋子
        lastMove.capturedPiece?.let { captured ->
            board[captured.position.y][captured.position.x] = captured
        }

        // 恢复移动的棋子
        val piece = lastMove.piece.copy()
        piece.position = lastMove.from
        board[lastMove.from.y][lastMove.from.x] = piece
        board[lastMove.to.y][lastMove.to.x] = lastMove.capturedPiece

        // 切换回上一回合
        currentTurn = if (currentTurn == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED

        isGameOver = false
        winner = null

        return true
    }

    // 检查是否被将军
    fun isInCheck(color: ChessPieceColor): Boolean {
        // 找到将/帅位置
        var kingPosition: ChessPosition? = null
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val p = board[y][x]
                if (p != null && p.type == ChessPieceType.KING && p.color == color) {
                    kingPosition = ChessPosition(x, y)
                    break
                }
            }
            if (kingPosition != null) break
        }

        val kingPos = kingPosition ?: return false

        // 检查是否被对方棋子攻击
        val opponentColor = if (color == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val p = board[y][x]
                if (p != null && p.color == opponentColor) {
                    val piecePos = ChessPosition(x, y)
                    if (checkPieceMoveRule(p, piecePos, kingPos)) {
                        if (isPathClear(piecePos, kingPos) || p.type == ChessPieceType.HORSE || p.type == ChessPieceType.PAWN) {
                            return true
                        }
                    }
                }
            }
        }

        return false
    }

    // 检查是否被将死
    fun isCheckmate(color: ChessPieceColor): Boolean {
        // 遍历所有该颜色的棋子
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val piece = board[y][x]
                if (piece != null && piece.color == color) {
                    val fromPos = ChessPosition(x, y)
                    // 尝试所有可能的目标位置
                    for (toY in 0 until 10) {
                        for (toX in 0 until 9) {
                            val toPos = ChessPosition(toX, toY)
                            if (isValidMove(fromPos, toPos)) {
                                return false // 至少有一个合法移动
                            }
                        }
                    }
                }
            }
        }
        return true // 没有合法移动，被将死
    }

    // 深拷贝引擎状态
    fun copy(): ChessEngine {
        val newEngine = ChessEngine()
        newEngine.board = board.map { row -> row.map { it?.copy() }.toTypedArray() }.toTypedArray()
        newEngine.currentTurn = currentTurn
        newEngine.moveHistory = moveHistory.map { it.copy() }.toMutableList()
        newEngine.isGameOver = isGameOver
        newEngine.winner = winner
        return newEngine
    }
}
