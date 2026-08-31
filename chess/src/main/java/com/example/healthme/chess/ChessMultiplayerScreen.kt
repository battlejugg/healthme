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
fun ChessMultiplayerScreen(
    viewModel: ChessMultiplayerViewModel,
    userId: Int,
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
    val isConnected = viewModel.isConnected
    val isMyTurn = viewModel.isMyTurn
    val opponentName = viewModel.opponentName
    val waitingForOpponent = viewModel.waitingForOpponent
    val connectionError = viewModel.connectionError
    val drawRequestedByOpponent = viewModel.drawRequestedByOpponent

    var showResignDialog by remember { mutableStateOf(false) }

    // 进入界面即加入匹配房间
    LaunchedEffect(userId) {
        viewModel.joinRoom(playerId = "user-$userId")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("联网对战") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                actions = {
                    if (isConnected && !isGameOver) {
                        TextButton(onClick = { viewModel.requestDraw() }) {
                            Text("求和")
                        }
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
            // 连接状态
            ConnectionStatusBar(
                isConnected = isConnected,
                opponentName = opponentName,
                isMyTurn = isMyTurn,
                waitingForOpponent = waitingForOpponent
            )

            // 连接错误提示
            if (connectionError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = connectionError!!,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(16.dp))

            // 棋盘
            ChessBoardScreen(
                engine = engine,
                selectedPosition = selectedPosition,
                validMoves = validMoves,
                lastMove = moveHistory.lastOrNull(),
                isFlipped = viewModel.myColor == ChessPieceColor.BLACK,
                onPositionClick = { position ->
                    viewModel.selectPosition(position)
                }
            )

            Spacer(Modifier.height(16.dp))

            // 游戏信息
            if (isConnected) {
                GameStatusBar(
                    currentTurn = viewModel.currentTurnColor,
                    isInCheck = isInCheck,
                    playerColor = viewModel.myColor
                )
            }
        }
    }

    // 游戏结束对话框
    if (showGameOverDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("游戏结束") },
            text = { Text(gameResultMessage) },
            confirmButton = {
                TextButton(onClick = onBack) {
                    Text("返回")
                }
            }
        )
    }

    // 对手请求和棋对话框
    if (drawRequestedByOpponent) {
        AlertDialog(
            onDismissRequest = { viewModel.respondDraw(false) },
            title = { Text("和棋请求") },
            text = { Text("对手请求和棋，是否接受？") },
            confirmButton = {
                TextButton(onClick = { viewModel.respondDraw(true) }) {
                    Text("接受")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.respondDraw(false) }) {
                    Text("拒绝")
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
fun ConnectionStatusBar(
    isConnected: Boolean,
    opponentName: String,
    isMyTurn: Boolean,
    waitingForOpponent: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isConnected) {
                if (isMyTurn) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isConnected) {
                Text(
                    text = "未连接",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            } else if (waitingForOpponent) {
                Text(
                    text = "等待对手加入...",
                    fontSize = 16.sp
                )
            } else {
                Column {
                    Text(
                        text = "对手: $opponentName",
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (isMyTurn) "你的回合" else "对手回合",
                        fontSize = 12.sp,
                        color = if (isMyTurn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
