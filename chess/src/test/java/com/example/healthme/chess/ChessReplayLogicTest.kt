package com.example.healthme.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回放重放逻辑单元测试
 *
 * 复现 ChessReplayScreen 中按 currentMoveIndex 重放走子的核心循环，
 * 验证每一步重建后的棋盘与走子记录一致（修复棋盘滞后一步的问题）。
 */
class ChessReplayLogicTest {

    @Test
    fun `replay applies each move in order and board matches step count`() {
        // 模拟一局：红中兵 (4,6)->(4,5)，黑中卒 (4,3)->(4,4)
        val game = ChessEngine().apply { setupBoard() }
        assertTrue(game.movePiece(ChessPosition(4, 6), ChessPosition(4, 5)))
        assertTrue(game.movePiece(ChessPosition(4, 3), ChessPosition(4, 4)))
        val moves = game.moveHistory.map { ChessMoveRecord(
            moveNumber = 0,
            fromX = it.from.x, fromY = it.from.y,
            toX = it.to.x, toY = it.to.y,
            pieceType = it.piece.type, pieceColor = it.piece.color
        ) }
        assertEquals(2, moves.size)

        // 逐步重放（等价于 ReplayView 中 remember(currentMoveIndex) 的逻辑）
        for (step in 0..moves.size) {
            val replay = ChessEngine().apply { setupBoard() }
            for (i in 0 until step) {
                val m = moves[i]
                assertTrue("第 $i 步重放应成功", replay.movePiece(m.fromPosition, m.toPosition))
            }

            val redPawn = replay.board.flatten().filterNotNull()
                .firstOrNull { it.type == ChessPieceType.PAWN && it.color == ChessPieceColor.RED && it.position.x == 4 }?.position
            val blackPawn = replay.board.flatten().filterNotNull()
                .firstOrNull { it.type == ChessPieceType.PAWN && it.color == ChessPieceColor.BLACK && it.position.x == 4 }?.position

            when (step) {
                0 -> {
                    assertEquals(ChessPosition(4, 6), redPawn)
                    assertEquals(ChessPosition(4, 3), blackPawn)
                }
                1 -> {
                    assertEquals("红兵应前进一步", ChessPosition(4, 5), redPawn)
                    assertEquals("黑卒未动", ChessPosition(4, 3), blackPawn)
                }
                2 -> {
                    assertEquals("红兵已前进", ChessPosition(4, 5), redPawn)
                    assertEquals("黑卒应前进一步", ChessPosition(4, 4), blackPawn)
                }
            }
        }
    }

    @Test
    fun `record totalMoves equals moveHistory size`() {
        val game = ChessEngine().apply { setupBoard() }
        game.movePiece(ChessPosition(4, 6), ChessPosition(4, 5))
        game.movePiece(ChessPosition(4, 3), ChessPosition(4, 4))
        val record = ChessGameRecord(
            id = "x", date = 0, playerColor = ChessPieceColor.RED, aiDifficulty = -1,
            moves = game.moveHistory.map { ChessMoveRecord(0, it.from.x, it.from.y, it.to.x, it.to.y, it.piece.type, it.piece.color) },
            result = GameResult.WIN, totalMoves = game.moveHistory.size, duration = 0
        )
        assertEquals(2, record.totalMoves)
        assertEquals(2, record.moves.size)
    }
}
