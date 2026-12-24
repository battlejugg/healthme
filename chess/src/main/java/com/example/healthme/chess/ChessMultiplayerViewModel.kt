package com.example.healthme.chess

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * 象棋多人模式 ViewModel
 */
class ChessMultiplayerViewModel : ViewModel() {
    companion object {
        // 当前为单房间匹配模式，后续可扩展为多房间列表
        private const val MATCH_ROOM_ID = "match"
    }

    val engine = ChessEngine()
    var selectedPosition by mutableStateOf<ChessPosition?>(null)
        private set
    var validMoves by mutableStateOf<List<ChessPosition>>(emptyList())
        private set
    var isGameOver by mutableStateOf(false)
        private set
    var winner by mutableStateOf<ChessPieceColor?>(null)
        private set
    var isInCheck by mutableStateOf(false)
        private set
    var moveHistory by mutableStateOf<List<ChessMove>>(emptyList())
        private set
    var showGameOverDialog by mutableStateOf(false)
        private set
    var gameResultMessage by mutableStateOf("")
        private set

    // 多人对战状态
    var isConnected by mutableStateOf(false)
        private set
    var roomId by mutableStateOf("")
        private set
    var playerId by mutableStateOf("")
        private set
    var myColor by mutableStateOf(ChessPieceColor.RED)
        private set
    var opponentName by mutableStateOf("等待对手...")
        private set
    var isMyTurn by mutableStateOf(false)
        private set
    var waitingForOpponent by mutableStateOf(true)
        private set
    var connectionError by mutableStateOf<String?>(null)
        private set
    var drawRequestedByOpponent by mutableStateOf(false)
        private set

    // 托管状态（服务端掉线/回合超时自动代走，重连后交还控制权）
    var opponentHosting by mutableStateOf(false)
        private set
    var turnRemaining by mutableStateOf<Int?>(null)
        private set
    var hostingNotice by mutableStateOf<String?>(null)
        private set

    // WebSocket 管理器
    private var webSocketManager: ChessWebSocketManager? = null

    // 游戏记录
    private var gameStartTime: Long = 0
    private var currentRecordId: String? = null
    private var recordSaved = false
    val recordManager = ChessRecordManager()

    init {
        engine.setupBoard()
    }

    fun joinRoom(roomId: String = MATCH_ROOM_ID, playerId: String) {
        this.roomId = roomId
        this.playerId = playerId

        webSocketManager = ChessWebSocketManager().apply {
            connect(roomId, playerId) { payload ->
                handleWsEvent(payload)
            }
        }

        gameStartTime = System.currentTimeMillis()
        currentRecordId = UUID.randomUUID().toString()
    }

    fun leaveRoom() {
        webSocketManager?.disconnect()
        webSocketManager = null
    }

