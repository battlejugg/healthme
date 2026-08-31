package com.example.healthme.chess

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessGameScreen(
    viewModel: ChessViewModel,
    onBack: () -> Unit
) {
    val engine = viewModel.engine
    val selectedPosition = viewModel.selectedPosition
    val validMoves = viewModel.validMoves
    val isGameOver = viewModel.isGameOver
    val winner = viewModel.winner
    val isInCheck = viewModel.isInCheck
    val moveHistory = viewModel.moveHistory
    val showGameOverDialog = viewModel.showGameOverDialog
    val gameResultMessage = viewModel.gameResultMessage

    var showResignDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("象棋游戏") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                actions = {
                    if (moveHistory.isNotEmpty() && !isGameOver) {
                        TextButton(onClick = { viewModel.undoMove() }) {
                            Text("悔棋")
                        }
                    }
                    if (!isGameOver) {
                        TextButton(onClick = { showResignDialog = true }) {
                            Text("认输")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 状态栏
            GameStatusBar(
                currentTurn = viewModel.currentTurnColor,
                isInCheck = isInCheck,
                playerColor = viewModel.playerColor
            )

            Spacer(Modifier.height(16.dp))

            // 棋盘
            ChessBoardScreen(
                engine = engine,
                selectedPosition = selectedPosition,
                validMoves = validMoves,
                lastMove = moveHistory.lastOrNull(),
                isFlipped = viewModel.playerColor == ChessPieceColor.BLACK,
                onPositionClick = { position ->
                    viewModel.selectPosition(position)
                }
            )

            Spacer(Modifier.height(16.dp))

            // 游戏信息
            GameInfoPanel(
                gamesPlayed = viewModel.gamesPlayed,
                gamesWon = viewModel.gamesWon,
                winRate = viewModel.winRate
            )
        }
    }

    // 游戏结束对话框
    if (showGameOverDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("游戏结束") },
            text = { Text(gameResultMessage) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.startNewGame(
                        singlePlayer = viewModel.isSinglePlayer,
                        color = viewModel.playerColor,
                        difficulty = viewModel.aiDifficulty
                    )
                }) {
                    Text("再来一局")
                }
            },
            dismissButton = {
                TextButton(onClick = onBack) {
                    Text("返回")
                }
            }
        )
    }

    // 认输确认对话框
    if (showResignDialog) {
        AlertDialog(
            onDismissRequest = { showResignDialog = false },
            title = { Text("确认认输") },
            text = { Text("确定要认输吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showResignDialog = false
                    viewModel.resign()
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResignDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
fun GameStatusBar(
    currentTurn: ChessPieceColor,
    isInCheck: Boolean,
    playerColor: ChessPieceColor
) {
    val turnText = if (currentTurn == ChessPieceColor.RED) "红方" else "黑方"
    val statusText = buildString {
        append(turnText)
        append("回合")
        if (isInCheck) {
            append(" - 将军！")
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (currentTurn == ChessPieceColor.RED) RedPieceColor.copy(alpha = 0.1f) else BlackPieceColor.copy(alpha = 0.1f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (currentTurn == ChessPieceColor.RED) RedPieceColor else BlackPieceColor
            )
            if (isInCheck) {
                Text(
                    text = "⚠️",
                    fontSize = 24.sp
                )
            }
        }
    }
}

@Composable
fun GameInfoPanel(
    gamesPlayed: Int,
    gamesWon: Int,
    winRate: String
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("总局数", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$gamesPlayed", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("胜局", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$gamesWon", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("胜率", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(winRate, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
