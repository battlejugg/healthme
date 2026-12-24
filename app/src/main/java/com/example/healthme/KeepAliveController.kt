package com.example.healthme

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.ServiceCompat
import android.content.pm.ServiceInfo

/**
 * 联机对局保活控制器。
 *
 * 联机游戏（象棋/掼蛋/24分）的 WebSocket 长连接在进程退到后台后，
 * 会被 LMKD/厂商冻结策略优先回收，导致掉线误伤。
 * 方案：对局期间以「前台服务」把进程合法提升到 SERVICE 层级（adj 3–5），
 * 对局结束（所有连接释放）立即停止服务，不常驻、不骚扰用户。
 *
 * 用法：连接建立时 acquire(name)，断开时 release(name)。
 * 以引用计数聚合，多个对局并存时只起一个前台服务。
 */
object KeepAliveController {
    private const val TAG = "KeepAlive"

    const val CHANNEL_ID = "game_connection"
    const val NOTIFICATION_ID = 1001

    private val lock = Any()
    private val activeConnections = mutableSetOf<String>()
    // 服务启动/停止统一投递到主线程：startForegroundService 的 5s 超时按主线程
    // 处理 Service 消息计，从 OkHttp 线程直接调用会在主线程繁忙（联机首帧渲染）时
    // 超时崩溃；且与 release 的 stopService 存在启动竞态
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    // 服务是否已完成 startForeground：未就绪时 release 不得 stopService
    // （启动挂起期间被 stop 会触发 ForegroundServiceDidNotStartInTimeException），
    // 改由服务 onStartCommand 末尾发现无活跃连接时自行 stopSelf
    @Volatile
    internal var serviceReady = false

    /** 当前是否有活跃对局连接（供内存策略判断是否收缩缓存） */
    fun hasActiveConnections(): Boolean = synchronized(lock) { activeConnections.isNotEmpty() }

    /** 登记一路活跃连接；首路连接时启动前台服务 */
    fun acquire(context: Context, name: String) {
        val start: Boolean
        synchronized(lock) {
            start = activeConnections.isEmpty()
            activeConnections.add(name)
        }
        Log.d(TAG, "acquire($name)，活跃连接=${activeConnections}")
        if (start) {
            val app = context.applicationContext
            mainHandler.post {
                serviceReady = false
                try {
                    ContextCompat.startForegroundService(
                        app,
                        Intent(app, GameForegroundService::class.java)
                    )
                } catch (e: Exception) {
                    // Android 12+ 后台启动前台服务受限：连接本身不受影响，仅失去层级提升
                    Log.w(TAG, "启动前台服务失败（可能处于后台启动限制）", e)
                }
            }
        }
    }

    /** 注销一路连接；全部释放后停止前台服务 */
    fun release(context: Context, name: String) {
        val stop: Boolean
        synchronized(lock) {
            activeConnections.remove(name)
            stop = activeConnections.isEmpty()
        }
        Log.d(TAG, "release($name)，活跃连接=${activeConnections}")
        if (stop) {
            val app = context.applicationContext
            mainHandler.post {
                if (!serviceReady) return@post // 服务尚未就绪：由其 onStartCommand 自行 stopSelf
                try {
                    app.stopService(Intent(app, GameForegroundService::class.java))
                } catch (e: Exception) {
                    Log.w(TAG, "停止前台服务失败", e)
                }
            }
        }
    }
}

/**
 * 承载联机对局长连接的前台服务。
 * 通知为 LOW 优先级（无声音、无横幅），仅在联机对局期间存在。
 */
class GameForegroundService : Service() {

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notification = NotificationCompat.Builder(this, KeepAliveController.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("联机对局进行中")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    android.app.PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        // Android 14+ 必须显式声明 FGS 类型；specialUse 对应"实时联机对局保活"
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, KeepAliveController.NOTIFICATION_ID, notification, type)
        KeepAliveController.serviceReady = true
        // 启动挂起期间连接已全部释放：立即自停（release 对未就绪服务不下发 stopService）
        if (!KeepAliveController.hasActiveConnections()) {
            stopSelf()
        }
        // 被系统回收后不自动重建：重建时已无对局上下文，由下次 acquire 重新拉起
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        KeepAliveController.serviceReady = false
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(KeepAliveController.CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        KeepAliveController.CHANNEL_ID,
                        "联机对局",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "联机游戏进行期间保持连接稳定"
                        setShowBadge(false)
                    }
                )
            }
        }
    }
}