    private fun handleWsEvent(payload: ChessWsEventPayload) {
        when (payload.event) {
            ChessWsEvent.CONNECTED -> {
                isConnected = true
                connectionError = null
                // 加入即准备，双方就绪后后端广播 gameStart
                webSocketManager?.sendReady(true)
            }
            ChessWsEvent.JOINED -> {
                myColor = if (payload.color == "black") ChessPieceColor.BLACK else ChessPieceColor.RED
                isMyTurn = myColor == ChessPieceColor.RED
            }
            ChessWsEvent.OPPONENT_JOINED -> {
                opponentName = "对手 ${payload.playerId?.take(6) ?: ""}"
            }
            ChessWsEvent.OPPONENT_LEFT -> {
                // 掉线不再判胜：服务端保留座位进入托管，回合超时自动代走，重连后交还控制权
                opponentName = "对手掉线（托管中）"
                opponentHosting = true
                hostingNotice = "对手掉线，已进入托管；回合超时由系统代走，重连后自动恢复"
            }
            ChessWsEvent.HOSTING -> {
                if (payload.playerId != playerId) {
                    opponentHosting = payload.hosting
                    opponentName = if (payload.hosting) "对手掉线（托管中）" else "对手已重连"
                    hostingNotice = if (payload.hosting)
                        "对手掉线，已进入托管" else "对手已重连，恢复手动操作"
                }
            }
            ChessWsEvent.TURN_COUNTDOWN -> {
                turnRemaining = payload.remaining
            }
            ChessWsEvent.GAME_START -> {
                waitingForOpponent = false
                // 快照恢复重入：服务端携带权威棋盘，重建本地引擎局面
                if (payload.boardPieces.isNotEmpty()) applyServerBoard(payload)
                isMyTurn = engine.currentTurn == myColor
            }
            ChessWsEvent.OPPONENT_MOVE -> {
                // 后端会把走法广播给双方，自己手动发出的走法本地已应用可忽略；
                // 例外：托管系统代走自己的棋（auto 且来源是自己）本地未应用，需补上
                val isOpponentMove = payload.playerId != playerId
                val isMyAutoMove = payload.auto && payload.playerId == playerId
                if (isOpponentMove || isMyAutoMove) {
                    val from = ChessPosition(payload.fromX, payload.fromY)
                    val to = ChessPosition(payload.toX, payload.toY)
                    if (engine.movePiece(from, to)) {
                        moveHistory = engine.moveHistory.toList()
                        isMyTurn = engine.currentTurn == myColor
                        selectedPosition = null
                        validMoves = emptyList()
                        saveGameRecord(GameResult.ONGOING)
                        checkGameState()
                    }
                }
                if (payload.auto) {
                    hostingNotice = if (isMyAutoMove)
                        "回合超时，系统已代你走了一步" else "对手处于托管，系统已代走"
                }
                turnRemaining = null
            }
            ChessWsEvent.DRAW_REQUEST -> {
                drawRequestedByOpponent = true
            }
            ChessWsEvent.DRAW_REJECTED -> {
                gameResultMessage = "对手拒绝了和棋"
            }
            ChessWsEvent.GAME_OVER -> {
                isGameOver = true
                winner = when (payload.winner) {
                    "red" -> ChessPieceColor.RED
                    "black" -> ChessPieceColor.BLACK
                    else -> null
                }
                gameResultMessage = when {
                    payload.reason == "resign" ->
                        if (payload.playerId == playerId) "你认输了" else "对手认输，你赢了！"
                    payload.reason == "draw" -> "和棋"
                    else -> if (winner == myColor) "恭喜你赢了！" else "你输了，再接再厉！"
                }
                showGameOverDialog = true
                saveGameRecord(
                    when {
                        winner == null -> GameResult.DRAW
                        winner == myColor -> GameResult.WIN
                        else -> GameResult.LOSE
                    }
                )
            }
            ChessWsEvent.DISCONNECTED -> {
                isConnected = false
            }
            ChessWsEvent.ERROR -> {
                connectionError = payload.message
            }
        }
    }

    /**
     * 回应对手的和棋请求
     */
    fun respondDraw(accept: Boolean) {
        drawRequestedByOpponent = false
        if (accept) {
            webSocketManager?.sendRespondDraw(true)
            // 后端会广播 gameOver(reason=draw)，本地等待该事件
        } else {
            webSocketManager?.sendRespondDraw(false)
        }
    }

    fun selectPosition(position: ChessPosition) {
        if (isGameOver || !isMyTurn || waitingForOpponent) return
        val piece = engine.pieceAt(position)
        if (piece != null && piece.color != myColor) {
            if (selectedPosition != null) {
                attemptMove(position)
            }
            return
        }
        if (piece != null) {
            if (piece.color != myColor) return
            if (selectedPosition == null) {
                selectedPosition = position
                validMoves = calculateValidMoves(position)
            } else if (selectedPosition == position) {
                selectedPosition = null
                validMoves = emptyList()
            } else {
                selectedPosition = position
                validMoves = calculateValidMoves(position)
            }
        } else {
            if (selectedPosition != null) {
                attemptMove(position)
            }
        }
    }

