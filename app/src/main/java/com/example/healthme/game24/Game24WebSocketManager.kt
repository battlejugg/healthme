package com.example.healthme.game24

import android.util.Log
import com.example.healthme.ServerConfig
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 24分游戏 WebSocket 管理器
 * 负责与服务端进行实时通信
 */
class Game24WebSocketManager {
    companion object {
        private const val TAG = "Game24WebSocket"
        
        private const val MAX_RECONNECT_ATTEMPTS = 5
        private const val BASE_RECONNECT_DELAY_MS = 1000L
        private const val HEARTBEAT_INTERVAL_MS = 15000L
        private const val MAX_MISSED_HEARTBEATS = 3
    }

    private var socket: Socket? = null

    // 连接状态
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    // 房间状态
    private val _roomState = MutableStateFlow<Game24RoomState?>(null)
    val roomState: StateFlow<Game24RoomState?> = _roomState

    // 游戏状态
    private val _gameState = MutableStateFlow<MultiplayerGame24State?>(null)
    val gameState: StateFlow<MultiplayerGame24State?> = _gameState

    // 网络延迟追踪
    private var lastPingTime = 0L
    var networkLatencyMs = -1L
        private set
    
    // 心跳保活
    private var heartbeatHandler: android.os.Handler? = null
    private var heartbeatRunnable: Runnable? = null
    private var missedHeartbeats = 0
    
    // 重连机制
    private var reconnectAttempts = 0
    private var isReconnecting = false
    private var lastRoomId: String? = null
    private var wasInGame = false

    // 回调
    var onConnectionSuccess: (() -> Unit)? = null
    var onConnectionError: ((String) -> Unit)? = null
    var onConnectionLost: (() -> Unit)? = null
    var onReconnectSuccess: (() -> Unit)? = null
    var onReconnectFailed: (() -> Unit)? = null
    var onLatencyUpdate: ((latencyMs: Long) -> Unit)? = null
    var onRoomList: ((List<Game24RoomInfo>) -> Unit)? = null
    var onRoomCreated: ((String) -> Unit)? = null
    var onJoinedRoom: ((Game24RoomState) -> Unit)? = null
    var onRoomUpdate: ((Game24RoomState) -> Unit)? = null
    var onGameStarted: ((MultiplayerGame24State) -> Unit)? = null
    var onGameUpdate: ((MultiplayerGame24State) -> Unit)? = null
    var onGameEnded: ((Game24Result) -> Unit)? = null
    var onTimerUpdate: ((timeRemaining: Int) -> Unit)? = null

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var currentUserId: String? = null
    private var currentUsername: String? = null

    fun connect(userId: String, username: String) = connectInternal(userId, username, null)

