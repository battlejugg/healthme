package com.example.healthme.game24

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.Log
import androidx.compose.ui.platform.LocalContext
import com.example.healthme.GameRecordManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiplayerGame24Screen(
    @Suppress("UNUSED_PARAMETER") userId: String,
    roomId: String = "",
    onBack: () -> Unit,
    wsManager: Game24WebSocketManager
) {
    val gameState by wsManager.gameState.collectAsState()

    var currentExpression by remember { mutableStateOf("") }
    var showResult by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<Game24Result?>(null) }
    
    // 倒计时相关状态
    var timeRemaining by remember { mutableStateOf(30) }
    var isTimerRunning by remember { mutableStateOf(false) }
    
    // 网络状态
    var networkLatency by remember { mutableStateOf(-1L) }
    var isReconnecting by remember { mutableStateOf(false) }
    var showReconnectDialog by remember { mutableStateOf(false) }
    var reconnectFailed by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val userIdInt = userId.toIntOrNull() ?: 0
    var gameRecordSaved by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        // 进入对局页（房间页已先断开旧连接）：连接成功后发 reconnect_game 接管座位
        if (roomId.isNotBlank()) {
            wsManager.onConnectionSuccess = {
                Log.d("Game24Multi", "连接成功，发送 reconnect_game 接管座位: $roomId")
                wsManager.reconnectGame(roomId)
            }
        }
        wsManager.connect(userId, "玩家$userId")
    }

    DisposableEffect(Unit) {
        onDispose {
            wsManager.disconnect()
        }
    }

    // 30秒倒计时 - 以服务器时间为准，本地仅做显示和超时兜底
    LaunchedEffect(gameState?.round) {
        if (gameState != null) {
            timeRemaining = 30
            isTimerRunning = true
            // 本地倒计时仅作为兜底，实际以服务器 timer_update 为准
            while (timeRemaining > 0 && isTimerRunning) {
                delay(1000)
                timeRemaining--
            }
            if (timeRemaining <= 0 && gameState != null) {
                // 超时自动提交空答案（兜底机制）
                wsManager.submitAnswer("")
                isTimerRunning = false
            }
        } else {
            isTimerRunning = false
        }
    }

    LaunchedEffect(Unit) {
        wsManager.onGameUpdate = { state ->
            // 游戏更新时重置倒计时
            timeRemaining = 30
            isTimerRunning = true
        }
        wsManager.onGameEnded = { result ->
            lastResult = result
            showResult = true
            isTimerRunning = false
            
            // 保存游戏记录
            if (!gameRecordSaved) {
                gameRecordSaved = true
                val isWin = result.rankings.firstOrNull()?.username == "玩家$userId"
                val score = result.rankings.find { it.username == "玩家$userId" }?.score ?: 0
                // 在协程中保存记录
                kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                    GameRecordManager.saveGameRecord(
                        context = context,
                        userId = userIdInt,
                        gameType = "game24",
                        gameMode = "multiplayer",
                        result = if (isWin) "win" else "lose",
                        score = score
                    )
                }
            }
        }
        
        // 网络延迟更新
        wsManager.onLatencyUpdate = { latency ->
            networkLatency = latency
        }
        
        // 连接丢失
        wsManager.onConnectionLost = {
            isReconnecting = true
            reconnectFailed = false
            showReconnectDialog = true
        }

        // 重连成功
        wsManager.onReconnectSuccess = {
            isReconnecting = false
            reconnectFailed = false
            showReconnectDialog = false
        }

        // 重连失败：对齐掼蛋——保留对话框并给出失败原因与出口，
        // 避免静默留在已失效（如服务端重启致房间丢失）的对局页
        wsManager.onReconnectFailed = {
            isReconnecting = false
            reconnectFailed = true
            showReconnectDialog = true
        }
        
        // 服务器倒计时同步（权威时间）
        wsManager.onTimerUpdate = { serverTime ->
            timeRemaining = serverTime
            isTimerRunning = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("24分游戏 - 联机对战") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    // 网络状态指示器
                    val networkColor = when {
                        isReconnecting -> Color.Gray
                        networkLatency < 0 -> Color.Gray
                        networkLatency < 100 -> Color(0xFF4CAF50)
                        networkLatency < 300 -> Color(0xFFFFC107)
                        else -> Color(0xFFF44336)
                    }
                    val networkText = when {
                        isReconnecting -> "重连中..."
                        networkLatency < 0 -> "检测中"
                        else -> "${networkLatency}ms"
                    }
                    Text(
                        networkText,
                        fontSize = 14.sp,
                        color = networkColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            )
        }
    ) { padding ->
        if (gameState == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            val state = gameState!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 回合和倒计时
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("回合: ${state.round}", fontSize = 16.sp)
                    val timerColor = if (timeRemaining <= 10) Color.Red else Color.Black
                    Text(
                        "剩余: ${timeRemaining}s",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = timerColor
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 分数排行
                Text("当前得分:", fontSize = 14.sp, color = Color.Gray)
                state.scores.entries.sortedByDescending { it.value }.forEach { (player, score) ->
                    Text("$player: $score", fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 卡片
                Text("请用以下4个数字计算出24:", fontSize = 16.sp)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    state.cards.forEach { card ->
                        Card24Item(card, Modifier.padding(8.dp))
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 表达式输入
                Text("你的表达式:", fontSize = 16.sp)
                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .border(2.dp, Color.Gray, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (currentExpression.isEmpty()) "点击按钮输入" else currentExpression,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 数字按钮
                LazyRow {
                    items(state.cards) { card ->
                        Button(
                            onClick = { currentExpression += card.value.toString() },
                            modifier = Modifier.padding(4.dp)
                        ) {
                            Text(card.display, fontSize = 18.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 运算符按钮
                Row {
                    listOf("+", "-", "×", "÷", "(", ")").forEach { op ->
                        Button(
                            onClick = { currentExpression += op },
                            modifier = Modifier.padding(4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))
                        ) {
                            Text(op, fontSize = 18.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 操作按钮
                Row {
                    Button(
                        onClick = { currentExpression = "" },
                        modifier = Modifier.padding(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Gray)
                    ) {
                        Text("清除")
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Button(
                        onClick = {
                            wsManager.submitAnswer(currentExpression)
                            currentExpression = ""
                        },
                        modifier = Modifier.padding(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                    ) {
                        Text("提交答案")
                    }
                }
            }
        }
    }

    // 游戏结束弹窗
    if (showResult && lastResult != null) {
        Game24ResultDialog(
            result = lastResult!!,
            onDismiss = onBack
        )
    }
    
    // 重连提示对话框
    if (showReconnectDialog) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x80000000)),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.padding(32.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (reconnectFailed) {
                        Text(
                            "重连失败",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "对局房间已失效（服务器可能已重启）或网络不可用，可重试或返回大厅",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = {
                                reconnectFailed = false
                                isReconnecting = true
                                wsManager.connect(userId, "玩家$userId")
                            }) {
                                Text("重试")
                            }
                            Button(onClick = onBack) {
                                Text("返回大厅")
                            }
                        }
                    } else {
                        Text(
                            "网络连接已断开",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "正在尝试重新连接...",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
fun Game24ResultDialog(result: Game24Result, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("游戏结束!", textAlign = TextAlign.Center) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                result.rankings.forEach { ranking ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("第${ranking.rank}名: ${ranking.username}")
                        Text("${ranking.score}分", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("返回")
            }
        }
    )
}