    private fun calculateValidMoves(position: ChessPosition): List<ChessPosition> {
        val moves = mutableListOf<ChessPosition>()
        for (y in 0 until 10) {
            for (x in 0 until 9) {
                val targetPos = ChessPosition(x = x, y = y)
                if (engine.isValidMove(position, targetPos)) {
                    moves.add(targetPos)
                }
            }
        }
        return moves
    }

    private fun attemptMove(position: ChessPosition) {
        val from = selectedPosition ?: return
        if (engine.isValidMove(from, position)) {
            webSocketManager?.sendMove(from.x, from.y, position.x, position.y)
            if (engine.movePiece(from, position)) {
                moveHistory = engine.moveHistory.toList()
                selectedPosition = null
                validMoves = emptyList()
                isMyTurn = false
                turnRemaining = null
                saveGameRecord(GameResult.ONGOING)
                checkGameState()
            }
        }
    }

    /**
     * 快照恢复重入：用服务端权威棋盘重建本地引擎
     * （gameState 全量同步的客户端侧兜底，仅 gameStart 携带 board 时触发）
     */
    private fun applyServerBoard(payload: ChessWsEventPayload) {
        engine.setupBoard()
        val pieces = ArrayList<ChessPiece>()
        for (p in payload.boardPieces) {
            val type = when (p.get("type")?.asString) {
                "king" -> ChessPieceType.KING
                "advisor" -> ChessPieceType.ADVISOR
                "bishop" -> ChessPieceType.ELEPHANT
                "knight" -> ChessPieceType.HORSE
                "rook" -> ChessPieceType.ROOK
                "cannon" -> ChessPieceType.CANNON
                "pawn" -> ChessPieceType.PAWN
                else -> continue
            }
            val color = if (p.get("color")?.asString == "black") ChessPieceColor.BLACK else ChessPieceColor.RED
            val x = p.get("x")?.asInt ?: continue
            val y = p.get("y")?.asInt ?: continue
            pieces.add(ChessPiece(type = type, color = color, position = ChessPosition(x, y)))
        }
        engine.loadPieces(pieces)
        when (payload.currentTurn) {
            "red" -> engine.setTurn(ChessPieceColor.RED)
            "black" -> engine.setTurn(ChessPieceColor.BLACK)
        }
        moveHistory = engine.moveHistory.toList()
        checkGameState()
    }

