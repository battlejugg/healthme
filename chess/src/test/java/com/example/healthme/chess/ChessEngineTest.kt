package com.example.healthme.chess

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * 象棋引擎单元测试
 */
class ChessEngineTest {

    private lateinit var engine: ChessEngine

    @Before
    fun setUp() {
        engine = ChessEngine()
        engine.setupBoard()
    }

    @Test
    fun `test initial board has 32 pieces`() {
        var pieceCount = 0
        for (row in engine.board) {
            for (piece in row) {
                if (piece != null) pieceCount++
            }
        }
        assertEquals(32, pieceCount)
    }

    @Test
    fun `test red king at correct position`() {
        val king = engine.pieceAt(ChessPosition(4, 9))
        assertNotNull(king)
        assertEquals(ChessPieceType.KING, king!!.type)
        assertEquals(ChessPieceColor.RED, king.color)
    }

    @Test
    fun `test black king at correct position`() {
        val king = engine.pieceAt(ChessPosition(4, 0))
        assertNotNull(king)
        assertEquals(ChessPieceType.KING, king!!.type)
        assertEquals(ChessPieceColor.BLACK, king.color)
    }

    @Test
    fun `test red rooks at correct positions`() {
        val rookLeft = engine.pieceAt(ChessPosition(0, 9))
        val rookRight = engine.pieceAt(ChessPosition(8, 9))
        assertNotNull(rookLeft)
        assertNotNull(rookRight)
        assertEquals(ChessPieceType.ROOK, rookLeft!!.type)
        assertEquals(ChessPieceType.ROOK, rookRight!!.type)
    }

    @Test
    fun `test black cannons at correct positions`() {
        val cannonLeft = engine.pieceAt(ChessPosition(1, 2))
        val cannonRight = engine.pieceAt(ChessPosition(7, 2))
        assertNotNull(cannonLeft)
        assertNotNull(cannonRight)
        assertEquals(ChessPieceType.CANNON, cannonLeft!!.type)
        assertEquals(ChessPieceColor.BLACK, cannonLeft.color)
        assertEquals(ChessPieceType.CANNON, cannonRight!!.type)
        assertEquals(ChessPieceColor.BLACK, cannonRight.color)
    }

    @Test
    fun `test current turn is red initially`() {
        assertEquals(ChessPieceColor.RED, engine.currentTurn)
    }

    @Test
    fun `test game is not over initially`() {
        assertFalse(engine.isGameOver)
        assertNull(engine.winner)
    }

