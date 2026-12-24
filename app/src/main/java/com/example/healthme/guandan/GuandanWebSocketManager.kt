package com.example.healthme.guandan

import android.util.Log
import com.example.healthme.ServerConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 掼蛋游戏 WebSocket 管理器
 * 负责与服务端进行实时通信
 */
class GuandanWebSocketManager {
    companion object {
        private const val TAG = "GuandanWebSocket"
        
        private const val MAX_RECONNECT_ATTEMPTS = 5
        private const val BASE_RECONNECT_DELAY_MS = 1000L // 基础延迟 1 秒
    }

    private var socket: Socket? = null
    private val gson = Gson()

    // 连接状态
    var isConnected = false
        private set

    // 用户信息
    var authToken: String? = null
    var currentUserId: String? = null
    var currentUsername: String? = null

    // 当前房间
    var currentRoom: MultiplayerRoom? = null
        private set

    // 事件监听器
    private val listeners = mutableMapOf<String, MutableList<(Any?) -> Unit>>()

    // 重连相关
    private var reconnectAttempts = 0
    private var isReconnecting = false
    private var lastRoomId: String? = null
    private var wasInGame = false
    var onConnectionLost: (() -> Unit)? = null
    var onReconnectSuccess: (() -> Unit)? = null
    var onReconnectFailed: (() -> Unit)? = null
    
    // 心跳保活
    private var heartbeatHandler: android.os.Handler? = null
    private var heartbeatRunnable: Runnable? = null
    private var missedHeartbeats = 0
    private val HEARTBEAT_INTERVAL_MS = 15000L // 15 秒
    private val MAX_MISSED_HEARTBEATS = 3
    
    // 网络延迟追踪
    private var lastPingTime = 0L
    var networkLatencyMs = -1L // 当前网络延迟（ms），-1 表示未测量
        private set
    
    // 心跳回调
    var onHeartbeatTimeout: (() -> Unit)? = null
    var onPlayerDisconnected: ((position: String, nickname: String) -> Unit)? = null
    var onLatencyUpdate: ((latencyMs: Long) -> Unit)? = null
    var onTimerUpdate: ((timeRemaining: Int) -> Unit)? = null

