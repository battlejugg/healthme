package com.example.healthme.guandan

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import org.json.JSONArray
import org.json.JSONObject
import io.socket.client.Socket
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 多人游戏房间选择界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiplayerRoomScreen(
    navController: NavController,
    serverUserId: String,
    token: String,
    username: String,
    wsManager: GuandanWebSocketManager
) {
    var rooms by remember { mutableStateOf<List<MultiplayerRoom>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var currentRoom by remember { mutableStateOf<MultiplayerRoom?>(null) }
    val gson = remember { Gson() }
    
    // 使用 mutableStateOf 存储连接状态
    var isConnected by remember { mutableStateOf(false) }
    var showRoomLostDialog by remember { mutableStateOf(false) }

    // 连接WebSocket
    LaunchedEffect(Unit) {
        Log.d("MultiplayerRoom", "开始连接WebSocket服务器")
        wsManager.connect(token, serverUserId, username) { success, error ->
            Log.d("MultiplayerRoom", "连接结果: success=$success, error=$error")
            isConnected = success
            if (!success) {
                errorMessage = "连接服务器失败: $error"
            }
        }
    }

    // 大厅停留态掉线自动重连：在房间/对局中由管理器重连逻辑负责，此处只兜底大厅；
    // 同时覆盖首次连接失败的自动重试
    var lobbyReconnecting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(3000)
            // 让大厅连接状态展示跟随真实连接状态
            isConnected = wsManager.isConnected
            if (!wsManager.isConnected && currentRoom == null && !lobbyReconnecting) {
                Log.i("MultiplayerRoom", "大厅停留态检测到掉线，自动重连")
                lobbyReconnecting = true
                wsManager.connect(token, serverUserId, username) { success, error ->
                    lobbyReconnecting = false
                    isConnected = success
                    if (success) {
                        wsManager.getRooms()
                    } else {
                        errorMessage = "连接服务器失败: $error"
                    }
                }
            }
        }
    }

    // 设置事件监听
    LaunchedEffect(isConnected) {
        if (!isConnected) return@LaunchedEffect

        // 房间列表 - 服务端直接发送数组
        wsManager.on("room_list") { data ->
            Log.d("MultiplayerRoom", "收到房间列表: $data")
            try {
                val jsonString = when (data) {
                    is JSONArray -> data.toString()
                    is String -> data
                    else -> data?.toString() ?: "[]"
                }
                val type = object : TypeToken<List<MultiplayerRoom>>() {}.type
                rooms = gson.fromJson(jsonString, type) ?: emptyList()
            } catch (e: Exception) {
                Log.e("MultiplayerRoom", "解析房间列表失败", e)
            }
        }

        // 房间创建成功 - 服务端直接发送房间对象
        wsManager.on("room_created") { data ->
            Log.d("MultiplayerRoom", "房间创建成功: $data")
            try {
                val jsonString = when (data) {
                    is JSONObject -> data.toString()
                    is String -> data
                    else -> data?.toString() ?: "{}"
                }
                val room = gson.fromJson(jsonString, MultiplayerRoom::class.java)
                currentRoom = room
            } catch (e: Exception) {
                Log.e("MultiplayerRoom", "解析房间数据失败", e)
            }
        }

        // 加入房间成功
        wsManager.on("joined_room") { data ->
            Log.d("MultiplayerRoom", "加入房间成功: $data")
            try {
                val jsonString = when (data) {
                    is JSONObject -> data.toString()
                    is String -> data
                    else -> data?.toString() ?: "{}"
                }
                val room = gson.fromJson(jsonString, MultiplayerRoom::class.java)
                currentRoom = room
            } catch (e: Exception) {
                Log.e("MultiplayerRoom", "解析房间数据失败", e)
            }
        }

        // 房间更新
        wsManager.on("room_update") { data ->
            Log.d("MultiplayerRoom", "房间更新: $data")
            try {
                val jsonString = when (data) {
                    is JSONObject -> data.toString()
                    is String -> data
                    else -> data?.toString() ?: "{}"
                }
                val room = gson.fromJson(jsonString, MultiplayerRoom::class.java)
                currentRoom = room
            } catch (e: Exception) {
                Log.e("MultiplayerRoom", "解析房间数据失败", e)
            }
        }

        // 游戏开始
        wsManager.on("game_started") { data ->
            Log.d("MultiplayerRoom", "游戏开始: $data")
            // 跳转到游戏界面
            try {
                val jsonString = when (data) {
                    is JSONObject -> data.toString()
                    is String -> data
                    else -> data?.toString() ?: "{}"
                }
                val room = gson.fromJson(jsonString, MultiplayerRoom::class.java)
                // 路径参数不能为空段（如未登录时 token 为空串），用占位符 "-" 代替；
                // socket.io 回调在轮询线程，navigate 必须切回主线程
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    // 断开房间页连接，避免僵尸管理器在对局页后台重连抢回座位
                    wsManager.disconnect()
                    navController.navigate("guandan_multiplayer_game/${android.net.Uri.encode(serverUserId.ifBlank { "-" })}/${android.net.Uri.encode(token.ifBlank { "-" })}/${android.net.Uri.encode(username.ifBlank { "-" })}/${room?.id ?: "-"}")
                }
            } catch (e: Exception) {
                Log.e("MultiplayerRoom", "跳转游戏界面失败", e)
            }
        }

        // 错误
        wsManager.on("error") { data ->
            Log.d("MultiplayerRoom", "错误: $data")
            try {
                val json = data as? JsonObject
                errorMessage = json?.get("message")?.asString ?: "未知错误"
            } catch (e: Exception) {
                errorMessage = data.toString()
            }
        }

        // 重连失败（如 socketio 进程重启致房间丢失）：明确提示并引导返回房间列表，
        // 避免房间页静默停留在过期名单上无限等待
        wsManager.onReconnectFailed = {
            Log.d("MultiplayerRoom", "重连失败：房间已失效")
            if (currentRoom != null) showRoomLostDialog = true
        }

        // 获取房间列表
        delay(500)
        wsManager.getRooms()
    }

    // 如果已进入房间，显示房间等待界面
    if (currentRoom != null) {
        if (showRoomLostDialog) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("房间已失效") },
                text = { Text("服务器可能已重启，房间不存在。请返回房间列表重新创建或加入房间。") },
                confirmButton = {
                    Button(onClick = {
                        showRoomLostDialog = false
                        currentRoom = null
                        try { wsManager.leaveRoom() } catch (e: Exception) {
                            Log.e("MultiplayerRoom", "leaveRoom 异常: ${e.message}")
                        }
                        wsManager.getRooms()
                    }) {
                        Text("返回房间列表")
                    }
                }
            )
        }
        MultiplayerRoomWaitScreen(
            navController = navController,
            serverUserId = serverUserId,
            wsManager = wsManager,
            room = currentRoom!!,
            onLeaveRoom = {
                currentRoom = null
                wsManager.getRooms()
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("多人掼蛋") },
                navigationIcon = {
                    IconButton(onClick = {
                        wsManager.disconnect()
                        navController.popBackStack()
                    }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        isRefreshing = true
                        wsManager.getRooms()
                        isRefreshing = false
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            // 连接状态
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isConnected) "已连接" else "连接中...",
                    fontSize = 14.sp,
                    color = if (isConnected) Color(0xFF4CAF50) else Color.Gray
                )
                Text(
                    "玩家: $username",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))

            // 创建房间按钮
            Button(
                onClick = {
                    if (isConnected) {
                        wsManager.createRoom()
                    } else {
                        errorMessage = "请先连接服务器"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = isConnected,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("创建房间")
            }

            Spacer(Modifier.height(16.dp))

            // 房间列表标题
            Text(
                "可用房间 (${rooms.size})",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // 房间列表
            if (rooms.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "暂无可用房间\n点击「创建房间」开始游戏",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(rooms) { room ->
                        RoomCard(
                            room = room,
                            onClick = {
                                if (isConnected) {
                                    wsManager.joinRoom(room.id)
                                }
                            }
                        )
                    }
                }
            }

            // 错误提示
            if (errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    errorMessage!!,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/**
 * 房间卡片
 */
@Composable
fun RoomCard(
    room: MultiplayerRoom,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (room.status == "waiting")
                MaterialTheme.colorScheme.surfaceVariant
            else
                MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 房间信息
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "房间号: ${room.id.take(8)}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "玩家: ${room.playerCount}/${room.maxPlayers}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 状态标签
            Box(
                modifier = Modifier
                    .border(
                        1.dp,
                        if (room.status == "waiting") Color(0xFF4CAF50) else Color.Gray,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (room.status == "waiting") "等待中" else "游戏中",
                    fontSize = 12.sp,
                    color = if (room.status == "waiting") Color(0xFF4CAF50) else Color.Gray
                )
            }
        }
    }
}

/**
 * 多人游戏房间等待界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiplayerRoomWaitScreen(
    navController: NavController,
    serverUserId: String,
    wsManager: GuandanWebSocketManager,
    room: MultiplayerRoom,
    onLeaveRoom: () -> Unit
) {
    var currentRoom by remember { mutableStateOf(room) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val gson = remember { Gson() }

    // 设置事件监听
    LaunchedEffect(Unit) {
        wsManager.on("room_update") { data ->
            Log.d("RoomWait", "房间更新: $data")
            try {
                // socket.io 客户端传入的是 org.json.JSONObject（非 gson 类型），
                // 统一走 toString() 转 JSON 字符串再解析
                val jsonStr = when (data) {
                    is String -> data
                    null -> return@on
                    else -> data.toString()
                }
                val updatedRoom = gson.fromJson(jsonStr, MultiplayerRoom::class.java)
                currentRoom = updatedRoom
            } catch (e: Exception) {
                Log.e("RoomWait", "解析房间数据失败", e)
            }
        }

        wsManager.on("game_started") { data ->
            Log.d("RoomWait", "游戏开始: $data")
            try {
                val jsonStr = when (data) {
                    is String -> data
                    null -> return@on
                    else -> data.toString()
                }
                val updatedRoom = gson.fromJson(jsonStr, MultiplayerRoom::class.java)
                // 昵称/token 可能含 % ? # / 等字符，路由参数必须编码否则导航崩溃；
                // 空段（如未登录时 token 为空串）会导致路由匹配失败，用占位符 "-" 代替；
                // socket.io 回调在轮询线程，navigate 必须切回主线程
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    // 断开房间页连接，避免僵尸管理器在对局页后台重连抢回座位
                    wsManager.disconnect()
                    navController.navigate(
                        "guandan_multiplayer_game/${android.net.Uri.encode(serverUserId.ifBlank { "-" })}/${android.net.Uri.encode((wsManager.authToken ?: "").ifBlank { "-" })}/${android.net.Uri.encode((wsManager.currentUsername ?: "").ifBlank { "-" })}/${updatedRoom?.id ?: "-"}"
                    )
                }
            } catch (e: Exception) {
                Log.e("RoomWait", "跳转游戏界面失败", e)
            }
        }

        wsManager.on("error") { data ->
            try {
                val jsonStr = when (data) {
                    is String -> data
                    null -> return@on
                    else -> data.toString()
                }
                val json = com.google.gson.JsonParser.parseString(jsonStr).asJsonObject
                errorMessage = json?.get("message")?.asString ?: "未知错误"
            } catch (e: Exception) {
                errorMessage = data.toString()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("房间: ${room.id.take(8)}") },
                navigationIcon = {
                    IconButton(onClick = {
                        wsManager.leaveRoom()
                        onLeaveRoom()
                    }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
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
            // 房间状态
            Text(
                if (currentRoom.status == "waiting") "等待玩家加入..." else "游戏进行中",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // 玩家位置展示
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 上方玩家
                PlayerSlot(
                    player = currentRoom.players.find { it.position == "top" },
                    position = "上家"
                )

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // 左方玩家
                    PlayerSlot(
                        player = currentRoom.players.find { it.position == "left" },
                        position = "左家"
                    )

                    // 右方玩家
                    PlayerSlot(
                        player = currentRoom.players.find { it.position == "right" },
                        position = "右家"
                    )
                }

                Spacer(Modifier.height(16.dp))

                // 自己
                PlayerSlot(
                    player = currentRoom.players.find { it.position == "self" },
                    position = "我",
                    isSelf = true
                )
            }

            Spacer(Modifier.weight(1f))

            // 准备按钮
            val myPlayer = currentRoom.players.find { it.position == "self" }
            val allReady = currentRoom.players.all { it.ready } && currentRoom.players.size >= 2
            Button(
                onClick = {
                    wsManager.toggleReady()
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = currentRoom.status == "waiting",
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (myPlayer?.ready == true)
                        Color(0xFF4CAF50)
                    else
                        MaterialTheme.colorScheme.primary
                )
            ) {
                Text(if (myPlayer?.ready == true) "已准备 (点击取消)" else "准备")
            }

            if (allReady) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "所有玩家已准备，等待房主开始游戏",
                    fontSize = 12.sp,
                    color = Color(0xFF4CAF50)
                )
            }

            // 错误提示
            if (errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    errorMessage!!,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/**
 * 玩家位置槽位
 */
@Composable
fun PlayerSlot(
    player: RoomPlayer?,
    position: String,
    isSelf: Boolean = false
) {
    Box(
        modifier = Modifier
            .width(100.dp)
            .height(80.dp)
            .border(
                2.dp,
                if (player != null) {
                    if (player.ready) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary
                } else {
                    Color.Gray
                },
                RoundedCornerShape(8.dp)
            )
            .background(
                if (player != null) {
                    if (isSelf) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                } else {
                    Color(0xFFE0E0E0)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(position, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (player != null) {
                Text(player.nickname, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (player.ready) {
                    Text("✓", fontSize = 16.sp, color = Color(0xFF4CAF50))
                }
            } else {
                Text("空位", fontSize = 12.sp, color = Color.Gray)
            }
        }
    }
}