    /**
     * 建连前先换取一次性 ticket（30s 有效、单次消费；JWT 不进握手/日志）。
     * onTicketFail 由重连路径传入：取票失败时继续走退避重试而非直接报错。
     */
    private fun connectInternal(userId: String, username: String, onTicketFail: (() -> Unit)?) {
        // 后端要求 auth.userId 与凭证内用户 id 一致：统一取登录态后端 id（路由参数是本地 id）
        val serverUid = com.example.healthme.auth.TokenStore.getServerUserId()
        if (serverUid <= 0) {
            onConnectionError?.invoke("请先登录后再进入联机对局")
            return
        }
        val uid = serverUid.toString()
        currentUserId = uid
        currentUsername = username
        scope.launch {
            when (val r = com.example.healthme.ApiClient.fetchWsTicket()) {
                is com.example.healthme.ApiResult.Success -> openSocket(r.data, uid, username)
                is com.example.healthme.ApiResult.Rejected ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        if (onTicketFail != null) onTicketFail() else onConnectionError?.invoke(r.message)
                    }
                com.example.healthme.ApiResult.Unreachable ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        if (onTicketFail != null) onTicketFail() else onConnectionError?.invoke("无法获取连接凭证，请检查网络")
                    }
            }
        }
    }

    private fun openSocket(ticket: String, userId: String, username: String) {
        try {
            // 换新 socket 前先摘除旧实例监听，避免旧连接的 disconnect 触发重连
            socket?.off()
            socket?.disconnect()
            val opts = IO.Options().apply {
                // 自动重连会复用已消费的旧 ticket，必须关闭，改走手动 performReconnect（重新取票）
                reconnection = false
                transports = arrayOf("websocket")
                auth = mapOf("ticket" to ticket, "userId" to userId, "username" to username, "gameType" to "game24")
            }
            val serverUrl: String = ServerConfig.getServerUrl()
            socket = IO.socket(serverUrl as String, opts)

            socket?.on(Socket.EVENT_CONNECT) {
                Log.d(TAG, "已连接到服务器")
                _isConnected.value = true
                com.example.healthme.KeepAliveController.acquire(
                    com.example.healthme.MyApp.context, "game24"
                )
                onConnectionSuccess?.invoke()
                
                // 如果是重连，发送重连请求
                if (isReconnecting && lastRoomId != null) {
                    Log.d(TAG, "重连成功，发送 reconnect_game 请求")
                    socket?.emit("reconnect_game", JSONObject().apply {
                        put("roomId", lastRoomId)
                    }.toString())
                }
                
                // 启动心跳
                startHeartbeat()
            }

            socket?.on(Socket.EVENT_CONNECT_ERROR) { args ->
                val error = args.firstOrNull()?.toString() ?: "连接失败"
                Log.e(TAG, "连接错误: $error")
                _isConnected.value = false
                onConnectionError?.invoke(error)
            }

            socket?.on(Socket.EVENT_DISCONNECT) {
                Log.d(TAG, "与服务器断开连接")
                _isConnected.value = false
                stopHeartbeat()
                
                // 如果不是主动断开，尝试重连
                if (!isReconnecting && socket != null) {
                    Log.d(TAG, "非主动断开，开始重连")
                    onConnectionLost?.invoke()
                    startReconnect()
                }
            }

            // 服务器心跳 ping
            socket?.on("ping") {
                lastPingTime = 0
                missedHeartbeats = 0
                if (lastPingTime > 0) {
                    networkLatencyMs = System.currentTimeMillis() - lastPingTime
                    lastPingTime = 0
                    onLatencyUpdate?.invoke(networkLatencyMs)
                }
                socket?.emit("pong")
            }

            // 重连成功
            socket?.on("reconnected") { args ->
                Log.d(TAG, "收到服务器重连确认")
                isReconnecting = false
                reconnectAttempts = 0
                onReconnectSuccess?.invoke()
            }

            // 重连失败
            socket?.on("reconnect_failed") { args ->
                Log.e(TAG, "服务器拒绝重连")
                isReconnecting = false
                reconnectAttempts = 0
                onReconnectFailed?.invoke()
            }

            // 房间列表
            socket?.on("room_list") { args ->
                try {
                    val roomsJson = args.firstOrNull()?.toString() ?: "[]"
                    val rooms = parseRoomList(roomsJson)
                    onRoomList?.invoke(rooms)
                } catch (e: Exception) {
                    Log.e(TAG, "解析房间列表失败", e)
                }
            }

            // 房间创建成功 - 接收完整房间对象
            socket?.on("room_created") { args ->
                try {
                    val dataStr = args.firstOrNull()?.toString() ?: "{}"
                    Log.d(TAG, "room_created 事件触发, 原始数据: $dataStr")
                    val data = if (dataStr.startsWith("{")) {
                        JSONObject(dataStr)
                    } else {
                        // 如果只是 roomId，构造一个临时对象
                        JSONObject().apply {
                            put("roomId", dataStr)
                            put("roomName", "24分游戏房间")
                            put("isStarted", false)
                        }
                    }
                    // 服务器返回的字段是 "id" 而不是 "roomId"
                    val roomId = data.optString("id", data.optString("roomId", dataStr))
                    Log.d(TAG, "解析出的房间ID: $roomId")
                    lastRoomId = roomId
                    val roomState = parseRoomState(data)
                    _roomState.value = roomState
                    Log.d(TAG, "调用 onRoomCreated 回调, roomId: $roomId")
                    onRoomCreated?.invoke(roomId)
                } catch (e: Exception) {
                    Log.e(TAG, "解析房间创建数据失败", e)
                    val roomId = args.firstOrNull()?.toString() ?: ""
                    onRoomCreated?.invoke(roomId)
                }
            }

            // 加入房间
            socket?.on("joined_room") { args ->
                try {
                    val data = JSONObject(args.firstOrNull()?.toString() ?: "{}")
                    val roomState = parseRoomState(data)
                    if (roomState.roomId.isNotBlank()) lastRoomId = roomState.roomId
                    _roomState.value = roomState
                    onJoinedRoom?.invoke(roomState)
                } catch (e: Exception) {
                    Log.e(TAG, "解析房间状态失败", e)
                }
            }

            // 房间更新
            socket?.on("room_update") { args ->
                try {
                    val dataStr = args.firstOrNull()?.toString() ?: "{}"
                    Log.d(TAG, "room_update 事件触发, 原始数据: $dataStr")
                    val data = JSONObject(dataStr)
                    val roomState = parseRoomState(data)
                    Log.d(TAG, "解析后的房间状态: roomId=${roomState.roomId}, players=${roomState.players.size}")
                    _roomState.value = roomState
                    onRoomUpdate?.invoke(roomState)
                } catch (e: Exception) {
                    Log.e(TAG, "解析房间更新失败", e)
                }
            }

            // 游戏开始
            socket?.on("game_started") { args ->
                try {
                    val data = JSONObject(args.firstOrNull()?.toString() ?: "{}")
                    val gameState = parseGameState(data)
                    _gameState.value = gameState
                    onGameStarted?.invoke(gameState)
                } catch (e: Exception) {
                    Log.e(TAG, "解析游戏状态失败", e)
                }
            }

            // 游戏更新
            socket?.on("game_update") { args ->
                try {
                    val data = JSONObject(args.firstOrNull()?.toString() ?: "{}")
                    val gameState = parseGameState(data)
                    _gameState.value = gameState
                    onGameUpdate?.invoke(gameState)
                } catch (e: Exception) {
                    Log.e(TAG, "解析游戏更新失败", e)
                }
            }

            // 游戏结束
            socket?.on("game_ended") { args ->
                try {
                    val data = JSONObject(args.firstOrNull()?.toString() ?: "{}")
                    val result = parseGameResult(data)
                    onGameEnded?.invoke(result)
                } catch (e: Exception) {
                    Log.e(TAG, "解析游戏结果失败", e)
                }
            }

            // 倒计时更新（服务器权威时间）
            socket?.on("timer_update") { args ->
                try {
                    val dataStr = args.firstOrNull()?.toString() ?: "{}"
                    val data = JSONObject(dataStr)
                    val timeRemaining = data.optInt("timeRemaining", -1)
                    if (timeRemaining >= 0) {
                        onTimerUpdate?.invoke(timeRemaining)
                        Log.d(TAG, "服务器倒计时: ${timeRemaining}s")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "解析 timer_update 失败", e)
                }
            }

            socket?.connect()
        } catch (e: Exception) {
            Log.e(TAG, "连接异常", e)
            onConnectionError?.invoke(e.message ?: "连接异常")
        }
    }

    fun disconnect() {
        stopHeartbeat()
        com.example.healthme.KeepAliveController.release(
            com.example.healthme.MyApp.context, "game24"
        )
        resetReconnectState()
        socket?.disconnect()
        socket?.off()
        socket = null
        _isConnected.value = false
    }

    // 获取房间列表
    fun getRooms() {
        socket?.emit("get_rooms")
    }

    // 创建房间
    fun createRoom(roomName: String = "24分游戏房间") {
        Log.d(TAG, "createRoom 被调用: roomName=$roomName, socket=${socket != null}, isConnected=${_isConnected.value}")
        // 服务器 create_room 事件不接受参数
        socket?.emit("create_room")
        Log.d(TAG, "create_room 事件已发送")
    }

    // 加入房间
    fun joinRoom(roomId: String) {
        // 服务器期望接收对象而不是 JSON 字符串
        socket?.emit("join_room", JSONObject().apply {
            put("roomId", roomId)
        })
    }

    // 准备/取消准备
    fun toggleReady() {
        socket?.emit("toggle_ready")
    }

    // 提交答案
    fun submitAnswer(expression: String) {
        socket?.emit("submit_answer", JSONObject().apply {
            put("expression", expression)
        }.toString())
    }

    // 离开房间
    fun leaveRoom() {
        lastRoomId = null
        wasInGame = false
        socket?.emit("leave_room")
    }

    /**
     * 进入对局页/断线重连后接管原座位：服务端按 userId 找回玩家并重发当前对局状态
     */
    fun reconnectGame(roomId: String) {
        if (roomId.isBlank()) return
        lastRoomId = roomId
        Log.i(TAG, "发送 reconnect_game 请求: roomId=$roomId")
        socket?.emit("reconnect_game", JSONObject().apply {
            put("roomId", roomId)
        }.toString())
    }

    /**
     * 启动心跳保活
     */
    private fun startHeartbeat() {
        stopHeartbeat()
        missedHeartbeats = 0
        heartbeatHandler = android.os.Handler(android.os.Looper.getMainLooper())
        heartbeatRunnable = object : Runnable {
            override fun run() {
                missedHeartbeats++
                if (missedHeartbeats >= MAX_MISSED_HEARTBEATS) {
                    Log.w(TAG, "心跳超时：连续 $MAX_MISSED_HEARTBEATS 次无响应，判定断线")
                    stopHeartbeat()
                    // 兜底：部分场景（如服务端重启后 polling 报错方式不同）不触发 EVENT_DISCONNECT，
                    // 这里主动判定断线并走重连流程
                    _isConnected.value = false
                    socket?.close()
                    if (!isReconnecting) {
                        startReconnect()
                    }
                    onConnectionLost?.invoke()
                    return
                }
                lastPingTime = System.currentTimeMillis()
                socket?.emit("pong")
                heartbeatHandler?.postDelayed(this, HEARTBEAT_INTERVAL_MS)
            }
        }
        heartbeatHandler?.postDelayed(heartbeatRunnable!!, HEARTBEAT_INTERVAL_MS)
    }

    /**
     * 停止心跳保活
     */
    private fun stopHeartbeat() {
        heartbeatHandler?.removeCallbacksAndMessages(null)
        heartbeatHandler = null
        heartbeatRunnable = null
        missedHeartbeats = 0
    }

    /**
     * 开始重连流程（指数退避策略）
     */
    private fun startReconnect() {
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            Log.e(TAG, "重连次数已达上限 ($MAX_RECONNECT_ATTEMPTS)，停止重连")
            isReconnecting = false
            reconnectAttempts = 0
            onReconnectFailed?.invoke()
            return
        }

        isReconnecting = true
        reconnectAttempts++
        val delayMs = BASE_RECONNECT_DELAY_MS * (1L shl (reconnectAttempts - 1))
        Log.i(TAG, "开始第 $reconnectAttempts 次重连尝试，延迟 ${delayMs}ms")

        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!isConnected.value) {
                performReconnect()
            } else {
                Log.i(TAG, "连接已恢复，取消重连")
                isReconnecting = false
                reconnectAttempts = 0
            }
        }, delayMs)
    }

    /**
     * 执行重连连接
     */
    private fun performReconnect() {
        val uid = currentUserId ?: run {
            isReconnecting = false
            onReconnectFailed?.invoke()
            return
        }
        // 旧 ticket 已消费/过期，复用旧握手必失败：重新取票并重建 socket
        connectInternal(uid, currentUsername ?: "玩家$uid") { startReconnect() }
    }

    /**
     * 重置重连状态
     */
    private fun resetReconnectState() {
        reconnectAttempts = 0
        isReconnecting = false
        lastRoomId = null
        wasInGame = false
    }

    // 解析函数
    private fun parseRoomList(json: String): List<Game24RoomInfo> {
        val arr = org.json.JSONArray(json)
        val rooms = mutableListOf<Game24RoomInfo>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            rooms.add(Game24RoomInfo(
                id = obj.optString("id"),
                name = obj.optString("name"),
                playerCount = obj.optInt("playerCount"),
                maxPlayers = obj.optInt("maxPlayers"),
                status = obj.optString("status")
            ))
        }
        return rooms
    }

    private fun parseRoomState(data: JSONObject): Game24RoomState {
        return Game24RoomState(
            roomId = data.optString("id", data.optString("roomId", "")),
            roomName = data.optString("roomName", data.optString("name", "24分游戏房间")),
            players = parsePlayers(data.optJSONArray("players")),
            isStarted = data.optBoolean("isStarted", data.optString("status", "waiting") != "waiting")
        )
    }

    private fun parsePlayers(arr: org.json.JSONArray?): List<Game24Player> {
        if (arr == null) return emptyList()
        val players = mutableListOf<Game24Player>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            players.add(Game24Player(
                userId = obj.optString("userId", obj.optString("id", "")),
                username = obj.optString("username", obj.optString("nickname", "")),
                isReady = obj.optBoolean("isReady", obj.optBoolean("ready", false)),
                isHost = obj.optBoolean("isHost", obj.optString("creatorId", "") == obj.optString("userId", obj.optString("id", ""))),
                score = obj.optInt("score", 0)
            ))
        }
        return players
    }

    private fun parseGameState(data: JSONObject): MultiplayerGame24State {
        return MultiplayerGame24State(
            cards = parseCards(data.optJSONArray("cards")),
            timeRemaining = data.optInt("timeRemaining", 30),
            round = data.optInt("round", 1),
            playerAnswers = mutableMapOf(),
            scores = parseScores(data.optJSONObject("scores"))
        )
    }

    private fun parseCards(arr: org.json.JSONArray?): List<Card24> {
        if (arr == null) return emptyList()
        val cards = mutableListOf<Card24>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            cards.add(Card24(
                value = obj.optInt("value"),
                display = obj.optString("display")
            ))
        }
        return cards
    }

    private fun parseScores(obj: org.json.JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val scores = mutableMapOf<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next() as String
            scores[key] = obj.optInt(key, 0)
        }
        return scores
    }

    private fun parseGameResult(data: JSONObject): Game24Result {
        return Game24Result(
            rankings = parseRankings(data.optJSONArray("rankings"))
        )
    }

    private fun parseRankings(arr: org.json.JSONArray?): List<Game24Ranking> {
        if (arr == null) return emptyList()
        val rankings = mutableListOf<Game24Ranking>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            rankings.add(Game24Ranking(
                rank = obj.optInt("rank"),
                username = obj.optString("username"),
                score = obj.optInt("score")
            ))
        }
        return rankings
    }
}

// 数据模型
data class Game24RoomInfo(
    val id: String,
    val name: String,
    val playerCount: Int,
    val maxPlayers: Int,
    val status: String
)

data class Game24RoomState(
    val roomId: String,
    val roomName: String,
    val players: List<Game24Player>,
    val isStarted: Boolean
)

data class Game24Player(
    val userId: String,
    val username: String,
    val isReady: Boolean,
    val isHost: Boolean,
    val score: Int
)

data class MultiplayerGame24State(
    val cards: List<Card24>,
    val timeRemaining: Int,
    val round: Int,
    val playerAnswers: MutableMap<String, String>,
    val scores: Map<String, Int>
)

data class Game24Result(
    val rankings: List<Game24Ranking>
)

data class Game24Ranking(
    val rank: Int,
    val username: String,
    val score: Int
)