    private fun checkGameState() {
        isInCheck = engine.isInCheck(engine.currentTurn)
        if (engine.isCheckmate(engine.currentTurn)) {
            isGameOver = true
            winner = if (engine.currentTurn == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
            if (winner == myColor) {
                gameResultMessage = "恭喜你赢了！"
                saveGameRecord(GameResult.WIN)
            } else {
                gameResultMessage = "你输了，再接再厉！"
                saveGameRecord(GameResult.LOSE)
            }
            showGameOverDialog = true
        }
    }

    fun resign() {
        webSocketManager?.sendResign()
        isGameOver = true
        winner = if (myColor == ChessPieceColor.RED) ChessPieceColor.BLACK else ChessPieceColor.RED
        gameResultMessage = "你认输了"
        showGameOverDialog = true
        saveGameRecord(GameResult.LOSE)
    }

    fun requestDraw() {
        webSocketManager?.sendRequestDraw()
    }

    /**
     * 保存/更新棋谱记录（按 currentRecordId upsert）
     * - 每步走子后以 ONGOING 增量落库，中途退出或进程被杀也不丢失步数
     * - 终局时以最终结果覆盖更新，之后不再写入
     */
    private fun saveGameRecord(result: GameResult) {
        if (recordSaved) return
        if (result == GameResult.ONGOING && engine.moveHistory.isEmpty()) return
        if (result != GameResult.ONGOING) recordSaved = true
        val id = currentRecordId ?: UUID.randomUUID().toString().also { currentRecordId = it }
        val duration = System.currentTimeMillis() - gameStartTime
        val moveRecords = convertMovesToRecords(engine.moveHistory)
        val record = ChessGameRecord(
            id = id,
            date = gameStartTime,
            playerColor = myColor,
            aiDifficulty = -1,
            moves = moveRecords,
            result = result,
            totalMoves = moveRecords.size,
            duration = duration
        )
        if (recordManager.getRecords().any { it.id == id }) {
            recordManager.updateRecord(record)
        } else {
            recordManager.saveRecord(record)
        }
    }

    private fun convertMovesToRecords(moves: List<ChessMove>): List<ChessMoveRecord> {
        return moves.mapIndexed { index, move ->
            ChessMoveRecord(
                moveNumber = index + 1,
                fromX = move.from.x,
                fromY = move.from.y,
                toX = move.to.x,
                toY = move.to.y,
                pieceType = move.piece.type,
                pieceColor = move.piece.color,
                capturedPieceType = move.capturedPiece?.type,
                isCheck = false,
                timestamp = System.currentTimeMillis()
            )
        }
    }

    val currentTurnColor: ChessPieceColor
        get() = engine.currentTurn

    override fun onCleared() {
        super.onCleared()
        webSocketManager?.disconnect()
    }
}

// WebSocket 事件类型（由 ChessWebSocketManager 解析后端协议后映射）
enum class ChessWsEvent {
    CONNECTED, DISCONNECTED, JOINED, OPPONENT_JOINED, OPPONENT_LEFT,
    GAME_START, OPPONENT_MOVE, DRAW_REQUEST,
    DRAW_REJECTED, GAME_OVER, HOSTING, TURN_COUNTDOWN, ERROR
}

/**
 * 后端 chessHandler.js 协议事件载荷
 */
data class ChessWsEventPayload(
    val event: ChessWsEvent,
    val color: String? = null,        // joined: 本方颜色 red/black
    val playerId: String? = null,     // 事件来源玩家
    val fromX: Int = 0,
    val fromY: Int = 0,
    val toX: Int = 0,
    val toY: Int = 0,
    val currentTurn: String? = null,  // chessMove 广播后的行棋方
    val winner: String? = null,       // gameOver: red/black/null(和棋)
    val reason: String? = null,       // gameOver: resign/draw/checkmate
    val message: String? = null,      // error
    val boardPieces: List<JsonObject> = emptyList(), // gameStart(快照重入): 服务端权威棋盘
    val moveCount: Int = 0,           // gameStart(快照重入): 服务端已走步数
    val auto: Boolean = false,        // chessMove: 托管自动代走
    val hosting: Boolean = false,     // hosting: true=进入托管 false=重连交还
    val remaining: Int = 0            // turnCountdown: 本回合剩余秒数
)

class ChessWebSocketManager {
    companion object {
        private const val TAG = "ChessWebSocket"
        private const val CONNECTION_NAME = "chess"

        private const val MAX_RECONNECT_ATTEMPTS = 5
        private const val BASE_RECONNECT_DELAY_MS = 1000L
        private const val MAX_RECONNECT_DELAY_MS = 10000L
    }

    private var webSocket: WebSocket? = null
    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()

    // 重连所需的连接上下文
    private var roomId: String = ""
    private var playerId: String = ""
    private lateinit var onEvent: (ChessWsEventPayload) -> Unit
    private var manualClose = false
    private var reconnectAttempts = 0
    private val ticketScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob()
    )

    @Volatile
    var isConnected = false
        private set

    fun connect(roomId: String, playerId: String, onEvent: (ChessWsEventPayload) -> Unit) {
        this.roomId = roomId
        this.playerId = playerId
        this.onEvent = onEvent
        manualClose = false
        openSocketWithTicket()
    }

