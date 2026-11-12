package com.example.healthme.guandan

import android.util.Log

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.navigation.NavController
import androidx.compose.ui.platform.LocalContext
import com.example.healthme.GameRecordManager
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 多人联机掼蛋游戏界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiplayerGameScreen(
    navController: NavController,
    serverUserId: String,
    username: String,
    wsManager: GuandanWebSocketManager,
    roomId: String = ""
) {
    var gameState by remember { mutableStateOf<MultiplayerGameState?>(null) }
    var message by remember { mutableStateOf("等待游戏开始...") }
    var selectedCards by remember { mutableStateOf<List<Card>>(emptyList()) }
    var isMyTurn by remember { mutableStateOf(false) }
    
    // 倒计时相关状态
    var timeRemaining by remember { mutableStateOf(30) }
    var isTimerRunning by remember { mutableStateOf(false) }
    
    // 网络状态
    var networkLatency by remember { mutableStateOf(-1L) }
    var isReconnecting by remember { mutableStateOf(false) }
    var showReconnectDialog by remember { mutableStateOf(false) }
    var reconnectFailed by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    // 对局结束结算信息（null 表示未结束）
    var gameOverText by remember { mutableStateOf<String?>(null) }
    
    // 聊天相关状态
    var showChat by remember { mutableStateOf(false) }
    var chatMessages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var chatInput by remember { mutableStateOf("") }
    val gson = remember { Gson() }
    val context = LocalContext.current
    var gameRecordSaved by remember { mutableStateOf(false) }

    // 30秒倒计时 - 以服务器时间为准，本地仅做显示和超时兜底
    LaunchedEffect(isMyTurn, gameState?.status) {
        if (isMyTurn && gameState?.status == "playing") {
            timeRemaining = 30
            isTimerRunning = true
            // 本地倒计时仅作为兜底，实际以服务器 timer_update 为准
            while (timeRemaining > 0 && isTimerRunning) {
                delay(1000)
                timeRemaining--
            }
            if (timeRemaining <= 0 && isMyTurn) {
                // 超时自动不出（兜底机制）
                wsManager.passTurn()
                message = "出牌超时，自动不出"
                selectedCards = emptyList()
                isTimerRunning = false
            }
        } else {
            isTimerRunning = false
        }
    }

    // 重置倒计时（当对手出牌后轮到自己时）
    LaunchedEffect(gameState?.lastPlay, gameState?.currentPlayer) {
        if (isMyTurn && gameState?.status == "playing") {
            timeRemaining = 30
            isTimerRunning = true
        }
    }

    // 设置事件监听
    LaunchedEffect(Unit) {
        // 解析服务端对局状态（含自己真实手牌、对手张数、当前回合、桌面牌）
        fun parseState(data: Any?): MultiplayerGameState? {
            val jsonStr = when (data) {
                is org.json.JSONObject -> data.toString()
                is String -> data
                null -> return null
                else -> data.toString()
            }
            return try {
                gson.fromJson(jsonStr, MultiplayerGameState::class.java)
            } catch (e: Exception) {
                Log.e("MultiplayerGame", "解析对局状态失败", e)
                null
            }
        }

        // 游戏开始（等待页跳转过来时可能已错过 game_started，靠 game_update 兜底）
        wsManager.on("game_started") { data ->
            message = "游戏开始！"
            parseState(data)?.let { gameState = it }
        }

        // 对局状态更新（服务端权威：手牌/回合/桌面）
        wsManager.on("game_update") { data ->
            parseState(data)?.let { newState ->
                gameState = newState
                isMyTurn = newState.currentPlayer == "self" && newState.status == "playing"
            }
        }

        // 出牌
        wsManager.on("cards_played") { data ->
            try {
                val jsonStr = when (data) {
                    is org.json.JSONObject -> data.toString()
                    is String -> data
                    else -> null
                }
                if (jsonStr != null) {
                    val obj = org.json.JSONObject(jsonStr)
                    val nickname = obj.optString("nickname", "对手")
                    message = "$nickname 出牌"
                }
            } catch (e: Exception) {
                message = "对手出牌了"
            }
        }

        // 不出
        wsManager.on("player_passed") { data ->
            try {
                val jsonStr = when (data) {
                    is org.json.JSONObject -> data.toString()
                    is String -> data
                    else -> null
                }
                if (jsonStr != null) {
                    val obj = org.json.JSONObject(jsonStr)
                    val nickname = obj.optString("nickname", "对手")
                    message = "$nickname 不出"
                }
            } catch (e: Exception) {
                message = "对手不出"
            }
        }

        // 游戏结束
        wsManager.on("game_over") { data ->
            // 结算到达时关闭可能残留的重连弹窗，展示结果
            showReconnectDialog = false
            isReconnecting = false
            try {
                val jsonStr = when (data) {
                    is org.json.JSONObject -> data.toString()
                    is String -> data
                    else -> null
                }
                val winner = if (jsonStr != null) {
                    val obj = org.json.JSONObject(jsonStr)
                    obj.optString("winner", "")
                } else ""
                gameOverText = when (winner) {
                    "self" -> "头游！本家第一个出完牌"
                    "team" -> "队友获胜，本家队伍胜利"
                    "" -> "对局结束"
                    else -> "对手（$winner）获胜"
                }
            } catch (e: Exception) {
                gameOverText = "对局结束"
            }
            if (!gameRecordSaved) {
                gameRecordSaved = true
                // 解析游戏结果
                kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                    try {
                        val jsonStr = when (data) {
                            is org.json.JSONObject -> data.toString()
                            is String -> data
                            else -> null
                        }
                        val result = if (jsonStr != null) {
                            val obj = org.json.JSONObject(jsonStr)
                            obj.optString("winner", "")
                        } else ""
                        val isWin = result == "self" || result == "team"
                        GameRecordManager.saveGameRecord(
                            context = context,
                            userId = serverUserId.toIntOrNull() ?: 0,
                            gameType = "guandan",
                            gameMode = "multiplayer",
                            result = if (isWin) "win" else "lose",
                            score = 0
                        )
                    } catch (e: Exception) {
                        // 如果解析失败，默认保存为失败
                        GameRecordManager.saveGameRecord(
                            context = context,
                            userId = serverUserId.toIntOrNull() ?: 0,
                            gameType = "guandan",
                            gameMode = "multiplayer",
                            result = "lose",
                            score = 0
                        )
                    }
                }
            }
            message = "游戏结束！"
        }

        // 错误
        wsManager.on("error") { _ ->
            // 处理错误
        }
        
        // 聊天消息
        wsManager.on("chat_message") { data ->
            try {
                val jsonStr = when (data) {
                    is org.json.JSONObject -> data.toString()
                    is String -> data
                    else -> null
                }
                if (jsonStr != null) {
                    val chatMsg = gson.fromJson(jsonStr, ChatMessage::class.java)
                    chatMessages = chatMessages + chatMsg
                }
            } catch (e: Exception) {
                // 忽略解析错误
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
            message = "网络连接已断开，正在尝试重连..."
        }
        
        // 重连成功
        wsManager.onReconnectSuccess = {
            isReconnecting = false
            reconnectFailed = false
            showReconnectDialog = false
            message = "网络连接已恢复"
        }
        
        // 重连失败（自动重连次数达上限）——保持对话框并暴露手动重试入口
        wsManager.onReconnectFailed = {
            isReconnecting = false
            reconnectFailed = true
            showReconnectDialog = true
            message = "重连失败，请检查网络后重试"
        }
        
        // 服务器倒计时同步（权威时间）
        wsManager.onTimerUpdate = { serverTime ->
            // 直接用服务器时间覆盖本地倒计时
            timeRemaining = serverTime
            isTimerRunning = true
        }
        
        // 其他玩家掉线
        wsManager.onPlayerDisconnected = { position, nickname ->
            message = "$nickname 已断开连接"
        }

        // 标记对局上下文：掉线后本管理器才会触发自动重连（指数退避）
        if (roomId.isNotBlank() && roomId != "-") {
            wsManager.setGameContext(roomId, inGame = true)
        }

        // 建立连接：用与房间页相同的 serverUserId，服务端会按 userId 把新连接接管回原座位，
        // 并推送 game_update（含自己的真实手牌），从而渲染对局
        if (!wsManager.isConnected) {
            wsManager.connect("", serverUserId, username) { ok, err ->
                if (!ok) message = "连接服务器失败: $err"
            }
        }
    }

    // 离开对局页时彻底断开本管理器，避免僵尸连接后台重连抢回座位
    DisposableEffect(Unit) {
        onDispose {
            wsManager.disconnect()
        }
    }

    // 系统返回键：结算后直接退出对局页；对局中先弹确认，避免误触直接掉线；确认框打开时返回键关闭确认框
    androidx.activity.compose.BackHandler {
        if (gameOverText != null) {
            navController.popBackStack()
        } else {
            showExitConfirm = !showExitConfirm
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("蛋游戏 - 多人模式") },
                navigationIcon = {
                    IconButton(onClick = { showExitConfirm = true }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                actions = {
                    // 聊天按钮
                    IconButton(onClick = { showChat = !showChat }) {
                        Text(if (showChat) "✕" else "💬", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 游戏信息栏
            GameInfoBar(gameState, timeRemaining, isMyTurn, networkLatency, isReconnecting)

            Spacer(Modifier.height(8.dp))

            // 上方对手
            OpponentHand(gameState, "top")

            Spacer(Modifier.height(8.dp))

            // 中间区域
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左方对手
                OpponentHand(gameState, "left")

                // 出牌区域
                PlayArea(gameState, selectedCards)

                // 右方对手
                OpponentHand(gameState, "right")
            }

            Spacer(Modifier.height(8.dp))

            // 我的手牌
            SelfHand(gameState, selectedCards) { card ->
                if (selectedCards.contains(card)) {
                    selectedCards = selectedCards - card
                } else {
                    selectedCards = selectedCards + card
                }
            }

            Spacer(Modifier.height(8.dp))

            // 操作按钮
            ActionButtons(
                isMyTurn = isMyTurn,
                selectedCards = selectedCards,
                onPlay = {
                    wsManager.playCards(selectedCards)
                    selectedCards = emptyList()
                },
                onPass = {
                    wsManager.passTurn()
                }
            )

            // 消息提示
            if (message.isNotEmpty()) {
                Text(
                    text = message,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        
        // 聊天面板
        if (showChat) {
            ChatPanel(
                messages = chatMessages,
                inputText = chatInput,
                onInputChange = { chatInput = it },
                onSend = {
                    if (chatInput.isNotBlank()) {
                        wsManager.sendChatMessage(chatInput)
                        chatInput = ""
                    }
                },
                onClose = { showChat = false }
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
                        Text(
                            if (reconnectFailed) "网络连接已断开" else "正在重新连接...",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (reconnectFailed) "自动重连已停止，请检查网络后手动重试"
                            else "正在尝试重新连接...",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        if (reconnectFailed) {
                            Button(
                                onClick = {
                                    reconnectFailed = false
                                    isReconnecting = true
                                    wsManager.manualReconnect()
                                }
                            ) {
                                Text("重新连接")
                            }
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = {
                                showReconnectDialog = false
                                wsManager.leaveRoom()
                                navController.popBackStack()
                            }) {
                                Text("退出房间", color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }

        // 对局结算对话框
        gameOverText?.let { resultText ->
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
                        Text(
                            "对局结束",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            resultText,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = {
                            wsManager.leaveRoom()
                            navController.popBackStack()
                        }) {
                            Text("返回房间")
                        }
                    }
                }
            }
        }

        // 退出对局确认对话框
        if (showExitConfirm) {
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
                        Text(
                            "退出对局？",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "退出后将离开房间，座位由系统托管代打，确定退出吗？",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { showExitConfirm = false }) {
                                Text("继续游戏")
                            }
                            Button(
                                onClick = {
                                    showExitConfirm = false
                                    wsManager.leaveRoom()
                                    navController.popBackStack()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Text("退出对局")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 游戏信息栏
 */
@Composable
fun GameInfoBar(
    gameState: MultiplayerGameState?,
    timeRemaining: Int,
    isMyTurn: Boolean,
    networkLatency: Long = -1L,
    isReconnecting: Boolean = false
) {
    val timerColor = if (isMyTurn) {
        if (timeRemaining <= 10) Color.Red else Color(0xFF4CAF50)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    
    // 网络状态颜色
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
    
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "级牌: ${gameState?.levelRank ?: 2}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "回合: ${gameState?.round ?: 1}",
                fontSize = 14.sp
            )
            Text(
                "当前: ${gameState?.currentPlayer ?: "等待"}",
                fontSize = 14.sp
            )
            if (isMyTurn) {
                Text(
                    "倒计时: ${timeRemaining}s",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = timerColor
                )
            }
            // 网络状态指示器
            Text(
                networkText,
                fontSize = 14.sp,
                color = networkColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * 对手手牌
 */
@Composable
fun OpponentHand(gameState: MultiplayerGameState?, position: String) {
    val hand = gameState?.hands?.get(position) ?: emptyList()
    val count = hand.size

    Column(
        modifier = Modifier
            .width(80.dp)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            when (position) {
                "top" -> "上家"
                "left" -> "左家"
                "right" -> "右家"
                else -> position
            },
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(70.dp)
                .background(Color(0xFF4A6FA5), RoundedCornerShape(4.dp))
                .border(1.dp, Color.White, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("${count}张", fontSize = 12.sp, color = Color.White)
        }
    }
}

/**
 * 出牌区域
 */
@Composable
fun PlayArea(gameState: MultiplayerGameState?, selectedCards: List<Card>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (gameState?.lastPlay != null && gameState.lastPlayer != gameState.currentPlayer) {
                Text("上一手牌:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                // 显示上一手牌
                Text("牌型: ${gameState.lastPlay.size}张", fontSize = 14.sp)
            } else {
                Text(
                    if (gameState != null) "请出牌" else "等待开始",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedCards.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("已选:", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(selectedCards) { card ->
                        CardItem(card, isSelected = true, levelRank = Rank.TWO, onClick = {})
                    }
                }
            }
        }
    }
}

/**
 * 我的手牌
 */
@Composable
fun SelfHand(
    gameState: MultiplayerGameState?,
    selectedCards: List<Card>,
    onCardClick: (Card) -> Unit
) {
    val serverHand = gameState?.hands?.get("self") ?: emptyList()
    val hand = serverHand.map { it.toCard() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("我的手牌 (${hand.size}张)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy((-20).dp)
        ) {
            items(hand) { card ->
                val isSelected = selectedCards.contains(card)
                CardItem(
                    card = card,
                    isSelected = isSelected,
                    levelRank = Rank.fromValue(gameState?.levelRank ?: 2),
                    onClick = { onCardClick(card) }
                )
            }
        }
    }
}

/**
 * 卡牌显示
 */
@Composable
fun CardItem(
    card: Card,
    isSelected: Boolean,
    levelRank: Rank,
    onClick: () -> Unit
) {
    val bgColor = when {
        card.suit.isRed -> Color(0xFFFFEBEE)
        else -> Color.White
    }
    val textColor = when {
        card.suit.isRed -> Color(0xFFD32F2F)
        else -> Color.Black
    }
    val offsetY = if (isSelected) (-20).dp else 0.dp

    Box(
        modifier = Modifier
            .width(48.dp)
            .height(72.dp)
            .offset(y = offsetY)
            .background(bgColor, RoundedCornerShape(6.dp))
            .border(
                2.dp,
                if (isSelected) Color(0xFFFF9800) else Color(0xFFBDBDBD),
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = card.displayText(),
                fontSize = 14.sp,
                fontWeight = if (card.rank == levelRank) FontWeight.Bold else FontWeight.Normal,
                color = textColor
            )
            if (card.rank == levelRank) {
                Text("级", fontSize = 8.sp, color = Color(0xFFFF5722))
            }
        }
    }
}

/**
 * 操作按钮
 */
@Composable
fun ActionButtons(
    isMyTurn: Boolean,
    selectedCards: List<Card>,
    onPlay: () -> Unit,
    onPass: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Button(
            onClick = onPlay,
            enabled = isMyTurn && selectedCards.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMyTurn && selectedCards.isNotEmpty())
                    MaterialTheme.colorScheme.primary
                else Color.Gray
            )
        ) {
            Text("出牌")
        }

        Button(
            onClick = onPass,
            enabled = isMyTurn,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMyTurn)
                    MaterialTheme.colorScheme.secondary
                else Color.Gray
            )
        ) {
            Text("不出")
        }
    }
}

/**
 * 聊天面板
 */
@Composable
fun ChatPanel(
    messages: List<ChatMessage>,
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    
    // 当有新消息时滚动到底部
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.size - 1)
        }
    }
    
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.5f)
            .padding(8.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5))
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // 标题栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "聊天 (${messages.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    "✕",
                    fontSize = 18.sp,
                    color = Color.White,
                    modifier = Modifier.clickable { onClose() }
                )
            }
            
            // 消息列表
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
                state = listState
            ) {
                items(messages) { msg ->
                    ChatMessageItem(msg)
                    Spacer(Modifier.height(4.dp))
                }
            }
            
            // 输入框
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("输入消息...") },
                    maxLines = 2,
                    shape = RoundedCornerShape(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onSend,
                    enabled = inputText.isNotBlank(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("发送")
                }
            }
        }
    }
}

/**
 * 聊天消息项
 */
@Composable
fun ChatMessageItem(msg: ChatMessage) {
    val isSelf = msg.position == "self"
    
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isSelf) {
                Text(
                    msg.nickname,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(4.dp))
            }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelf)
                        Color(0xFFDCF8C6)
                    else
                        Color.White
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    msg.message,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (isSelf) {
                Spacer(Modifier.width(4.dp))
                Text(
                    "我",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