    @Test
    fun `test valid pawn move`() {
        // 红方兵(0,6)向前一步到(0,5)
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test invalid pawn two steps forward`() {
        // 红方兵不能一次走两步
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 4)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test invalid pawn backward move`() {
        // 红方兵不能后退
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 7)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test king stays in palace`() {
        // 红方帅(4,9)向前一步到(4,8)，仍在九宫内
        val from = ChessPosition(4, 9)
        val to = ChessPosition(4, 8)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test king cannot leave palace`() {
        // 红方帅不能走到九宫外(4,6)
        val from = ChessPosition(4, 9)
        val to = ChessPosition(4, 6)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test advisor diagonal move in palace`() {
        // 红方仕(3,9)斜走到(4,8)
        val from = ChessPosition(3, 9)
        val to = ChessPosition(4, 8)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test advisor cannot leave palace`() {
        // 红方仕不能走到九宫外
        val from = ChessPosition(3, 9)
        val to = ChessPosition(2, 7)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test horse move`() {
        // 红方马(1,9)走到(2,7) - 日字
        val from = ChessPosition(1, 9)
        val to = ChessPosition(2, 7)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test horse blocked by leg`() {
        // 红方马(1,9)想走到(0,7)，但马脚(0,8)有棋子（车）
        // 马脚(1,8)没有棋子，所以(0,7)方向可以走
        // 但(2,7)方向的马脚是(2,9)有棋子（相），所以不能走
        val from = ChessPosition(1, 9)
        val to = ChessPosition(3, 8)
        // 马脚在(2,9)，有相，被挡住
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test elephant move`() {
        // 红方相(2,9)走到(4,7) - 田字
        val from = ChessPosition(2, 9)
        val to = ChessPosition(4, 7)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test elephant cannot cross river`() {
        // 红方相不能过河
        val from = ChessPosition(2, 9)
        val to = ChessPosition(0, 5)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test rook straight move`() {
        // 红方车(0,9)走到(0,8)
        val from = ChessPosition(0, 9)
        val to = ChessPosition(0, 8)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test rook cannot jump`() {
        // 红方车(0,9)不能跳过棋子
        val from = ChessPosition(0, 9)
        val to = ChessPosition(0, 5)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test cannot capture own piece`() {
        // 红方车(0,9)不能吃自己的马(1,9)
        val from = ChessPosition(0, 9)
        val to = ChessPosition(1, 9)
        assertFalse(engine.isValidMove(from, to))
    }

    @Test
    fun `test move piece changes turn`() {
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        assertTrue(engine.movePiece(from, to))
        assertEquals(ChessPieceColor.BLACK, engine.currentTurn)
    }

    @Test
    fun `test move piece records history`() {
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        engine.movePiece(from, to)
        assertEquals(1, engine.moveHistory.size)
        assertEquals(from, engine.moveHistory[0].from)
        assertEquals(to, engine.moveHistory[0].to)
    }

    @Test
    fun `test invalid move returns false`() {
        // 尝试非法移动
        val from = ChessPosition(4, 9) // 帅
        val to = ChessPosition(4, 6) // 超出九宫
        assertFalse(engine.movePiece(from, to))
        // 回合不变
        assertEquals(ChessPieceColor.RED, engine.currentTurn)
    }

    @Test
    fun `test undo move restores state`() {
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        engine.movePiece(from, to)
        assertEquals(ChessPieceColor.BLACK, engine.currentTurn)

        assertTrue(engine.undoMove())
        assertEquals(ChessPieceColor.RED, engine.currentTurn)
        assertEquals(0, engine.moveHistory.size)
        // 兵应该回到原位
        assertNotNull(engine.pieceAt(from))
        assertNull(engine.pieceAt(to))
    }

    @Test
    fun `test undo empty history returns false`() {
        assertFalse(engine.undoMove())
    }

    @Test
    fun `test setup board resets game`() {
        // 走一步棋
        engine.movePiece(ChessPosition(0, 6), ChessPosition(0, 5))
        // 重新设置棋盘
        engine.setupBoard()
        // 验证状态重置
        assertEquals(ChessPieceColor.RED, engine.currentTurn)
        assertFalse(engine.isGameOver)
        assertEquals(0, engine.moveHistory.size)
    }

    @Test
    fun `test invalid position returns null`() {
        assertNull(engine.pieceAt(ChessPosition(-1, 0)))
        assertNull(engine.pieceAt(ChessPosition(0, -1)))
        assertNull(engine.pieceAt(ChessPosition(9, 0)))
        assertNull(engine.pieceAt(ChessPosition(0, 10)))
    }

    @Test
    fun `test chess position validity`() {
        assertTrue(ChessPosition(0, 0).isValid)
        assertTrue(ChessPosition(8, 9).isValid)
        assertFalse(ChessPosition(-1, 0).isValid)
        assertFalse(ChessPosition(0, 10).isValid)
        assertFalse(ChessPosition(9, 5).isValid)
    }

    @Test
    fun `test palace check`() {
        // 红方九宫
        assertTrue(ChessPosition(3, 9).isInPalace(ChessPieceColor.RED))
        assertTrue(ChessPosition(5, 7).isInPalace(ChessPieceColor.RED))
        assertTrue(ChessPosition(4, 8).isInPalace(ChessPieceColor.RED))
        assertFalse(ChessPosition(2, 9).isInPalace(ChessPieceColor.RED))
        assertFalse(ChessPosition(4, 6).isInPalace(ChessPieceColor.RED))

        // 黑方九宫
        assertTrue(ChessPosition(3, 0).isInPalace(ChessPieceColor.BLACK))
        assertTrue(ChessPosition(5, 2).isInPalace(ChessPieceColor.BLACK))
        assertFalse(ChessPosition(4, 3).isInPalace(ChessPieceColor.BLACK))
    }

    @Test
    fun `test own area check`() {
        // 红方区域 y:5-9
        assertTrue(ChessPosition(0, 5).isInOwnArea(ChessPieceColor.RED))
        assertTrue(ChessPosition(8, 9).isInOwnArea(ChessPieceColor.RED))
        assertFalse(ChessPosition(0, 4).isInOwnArea(ChessPieceColor.RED))

        // 黑方区域 y:0-4
        assertTrue(ChessPosition(0, 0).isInOwnArea(ChessPieceColor.BLACK))
        assertTrue(ChessPosition(8, 4).isInOwnArea(ChessPieceColor.BLACK))
        assertFalse(ChessPosition(0, 5).isInOwnArea(ChessPieceColor.BLACK))
    }

    @Test
    fun `test piece display names`() {
        val redKing = ChessPiece(type = ChessPieceType.KING, color = ChessPieceColor.RED, position = ChessPosition(0, 0))
        assertEquals("帅", redKing.displayName)

        val blackKing = ChessPiece(type = ChessPieceType.KING, color = ChessPieceColor.BLACK, position = ChessPosition(0, 0))
        assertEquals("将", blackKing.displayName)

        val redRook = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.RED, position = ChessPosition(0, 0))
        assertEquals("车", redRook.displayName)

        val blackRook = ChessPiece(type = ChessPieceType.ROOK, color = ChessPieceColor.BLACK, position = ChessPosition(0, 0))
        assertEquals("車", blackRook.displayName)
    }

    @Test
    fun `test copy engine state`() {
        engine.movePiece(ChessPosition(0, 6), ChessPosition(0, 5))
        val copy = engine.copy()

        assertEquals(engine.currentTurn, copy.currentTurn)
        assertEquals(engine.moveHistory.size, copy.moveHistory.size)
        assertEquals(engine.isGameOver, copy.isGameOver)

        // 修改副本不影响原引擎
        copy.movePiece(ChessPosition(0, 3), ChessPosition(0, 4))
        assertNotEquals(engine.currentTurn, copy.currentTurn)
    }

    @Test
    fun `test red pawn can move sideways after crossing river`() {
        // 手动设置一个已过河的红兵
        engine.board[4][0] = ChessPiece(
            type = ChessPieceType.PAWN, color = ChessPieceColor.RED, position = ChessPosition(0, 4)
        )
        // 已过河，可以左右移动
        // 向右
        assertTrue(engine.isValidMove(ChessPosition(0, 4), ChessPosition(1, 4)))
        // 向前
        assertTrue(engine.isValidMove(ChessPosition(0, 4), ChessPosition(0, 3)))
    }

    @Test
    fun `test cannon move without capture`() {
        // 黑方炮(1,2)向前到(1,3) - 无子阻挡
        val from = ChessPosition(1, 2)
        val to = ChessPosition(1, 3)
        assertTrue(engine.isValidMove(from, to))
    }

    @Test
    fun `test initial move history is empty`() {
        assertEquals(0, engine.moveHistory.size)
    }
}