    /**
     * 每次建连/重连前换取一次性 ticket（30s 有效、单次消费）：
     * JWT 不进 URL/日志，ticket 即使出现在 query 也无法重放。
     * 取票被拒（如未登录）不自动重试；网络不可达则按退避重连。
     */
    private fun openSocketWithTicket() {
        ticketScope.launch {
            when (val r = com.example.healthme.ApiClient.fetchWsTicket()) {
                is com.example.healthme.ApiResult.Success -> openSocket(r.data)
                is com.example.healthme.ApiResult.Rejected ->
                    mainHandler.post { onEvent(ChessWsEventPayload(ChessWsEvent.ERROR, message = r.message)) }
                com.example.healthme.ApiResult.Unreachable -> {
                    mainHandler.post {
                        onEvent(ChessWsEventPayload(ChessWsEvent.ERROR, message = "无法获取连接凭证，请检查网络"))
                    }
                    if (!manualClose) scheduleReconnect()
                }
            }
        }
    }

    private fun openSocket(ticket: String) {
        // http(s) 服务器地址转换为 ws(s)，路径: /ws/chess/{roomId}?playerId={playerId}&ticket={ticket}
        // 地址由 ServerConfig 统一提供（debug=局域网，release=正式域名），房间状态在单实例内存中，必须固定同一实例
        val wsBase = com.example.healthme.ServerConfig.getPrimaryServerUrl()
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
            .trimEnd('/')
        val url = "$wsBase/ws/chess/$roomId?playerId=${Uri.encode(playerId)}&ticket=${Uri.encode(ticket)}"
        Log.d(TAG, "连接 WebSocket: $wsBase/ws/chess/$roomId?playerId=***&ticket=***")

        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnected = true
                reconnectAttempts = 0
                com.example.healthme.KeepAliveController.acquire(
                    com.example.healthme.MyApp.context, CONNECTION_NAME
                )
                mainHandler.post { onEvent(ChessWsEventPayload(ChessWsEvent.CONNECTED)) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val payload = parseMessage(text) ?: return
                mainHandler.post { onEvent(payload) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnected = false
                com.example.healthme.KeepAliveController.release(
                    com.example.healthme.MyApp.context, CONNECTION_NAME
                )
                mainHandler.post { onEvent(ChessWsEventPayload(ChessWsEvent.DISCONNECTED)) }
                // onClosed 是握手后的干净关闭（服务端主动解散房间等），不重连；异常断开走 onFailure
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket 连接失败", t)
                isConnected = false
                com.example.healthme.KeepAliveController.release(
                    com.example.healthme.MyApp.context, CONNECTION_NAME
                )
                mainHandler.post {
                    onEvent(ChessWsEventPayload(ChessWsEvent.ERROR, message = "连接服务器失败: ${t.message}"))
                }
                // 进程被冻结/网络抖动导致的失败：指数退避重连，恢复对局
                if (!manualClose) scheduleReconnect()
            }
        })
    }

    /**
     * 断线自动重连：指数退避（1s/2s/4s…封顶 10s），最多 5 次。
     * 房间状态保存在服务端内存，重连后由后端按 playerId 恢复席位。
     */
    private fun scheduleReconnect() {
        if (manualClose || reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
                Log.w(TAG, "重连次数已达上限，放弃重连")
            }
            return
        }
        val delay = (BASE_RECONNECT_DELAY_MS shl reconnectAttempts)
            .coerceAtMost(MAX_RECONNECT_DELAY_MS)
        reconnectAttempts++
        Log.i(TAG, "第 $reconnectAttempts 次重连将在 ${delay}ms 后发起")
        mainHandler.postDelayed({
            // 旧 ticket 已消费/过期，重连必须重新取票
            if (!manualClose && !isConnected) openSocketWithTicket()
        }, delay)
    }

    /**
     * 解析后端消息（格式: { type, data }），映射为客户端事件
     */
    private fun parseMessage(text: String): ChessWsEventPayload? {
        return try {
            val json = JsonParser.parseString(text).asJsonObject
            val type = json.get("type")?.asString ?: return null
            val data = json.getAsJsonObject("data")
            when (type) {
                "joined" -> ChessWsEventPayload(
                    ChessWsEvent.JOINED,
                    color = data?.get("color")?.asString
                )
                "playerJoined" -> ChessWsEventPayload(
                    ChessWsEvent.OPPONENT_JOINED,
                    playerId = data?.get("playerId")?.asString
                )
                "playerLeft" -> ChessWsEventPayload(
                    ChessWsEvent.OPPONENT_LEFT,
                    playerId = data?.get("playerId")?.asString
                )
                "gameStart" -> {
                    val piecesArr = data?.getAsJsonObject("board")?.getAsJsonArray("pieces")
                    val boardPieces = if (piecesArr != null) {
                        (0 until piecesArr.size()).map { piecesArr.get(it).asJsonObject }
                    } else emptyList()
                    ChessWsEventPayload(
                        ChessWsEvent.GAME_START,
                        currentTurn = data?.get("currentTurn")?.asString,
                        boardPieces = boardPieces,
                        moveCount = data?.get("moveCount")?.asInt ?: 0
                    )
                }
                "chessMove" -> {
                    val from = data?.getAsJsonObject("from")
                    val to = data?.getAsJsonObject("to")
                    ChessWsEventPayload(
                        ChessWsEvent.OPPONENT_MOVE,
                        playerId = data?.get("playerId")?.asString,
                        fromX = from?.get("x")?.asInt ?: 0,
                        fromY = from?.get("y")?.asInt ?: 0,
                        toX = to?.get("x")?.asInt ?: 0,
                        toY = to?.get("y")?.asInt ?: 0,
                        currentTurn = data?.get("currentTurn")?.asString,
                        auto = data?.get("auto")?.asBoolean ?: false
                    )
                }
                "hosting" -> ChessWsEventPayload(
                    ChessWsEvent.HOSTING,
                    playerId = data?.get("playerId")?.asString,
                    hosting = data?.get("hosting")?.asBoolean ?: false
                )
                "turnCountdown" -> ChessWsEventPayload(
                    ChessWsEvent.TURN_COUNTDOWN,
                    currentTurn = data?.get("currentTurn")?.asString,
                    remaining = data?.get("remaining")?.asInt ?: 0
                )
                "gameOver" -> ChessWsEventPayload(
                    ChessWsEvent.GAME_OVER,
                    playerId = data?.get("resignedPlayer")?.asString,
                    winner = data?.get("winner")?.takeIf { !it.isJsonNull }?.asString,
                    reason = data?.get("reason")?.asString
                )
                "drawRequest" -> ChessWsEventPayload(
                    ChessWsEvent.DRAW_REQUEST,
                    playerId = data?.get("playerId")?.asString
                )
                "drawRejected" -> ChessWsEventPayload(
                    ChessWsEvent.DRAW_REJECTED,
                    playerId = data?.get("playerId")?.asString
                )
                "error" -> ChessWsEventPayload(
                    ChessWsEvent.ERROR,
                    message = json.get("message")?.asString
                )
                // gameState / playerReady 等事件当前客户端不消费
                else -> null
            }
        } catch (e: Exception) {
            Log.e(TAG, "解析消息失败: $text", e)
            null
        }
    }

    /**
     * 发送协议消息: { type, payload }
     */
    private fun send(type: String, payload: Map<String, Any?>) {
        val ws = webSocket ?: return
        if (!isConnected) return
        val obj = JsonObject()
        obj.addProperty("type", type)
        obj.add("payload", gson.toJsonTree(payload))
        ws.send(obj.toString())
    }

    fun sendReady(ready: Boolean) {
        send("playerReady", mapOf("ready" to ready))
    }

    fun sendMove(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        send("chessMove", mapOf("fromX" to fromX, "fromY" to fromY, "toX" to toX, "toY" to toY))
    }

    fun sendResign() {
        send("chessResign", emptyMap())
    }

    fun sendRequestDraw() {
        send("requestDraw", emptyMap())
    }

    fun sendRespondDraw(accept: Boolean) {
        send("respondDraw", mapOf("accept" to accept))
    }

    fun disconnect() {
        manualClose = true
        reconnectAttempts = 0
        webSocket?.close(1000, "leave")
        webSocket = null
        isConnected = false
    }
}
