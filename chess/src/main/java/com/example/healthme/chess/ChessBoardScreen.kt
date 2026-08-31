package com.example.healthme.chess

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 棋盘颜色
val BoardColor = Color(0xFFE8C89F)
val LineColor = Color(0xFF4A4A4A)
val RedPieceColor = Color(0xFFD32F2F)
val BlackPieceColor = Color(0xFF1A1A1A)
val SelectedColor = Color(0x40FFEB3B)
val ValidMoveColor = Color(0x404CAF50)
val LastMoveColor = Color(0x302196F3)

@Composable
fun ChessBoardScreen(
    engine: ChessEngine,
    selectedPosition: ChessPosition?,
    validMoves: List<ChessPosition>,
    lastMove: ChessMove?,
    isFlipped: Boolean = false,
    onPositionClick: (ChessPosition) -> Unit
) {
    val cellSize = 40.dp
    val boardSize = cellSize * 9

    Box(
        modifier = Modifier
            .size(boardSize, boardSize + cellSize)
            .padding(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        // 将点击坐标映射到棋盘格子（空格点击由此处理，
                        // 棋子上的点击由棋子层 clickable 优先处理）
                        val cell = cellSize.toPx()
                        val dx = (offset.x / cell).toInt().coerceIn(0, 8)
                        val dy = (offset.y / cell).toInt().coerceIn(0, 9)
                        val pos = if (isFlipped) {
                            ChessPosition(8 - dx, 9 - dy)
                        } else {
                            ChessPosition(dx, dy)
                        }
                        onPositionClick(pos)
                    }
                }
        ) {
            drawChessBoard(engine, selectedPosition, validMoves, lastMove, isFlipped, cellSize.toPx())
        }

        // 棋子层
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val displayY = if (isFlipped) 9 - y else y
                val displayX = if (isFlipped) 8 - x else x
                val piece = engine.pieceAt(ChessPosition(x, y))
                if (piece != null) {
                    ChessPieceView(
                        piece = piece,
                        isSelected = selectedPosition == ChessPosition(x, y),
                        modifier = Modifier
                            .offset(
                                x = (displayX * cellSize.value).dp,
                                y = (displayY * cellSize.value).dp
                            )
                            .size(cellSize)
                            .clickable { onPositionClick(ChessPosition(x, y)) }
                    )
                }
            }
        }
    }
}

@Composable
fun ChessPieceView(
    piece: ChessPiece,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val pieceColor = if (piece.color == ChessPieceColor.RED) RedPieceColor else BlackPieceColor
    val backgroundColor = if (isSelected) SelectedColor else Color.White

    Box(
        modifier = modifier
            .padding(2.dp)
            .background(
                color = backgroundColor,
                shape = MaterialTheme.shapes.small
            )
            .border(
                width = 2.dp,
                color = pieceColor,
                shape = MaterialTheme.shapes.small
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = piece.displayName,
            color = pieceColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

fun DrawScope.drawChessBoard(
    engine: ChessEngine,
    selectedPosition: ChessPosition?,
    validMoves: List<ChessPosition>,
    lastMove: ChessMove?,
    isFlipped: Boolean,
    cellSize: Float
) {
    // 绘制棋盘背景
    drawRect(color = BoardColor)

    // 绘制网格线
    for (i in 0 until 9) {
        // 竖线
        drawLine(
            color = LineColor,
            start = Offset(i * cellSize + cellSize / 2, cellSize / 2),
            end = Offset(i * cellSize + cellSize / 2, 9 * cellSize + cellSize / 2),
            strokeWidth = 2f
        )
    }

    for (i in 0 until 10) {
        // 横线
        drawLine(
            color = LineColor,
            start = Offset(cellSize / 2, i * cellSize + cellSize / 2),
            end = Offset(8 * cellSize + cellSize / 2, i * cellSize + cellSize / 2),
            strokeWidth = 2f
        )
    }

    // 绘制九宫格斜线
    // 红方九宫
    drawLine(
        color = LineColor,
        start = Offset(3 * cellSize + cellSize / 2, 7 * cellSize + cellSize / 2),
        end = Offset(5 * cellSize + cellSize / 2, 9 * cellSize + cellSize / 2),
        strokeWidth = 2f
    )
    drawLine(
        color = LineColor,
        start = Offset(5 * cellSize + cellSize / 2, 7 * cellSize + cellSize / 2),
        end = Offset(3 * cellSize + cellSize / 2, 9 * cellSize + cellSize / 2),
        strokeWidth = 2f
    )

    // 黑方九宫
    drawLine(
        color = LineColor,
        start = Offset(3 * cellSize + cellSize / 2, cellSize / 2),
        end = Offset(5 * cellSize + cellSize / 2, 2 * cellSize + cellSize / 2),
        strokeWidth = 2f
    )
    drawLine(
        color = LineColor,
        start = Offset(5 * cellSize + cellSize / 2, cellSize / 2),
        end = Offset(3 * cellSize + cellSize / 2, 2 * cellSize + cellSize / 2),
        strokeWidth = 2f
    )

    // 绘制楚河汉界
    drawRect(
        color = Color(0xFFF5DEB3),
        topLeft = Offset(cellSize / 2, 4 * cellSize + cellSize / 2),
        size = Size(8 * cellSize, cellSize)
    )

    // 绘制选中位置高亮
    selectedPosition?.let { pos ->
        val displayY = if (isFlipped) 9 - pos.y else pos.y
        val displayX = if (isFlipped) 8 - pos.x else pos.x
        drawRect(
            color = SelectedColor,
            topLeft = Offset(displayX * cellSize, displayY * cellSize),
            size = Size(cellSize, cellSize)
        )
    }

    // 绘制合法移动提示
    validMoves.forEach { pos ->
        val displayY = if (isFlipped) 9 - pos.y else pos.y
        val displayX = if (isFlipped) 8 - pos.x else pos.x
        drawCircle(
            color = ValidMoveColor,
            radius = cellSize / 4,
            center = Offset(displayX * cellSize + cellSize / 2, displayY * cellSize + cellSize / 2)
        )
    }

    // 绘制最后一步移动标记
    lastMove?.let { move ->
        // 起点标记
        val fromDisplayY = if (isFlipped) 9 - move.from.y else move.from.y
        val fromDisplayX = if (isFlipped) 8 - move.from.x else move.from.x
        drawRect(
            color = LastMoveColor,
            topLeft = Offset(fromDisplayX * cellSize, fromDisplayY * cellSize),
            size = Size(cellSize, cellSize)
        )

        // 终点标记
        val toDisplayY = if (isFlipped) 9 - move.to.y else move.to.y
        val toDisplayX = if (isFlipped) 8 - move.to.x else move.to.x
        drawRect(
            color = LastMoveColor,
            topLeft = Offset(toDisplayX * cellSize, toDisplayY * cellSize),
            size = Size(cellSize, cellSize)
        )
    }
}