    /**
     * 连接到服务器
     */
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun connect(token: String, userId: String, username: String, callback: (Boolean, String?) -> Unit) {
        authToken = token
        // 后端握手强制凭证校验，且要求 auth.userId 与凭证内用户 id 一致：
        // 身份统一取登录态里的后端用户 id（路由参数是本地 id，不可用于握手），未登录直接拒绝
        val serverUid = com.example.healthme.auth.TokenStore.getServerUserId()
        if (serverUid <= 0) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                callback(false, "请先登录后再进入联机对局")
            }
            return
        }
        currentUserId = serverUid.toString()
        currentUsername = username

        // 每次建连前换取一次性 ticket（30s 有效、单次消费；重连同样重新取票），
        // JWT 不再进入 Socket.IO 握手与任何日志
        scope.launch {
            when (val r = com.example.healthme.ApiClient.fetchWsTicket()) {
                is com.example.healthme.ApiResult.Success -> openSocket(r.data, username, callback)
                is com.example.healthme.ApiResult.Rejected ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post { callback(false, r.message) }
                com.example.healthme.ApiResult.Unreachable ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post { callback(false, "无法获取连接凭证，请检查网络") }
            }
        }
    }

    private fun openSocket(ticket: String, username: String, callback: (Boolean, String?) -> Unit) {
        var callbackCalled = false

        try {
            val serverUrl: String = ServerConfig.getServerUrl()
            Log.d(TAG, "准备连接服务器: $serverUrl")

            val opts = IO.Options().apply {
                reconnection = false
                reconnectionAttempts = 0
                timeout = 10000
                // polling 起步，握手成功后由 Socket.IO 自动升级到 WebSocket
                transports = arrayOf("polling", "websocket")
                forceNew = true
                path = "/socket.io"
                auth = mapOf(
                    "ticket" to ticket,
                    "userId" to (currentUserId ?: ""),
                    "username" to username,
                    "gameType" to "guandan"
                )
            }

            Log.d(TAG, "创建 socket 实例...")
            socket = IO.socket(serverUrl as String, opts)
            Log.d(TAG, "Socket 实例创建成功")

            socket?.on(Socket.EVENT_CONNECT) {
                Log.d(TAG, "EVENT_CONNECT 触发")
                if (!callbackCalled) {
                    callbackCalled = true
                    Log.d(TAG, "已连接到服务器")
                    isConnected = true
                    com.example.healthme.KeepAliveController.acquire(
                        com.example.healthme.MyApp.context, "guandan"
                    )
                    // 启动心跳保活
                    startHeartbeat()
                    // 确保回调在主线程执行
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        callback(true, null)
                    }
                }
            }

            socket?.on(Socket.EVENT_DISCONNECT) { args ->
                Log.w(TAG, "EVENT_DISCONNECT 触发 - 连接已断开, reason=${args.contentToString()}")
                isConnected = false
                
                // 在房间中掉线（含房间等待页）自动重连；
                // leaveRoom/disconnect 会清空 lastRoomId，不会误触发
                if (lastRoomId != null && !isReconnecting) {
                    Log.i(TAG, "检测到房间掉线，准备自动重连 (房间: $lastRoomId)")
                    startReconnect()
                } else if (lastRoomId == null) {
                    Log.i(TAG, "非房间状态掉线，不自动重连")
                }
                
                // 通知 UI 层连接已丢失
                onConnectionLost?.invoke()
            }

            socket?.on(Socket.EVENT_CONNECT_ERROR) { args ->
                Log.d(TAG, "EVENT_CONNECT_ERROR 触发: ${args.contentToString()}")
                if (!callbackCalled) {
                    callbackCalled = true
                    val error = args.firstOrNull()?.toString() ?: "连接错误"
                    Log.e(TAG, "连接错误: $error")
                    isConnected = false
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        callback(false, error)
                    }
                }
            }

            socket?.on("error") { args ->
                Log.d(TAG, "error 事件触发: ${args.contentToString()}")
            }

            // 设置事件监听
            setupEventListeners()

            Log.d(TAG, "开始调用 socket.connect()...")
            socket?.connect()
            Log.d(TAG, "socket.connect() 调用完成")
            
            // 超时处理
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (!callbackCalled && !isConnected) {
                    callbackCalled = true
                    Log.e(TAG, "连接超时")
                    callback(false, "连接超时")
                    socket?.disconnect()
                }
            }, 8000)
            
        } catch (e: Exception) {
            Log.e(TAG, "连接异常", e)
            if (!callbackCalled) {
                callbackCalled = true
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    callback(false, e.message)
                }
            }
        }
    }

    /**
     * 记录游戏状态（用于掉线重连）
     */
    fun setGameContext(roomId: String, inGame: Boolean) {
        lastRoomId = roomId
        wasInGame = inGame
        Log.d(TAG, "设置游戏上下文: roomId=$roomId, inGame=$inGame")
    }

    /**
     * 开始重连流程（指数退避策略）
     * 延迟计算: 1s → 2s → 4s → 8s → 16s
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
        
        // 指数退避延迟: 1s, 2s, 4s, 8s, 16s
        val delayMs = BASE_RECONNECT_DELAY_MS * (1L shl (reconnectAttempts - 1))
        Log.i(TAG, "开始第 $reconnectAttempts 次重连尝试 (最大 $MAX_RECONNECT_ATTEMPTS 次)，延迟 ${delayMs}ms")

        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!isConnected) {
                Log.i(TAG, "执行重连连接...")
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
        val userId = currentUserId ?: run {
            Log.e(TAG, "重连失败: userId 为空")
            isReconnecting = false
            onReconnectFailed?.invoke()
            return
        }

        val username = currentUsername ?: run {
            Log.e(TAG, "重连失败: username 为空")
            isReconnecting = false
            onReconnectFailed?.invoke()
            return
        }

        Log.i(TAG, "重新取票重连: userId=$userId, username=$username")

        // connect 内部每次都会换取新 ticket（旧票已消费/过期）
        connect(authToken ?: "", userId, username) { success, error ->
            if (success) {
                Log.i(TAG, "重连成功，尝试恢复游戏状态")
                isReconnecting = false
                reconnectAttempts = 0

                // 如果之前在房间中，尝试恢复
                val roomId = lastRoomId
                if (roomId != null) {
                    Log.i(TAG, "发送重连游戏请求: roomId=$roomId")
                    reconnectGame(roomId)
                }
                onReconnectSuccess?.invoke()
            } else {
                Log.w(TAG, "重连失败 (第 $reconnectAttempts 次): $error")
                // 继续尝试下一次重连
                startReconnect()
            }
        }
    }

    /**
     * 手动重连（用户主动触发）
     */
    fun manualReconnect() {
        Log.i(TAG, "用户触发手动重连")
        reconnectAttempts = 0
        isReconnecting = false
        startReconnect()
    }

    /**
     * 重置重连状态
     */
    fun resetReconnectState() {
        Log.d(TAG, "重置重连状态")
        reconnectAttempts = 0
        isReconnecting = false
        lastRoomId = null
        wasInGame = false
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
                    onHeartbeatTimeout?.invoke()
                    stopHeartbeat()
                    // 服务端重启等场景下 polling 传输可能不触发 EVENT_DISCONNECT，此处兜底走重连流程
                    isConnected = false
                    socket?.close()
                    if (lastRoomId != null && !isReconnecting) {
                        startReconnect()
                    }
                    onConnectionLost?.invoke()
                    return
                }
                Log.d(TAG, "发送心跳保活 (第 $missedHeartbeats 次)")
                lastPingTime = System.currentTimeMillis()
                socket?.emit("pong")
                heartbeatHandler?.postDelayed(this, HEARTBEAT_INTERVAL_MS)
            }
        }
        heartbeatHandler?.postDelayed(heartbeatRunnable!!, HEARTBEAT_INTERVAL_MS)
        Log.d(TAG, "心跳保活已启动，间隔 ${HEARTBEAT_INTERVAL_MS}ms")
    }
    
    /**
     * 停止心跳保活
     */
    private fun stopHeartbeat() {
        heartbeatHandler?.removeCallbacks(heartbeatRunnable ?: return)
        heartbeatHandler = null
        heartbeatRunnable = null
        missedHeartbeats = 0
        Log.d(TAG, "心跳保活已停止")
    }
    
    /**
     * 收到服务器响应，重置心跳计数并计算延迟
     */
    private fun resetHeartbeat() {
        missedHeartbeats = 0
        if (lastPingTime > 0) {
            networkLatencyMs = System.currentTimeMillis() - lastPingTime
            lastPingTime = 0
            Log.d(TAG, "网络延迟: ${networkLatencyMs}ms")
            onLatencyUpdate?.invoke(networkLatencyMs)
        }
    }

    /**
     * 断开连接
     */
    fun disconnect() {
        Log.i(TAG, "主动断开连接，重置重连状态")
        stopHeartbeat()
        com.example.healthme.KeepAliveController.release(
            com.example.healthme.MyApp.context, "guandan"
        )
        socket?.disconnect()
        socket = null
        isConnected = false
        currentRoom = null
        resetReconnectState()
    }

    /**
     * 获取房间列表
     */
    fun getRooms() {
        socket?.emit("get_rooms")
    }

    /**
     * 创建房间
     */
    fun createRoom() {
        Log.d(TAG, "createRoom 被调用, socket=${socket != null}, isConnected=$isConnected")
        socket?.emit("create_room")
        Log.d(TAG, "create_room 事件已发送")
    }

    /**
     * 加入房间
     */
    fun joinRoom(roomId: String) {
        socket?.emit("join_room", JSONObject().apply {
            put("roomId", roomId)
        })
    }

    /**
     * 离开房间
     */
    fun leaveRoom() {
        Log.i(TAG, "离开房间，重置游戏上下文")
        socket?.emit("leave_room")
        currentRoom = null
        resetReconnectState()
    }

    /**
     * 准备/取消准备
     */
    fun toggleReady() {
        socket?.emit("toggle_ready")
    }

    /**
     * 出牌
     */
    fun playCards(cards: List<Card>) {
        val cardsJson = cards.map { card ->
            JSONObject().apply {
                put("suit", card.suit.name)
                put("rank", card.rank.sortOrder)
                put("isJoker", card.isJoker)
                put("isBigJoker", card.isBigJoker)
            }
        }
        socket?.emit("play_cards", JSONObject().apply {
            put("cards", org.json.JSONArray(cardsJson))
        })
    }

    /**
     * 不出
     */
    fun passTurn() {
        socket?.emit("pass_turn")
    }

    /**
     * 发送聊天消息
     */
    fun sendChatMessage(message: String) {
        if (message.isBlank()) return
        socket?.emit("send_chat", JSONObject().apply {
            put("message", message)
        })
    }

    /**
     * 断线重连
     */
    fun reconnectGame(roomId: String) {
        Log.i(TAG, "发送断线重连请求: roomId=$roomId")
        socket?.emit("reconnect_game", JSONObject().apply {
            put("roomId", roomId)
        })
    }

    /**
     * 添加事件监听器
     */
    fun on(event: String, listener: (Any?) -> Unit) {
        listeners.getOrPut(event) { mutableListOf() }.add(listener)
    }

    /**
     * 移除事件监听器
     */
    fun off(event: String, listener: (Any?) -> Unit) {
        listeners[event]?.remove(listener)
    }

    /**
     * 设置事件监听器
     */
    private fun setupEventListeners() {
        // 房间列表更新
        socket?.on("room_list") { args ->
            val data = args.firstOrNull()
            listeners["room_list"]?.forEach { it(data) }
        }

        // 房间创建成功
        socket?.on("room_created") { args ->
            val data = args.firstOrNull()
            currentRoom = parseRoom(data)
            // 建房者同样记录房间上下文，保证房间等待页掉线后能自动重连
            currentRoom?.id?.let { setGameContext(it, inGame = wasInGame) }
            listeners["room_created"]?.forEach { it(data) }
        }

        // 加入房间成功
        socket?.on("joined_room") { args ->
            val data = args.firstOrNull()
            currentRoom = parseRoom(data)
            Log.d(TAG, "加入房间成功: ${currentRoom?.id}")
            // 记录房间上下文；已在对局中（游戏页接管连接时服务端会补发 joined_room）
            // 则保留 inGame 标记，避免降级导致掉线后不重连
            currentRoom?.id?.let { setGameContext(it, inGame = wasInGame) }
            listeners["joined_room"]?.forEach { it(data) }
        }

        // 房间更新
        socket?.on("room_update") { args ->
            val data = args.firstOrNull()
            currentRoom = parseRoom(data)
            listeners["room_update"]?.forEach { it(data) }
        }

        // 游戏开始
        socket?.on("game_started") { args ->
            val data = args.firstOrNull()
            Log.i(TAG, "游戏开始")
            // 标记为游戏中
            currentRoom?.id?.let { setGameContext(it, inGame = true) }
            listeners["game_started"]?.forEach { it(data) }
        }

        // 对局状态更新（服务端权威：手牌/回合/桌面）
        socket?.on("game_update") { args ->
            val data = args.firstOrNull()
            listeners["game_update"]?.forEach { it(data) }
        }

        // 出牌
        socket?.on("cards_played") { args ->
            val data = args.firstOrNull()
            listeners["cards_played"]?.forEach { it(data) }
        }

        // 不出
        socket?.on("player_passed") { args ->
            val data = args.firstOrNull()
            listeners["player_passed"]?.forEach { it(data) }
        }

        // 游戏结束
        socket?.on("game_over") { args ->
            val data = args.firstOrNull()
            Log.i(TAG, "游戏结束，重置游戏上下文")
            // 游戏结束，重置游戏状态（但保留房间上下文）
            currentRoom?.id?.let { setGameContext(it, inGame = false) }
            listeners["game_over"]?.forEach { it(data) }
        }

        // 服务器心跳 ping
        socket?.on("ping") { args ->
            resetHeartbeat()
            socket?.emit("pong")
            Log.d(TAG, "收到服务器 ping，已回复 pong")
        }

        // 倒计时更新（服务器权威时间）
        socket?.on("timer_update") { args ->
            val data = args.firstOrNull()
            try {
                val jsonStr = when (data) {
                    is org.json.JSONObject -> data.toString()
                    is String -> data
                    else -> null
                }
                if (jsonStr != null) {
                    val obj = org.json.JSONObject(jsonStr)
                    val timeRemaining = obj.optInt("timeRemaining", -1)
                    if (timeRemaining >= 0) {
                        onTimerUpdate?.invoke(timeRemaining)
                        Log.d(TAG, "服务器倒计时: ${timeRemaining}s")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "解析 timer_update 失败", e)
            }
        }

        // 其他玩家掉线通知
        socket?.on("player_disconnected") { args ->
            val data = args.firstOrNull()
            Log.w(TAG, "其他玩家掉线: $data")
            try {
                val json = when (data) {
                    is org.json.JSONObject -> data
                    is String -> org.json.JSONObject(data)
                    else -> null
                }
                json?.let {
                    val position = it.optString("position", "")
                    val nickname = it.optString("nickname", "")
                    onPlayerDisconnected?.invoke(position, nickname)
                }
            } catch (e: Exception) {
                Log.e(TAG, "解析掉线通知失败", e)
            }
        }

        // 重连成功
        socket?.on("reconnected") { args ->
            val data = args.firstOrNull()
            Log.i(TAG, "服务端确认重连成功: $data")
            isReconnecting = false
            reconnectAttempts = 0
            // 重连成功，重启心跳
            startHeartbeat()
            listeners["reconnected"]?.forEach { it(data) }
        }
        
        // 重连失败
        socket?.on("reconnect_failed") { args ->
            val data = args.firstOrNull()
            Log.w(TAG, "服务端拒绝重连: $data")
            isReconnecting = false
            reconnectAttempts = 0
            onReconnectFailed?.invoke()
        }

        // 错误
        socket?.on("error") { args ->
            val data = args.firstOrNull()
            listeners["error"]?.forEach { it(data) }
        }

        // 在线用户
        socket?.on("online_users") { args ->
            val data = args.firstOrNull()
            listeners["online_users"]?.forEach { it(data) }
        }

        // 聊天消息
        socket?.on("chat_message") { args ->
            val data = args.firstOrNull()
            Log.d(TAG, "收到聊天消息: $data")
            listeners["chat_message"]?.forEach { it(data) }
        }
    }

    /**
     * 解析房间数据
     */
    private fun parseRoom(data: Any?): MultiplayerRoom? {
        return try {
            val json = when (data) {
                is JSONObject -> data.toString()
                is String -> data
                else -> return null
            }
            gson.fromJson(json, MultiplayerRoom::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "解析房间数据失败", e)
            null
        }
    }
}

/**
 * 多人房间数据
 */
data class MultiplayerRoom(
    val id: String = "",
    val status: String = "waiting",
    val playerCount: Int = 0,
    val maxPlayers: Int = 4,
    val players: List<RoomPlayer> = emptyList(),
    val creatorId: String = ""
)

/**
 * 房间玩家
 */
data class RoomPlayer(
    val position: String = "",
    val userId: String = "",
    val nickname: String = "",
    val ready: Boolean = false
)

/**
 * 聊天消息
 */
data class ChatMessage(
    val userId: String = "",
    val nickname: String = "",
    val position: String = "",
    val message: String = "",
    val timestamp: Long = 0
)
