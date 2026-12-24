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
    val opponentHosting = viewModel.opponentHosting
    val turnRemaining = viewModel.turnRemaining
    val hostingNotice = viewModel.hostingNotice

    var showResignDialog by remember { mutableStateOf(false) }

    // 进入界面即加入匹配房间
    // 象棋 WS 的 playerId 必须与后端凭证（ws-ticket 内的 userId）同源，
    // 否则服务端按"玩家身份与登录令牌不一致"拒绝连接；本地 Room id 与后端 id 不同源
    LaunchedEffect(userId) {
        val serverUserId = com.example.healthme.auth.TokenStore.getServerUserId()
        viewModel.joinRoom(playerId = "user-${if (serverUserId > 0) serverUserId else userId}")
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
                waitingForOpponent = waitingForOpponent,
                opponentHosting = opponentHosting,
                turnRemaining = if (isMyTurn && !isGameOver) turnRemaining else null
            )

            // 托管状态提示
            if (hostingNotice != null && isConnected && !isGameOver) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hostingNotice!!,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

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
    waitingForOpponent: Boolean,
    opponentHosting: Boolean = false,
    turnRemaining: Int? = null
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
                        text = if (opponentHosting) "对手: $opponentName · 托管中" else "对手: $opponentName",
                        fontSize = 14.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isMyTurn) "你的回合" else "对手回合",
                            fontSize = 12.sp,
                            color = if (isMyTurn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        // 回合托管倒计时（服务端权威，仅最后 10 秒推送）
                        if (turnRemaining != null && turnRemaining > 0) {
                            Text(
                                text = "${turnRemaining}s 后自动代走",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
