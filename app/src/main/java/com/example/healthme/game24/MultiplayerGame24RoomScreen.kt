package com.example.healthme.game24

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Game24RoomScreen(
    userId: String,
    onBack: () -> Unit,
    onGameStart: (String) -> Unit,
    wsManager: Game24WebSocketManager
) {
    val isConnected by wsManager.isConnected.collectAsState()
    val roomState by wsManager.roomState.collectAsState()

    var roomName by remember { mutableStateOf("24分游戏房间") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createdRoomId by remember { mutableStateOf<String?>(null) }
    var showRoomIdDialog by remember { mutableStateOf(false) }
    var joinRoomId by remember { mutableStateOf("") }
    var showJoinDialog by remember { mutableStateOf(false) }
    var shouldStartGame by remember { mutableStateOf(false) }
    var showRoomLostDialog by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        wsManager.connect(userId, "玩家$userId")
    }

    DisposableEffect(Unit) {
        onDispose {
            wsManager.disconnect()
        }
    }

    LaunchedEffect(Unit) {
        Log.d("Game24Room", "设置事件监听器")
        wsManager.onRoomCreated = { roomId ->
            Log.d("Game24Room", "onRoomCreated 回调触发, roomId: $roomId")
            createdRoomId = roomId
            showRoomIdDialog = true
            // 创建成功后自动加入
            wsManager.joinRoom(roomId)
        }
        wsManager.onJoinedRoom = { state ->
            Log.d("Game24Room", "onJoinedRoom 回调触发, state: $state")
            // 中途加入进行中的对局：直接进对局页（对局页会发 reconnect_game 接管座位）
            if (state.isStarted) {
                shouldStartGame = true
            }
        }
        wsManager.onRoomUpdate = { state ->
            Log.d("Game24Room", "onRoomUpdate 回调触发, isStarted: ${state.isStarted}")
            if (state.isStarted) {
                shouldStartGame = true
            }
        }
        wsManager.onGameStarted = { gameState ->
            Log.d("Game24Room", "onGameStarted 回调触发")
            shouldStartGame = true
        }
        // 断线重连成功后主动发 reconnect_game 探活：
        // 房间仍在 → reconnected + room_update 刷新名单；
        // 房间已失效（如 socketio 进程重启）→ reconnect_failed → 明确提示，避免房主无限等待
        wsManager.onConnectionSuccess = {
            val rid = wsManager.roomState.value?.roomId
            if (!rid.isNullOrBlank()) {
                Log.d("Game24Room", "重连成功，reconnect_game 探活: $rid")
                wsManager.reconnectGame(rid)
            } else {
                // 大厅停留态重连成功：刷新房间列表
                wsManager.getRooms()
            }
        }
        wsManager.onReconnectFailed = {
            Log.d("Game24Room", "重连失败：房间已失效")
            showRoomLostDialog = true
        }
    }

    LaunchedEffect(shouldStartGame) {
        if (shouldStartGame) {
            val roomId = roomState?.roomId ?: ""
            // 对齐掼蛋：先断开房间页连接，避免僵尸 manager 重连抢回座位；
            // 对局页的新连接通过 reconnect_game 接管座位
            wsManager.disconnect()
            Log.d("Game24Room", "shouldStartGame=true, roomId=$roomId, 调用 onGameStart")
            onGameStart(roomId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("24分游戏 - 房间") },
                navigationIcon = {
                    IconButton(onClick = {
                        Log.d("Game24Room", "========== 点击返回按钮 ==========")
                        try {
                            Log.d("Game24Room", "尝试 leaveRoom")
                            wsManager.leaveRoom()
                            Log.d("Game24Room", "leaveRoom 成功")
                        } catch (e: Exception) {
                            Log.e("Game24Room", "leaveRoom 异常: ${e.message}", e)
                        }
                        Log.d("Game24Room", "即将调用 onBack")
                        onBack()
                        Log.d("Game24Room", "onBack 已调用")
                    }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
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
            ConnectionStatus(isConnected)

            Spacer(modifier = Modifier.height(24.dp))

            // 操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { wsManager.getRooms() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("刷新房间")
                }
                Button(
                    onClick = {
                        Log.d("Game24Room", "========== 点击创建房间按钮 ==========")
                        showCreateDialog = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("创建房间")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = { showJoinDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("加入房间")
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 房间列表或当前房间
            if (roomState != null) {
                CurrentRoomInfo(roomState!!, wsManager, userId)
            } else {
                Text("点击刷新房间或创建新房间", color = Color.Gray)
            }
        }

        // 创建房间对话框
        if (showCreateDialog) {
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                title = { Text("创建房间") },
                text = {
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("房间名称") }
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        wsManager.createRoom(roomName)
                        showCreateDialog = false
                    }) {
                        Text("创建")
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { showCreateDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }

        // 房间ID显示对话框
        if (showRoomIdDialog) {
            AlertDialog(
                onDismissRequest = { showRoomIdDialog = false },
                title = { Text("房间创建成功") },
                text = {
                    Column {
                        Text("房间ID: ${createdRoomId ?: "未知"}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("请将此ID分享给好友，让他们加入房间", fontSize = 14.sp, color = Color.Gray)
                    }
                },
                confirmButton = {
                    Button(onClick = { showRoomIdDialog = false }) {
                        Text("确定")
                    }
                }
            )
        }

        // 加入房间对话框
        if (showJoinDialog) {
            AlertDialog(
                onDismissRequest = { showJoinDialog = false },
                title = { Text("加入房间") },
                text = {
                    OutlinedTextField(
                        value = joinRoomId,
                        onValueChange = { joinRoomId = it },
                        label = { Text("房间ID") }
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        if (joinRoomId.isNotBlank()) {
                            wsManager.joinRoom(joinRoomId.trim())
                            showJoinDialog = false
                        }
                    }) {
                        Text("加入")
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { showJoinDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }

        // 房间失效提示（重连后服务端已无此房间，如 socketio 进程重启）
        if (showRoomLostDialog) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("房间已失效") },
                text = { Text("服务器可能已重启，房间不存在。请返回大厅重新创建或加入房间。") },
                confirmButton = {
                    Button(onClick = {
                        try { wsManager.leaveRoom() } catch (e: Exception) {
                            Log.e("Game24Room", "leaveRoom 异常: ${e.message}")
                        }
                        onBack()
                    }) {
                        Text("返回大厅")
                    }
                }
            )
        }
    }
}

@Composable
fun ConnectionStatus(isConnected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(
                    color = if (isConnected) Color(0xFF4CAF50) else Color.Red,
                    shape = CircleShape
                )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isConnected) "已连接" else "未连接",
            color = if (isConnected) Color(0xFF4CAF50) else Color.Red
        )
    }
}

@Composable
fun CurrentRoomInfo(roomState: Game24RoomState, wsManager: Game24WebSocketManager, currentUserId: String) {
    val myPlayer = roomState.players.find { it.userId == currentUserId || it.username == "玩家$currentUserId" }
    val isMyReady = myPlayer?.isReady ?: false

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("房间: ${roomState.roomName}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("房间ID: ${roomState.roomId}", fontSize = 14.sp, color = Color.Gray)

        Spacer(modifier = Modifier.height(16.dp))

        Text("玩家列表:", fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(8.dp))

        roomState.players.forEach { player ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    if (player.isHost) {
                        Text("房主 ", color = Color(0xFFFF9800), fontSize = 12.sp)
                    }
                    Text(player.username, fontSize = 16.sp)
                    if (player.userId == currentUserId || player.username == "玩家$currentUserId") {
                        Text(" (我)", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                    }
                }
                Row {
                    if (player.isReady) {
                        Text("已准备", color = Color(0xFF4CAF50), fontSize = 14.sp)
                    } else {
                        Text("未准备", color = Color.Gray, fontSize = 14.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                Log.d("Game24Room", "点击准备按钮, 当前状态: $isMyReady")
                wsManager.toggleReady()
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMyReady) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary
            )
        ) {
            Text(if (isMyReady) "取消准备" else "准备", fontSize = 18.sp)
        }
    }
}
