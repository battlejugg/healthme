package com.example.healthme.chess

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 象棋引擎 Instrumented 测试
 * 需要在 Android 设备或模拟器上运行
 */
@RunWith(AndroidJUnit4::class)
class ChessEngineInstrumentedTest {

    private lateinit var engine: ChessEngine

    @Before
    fun setUp() {
        engine = ChessEngine()
        engine.setupBoard()
    }

    @Test
    fun testInitialBoardSetup() {
        var pieceCount = 0
        for (row in engine.board) {
            for (piece in row) {
                if (piece != null) pieceCount++
            }
        }
        assertEquals("初始棋盘应有32个棋子", 32, pieceCount)
    }

    @Test
    fun testRedKingPosition() {
        val king = engine.pieceAt(ChessPosition(4, 9))
        assertNotNull("红方帅应在位置(4,9)", king)
        assertEquals(ChessPieceType.KING, king!!.type)
        assertEquals(ChessPieceColor.RED, king.color)
    }

    @Test
    fun testBlackKingPosition() {
        val king = engine.pieceAt(ChessPosition(4, 0))
        assertNotNull("黑方将在位置(4,0)", king)
        assertEquals(ChessPieceType.KING, king!!.type)
        assertEquals(ChessPieceColor.BLACK, king.color)
    }

    @Test
    fun testValidPawnMove() {
        // 红方兵(0,6)向前一步到(0,5)
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        assertTrue("兵向前一步应合法", engine.isValidMove(from, to))
    }

    @Test
    fun testInvalidPawnMove() {
        // 红方兵不能一次走两步
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 4)
        assertFalse("兵不能一次走两步", engine.isValidMove(from, to))
    }

    @Test
    fun testKingStaysInPalace() {
        // 红方帅(4,9)向前一步到(4,8)，仍在九宫内
        val from = ChessPosition(4, 9)
        val to = ChessPosition(4, 8)
        assertTrue("帅在九宫内移动应合法", engine.isValidMove(from, to))
    }

    @Test
    fun testKingCannotLeavePalace() {
        // 红方帅不能走到九宫外(4,6)
        val from = ChessPosition(4, 9)
        val to = ChessPosition(4, 6)
        assertFalse("帅不能离开九宫", engine.isValidMove(from, to))
    }

    @Test
    fun testMovePieceChangesTurn() {
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        assertTrue("走棋应成功", engine.movePiece(from, to))
        assertEquals("走棋后应切换到黑方", ChessPieceColor.BLACK, engine.currentTurn)
    }

    @Test
    fun testUndoMove() {
        val from = ChessPosition(0, 6)
        val to = ChessPosition(0, 5)
        engine.movePiece(from, to)
        assertEquals("走棋后应切换到黑方", ChessPieceColor.BLACK, engine.currentTurn)

        assertTrue("悔棋应成功", engine.undoMove())
        assertEquals("悔棋后应切换回红方", ChessPieceColor.RED, engine.currentTurn)
        assertEquals("悔棋后历史记录应为空", 0, engine.moveHistory.size)
    }

    @Test
    fun testCannotCaptureOwnPiece() {
        // 红方车(0,9)不能吃自己的马(1,9)
        val from = ChessPosition(0, 9)
        val to = ChessPosition(1, 9)
        assertFalse("不能吃自己的棋子", engine.isValidMove(from, to))
    }

    @Test
    fun testHorseBlockedByLeg() {
        // 红方马(1,9)想走到(3,8)，但马脚(2,9)有棋子（相），被挡住
        val from = ChessPosition(1, 9)
        val to = ChessPosition(3, 8)
        assertFalse("马脚被挡住时不能移动", engine.isValidMove(from, to))
    }

    @Test
    fun testElephantCannotCrossRiver() {
        // 红方相不能过河
        val from = ChessPosition(2, 9)
        val to = ChessPosition(0, 5)
        assertFalse("相不能过河", engine.isValidMove(from, to))
    }
}
