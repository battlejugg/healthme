package com.example.healthme

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.play.core.splitinstall.SplitInstallManager
import com.google.android.play.core.splitinstall.SplitInstallManagerFactory
import com.google.android.play.core.splitinstall.SplitInstallRequest
import com.google.android.play.core.splitinstall.SplitInstallStateUpdatedListener
import com.google.android.play.core.splitinstall.model.SplitInstallSessionStatus

/**
 * 象棋模块安装状态
 */
enum class ChessModuleInstallStatus {
    INSTALLED,      // 已安装
    NOT_INSTALLED,  // 未安装
    INSTALLING,     // 安装中
    DOWNLOADING,    // 下载中
    FAILED          // 安装失败
}

/**
 * 象棋模块管理器
 * 管理 Dynamic Feature Module 的按需下载和安装
 *
 * 注意：本类必须位于 base 模块，因为安装流程发生在模块下载之前，
 * 此时 chess 动态特性模块的代码尚不可用。
 */
object ChessModuleManager {
    const val MODULE_NAME = "chess"

    private var installManager: SplitInstallManager? = null
    private var sessionId: Int = -1

    /**
     * 检查模块是否已安装
     */
    fun isModuleInstalled(context: Context): Boolean {
        val manager = SplitInstallManagerFactory.create(context)
        return manager.installedModules.contains(MODULE_NAME)
    }

    /**
     * 获取当前安装状态
     */
    fun getInstallStatus(context: Context): ChessModuleInstallStatus {
        val manager = SplitInstallManagerFactory.create(context)
        return when {
            manager.installedModules.contains(MODULE_NAME) -> ChessModuleInstallStatus.INSTALLED
            else -> ChessModuleInstallStatus.NOT_INSTALLED
        }
    }

    /**
     * 请求安装模块
     */
    fun requestInstall(
        context: Context,
        onStatusUpdate: (ChessModuleInstallStatus, Float) -> Unit
    ) {
        val manager = SplitInstallManagerFactory.create(context)
        installManager = manager

        val request = SplitInstallRequest.newBuilder()
            .addModule(MODULE_NAME)
            .build()

        val listener = SplitInstallStateUpdatedListener { state ->
            when (state.status()) {
                SplitInstallSessionStatus.DOWNLOADING -> {
                    val progress = if (state.totalBytesToDownload() > 0) {
                        state.bytesDownloaded().toFloat() / state.totalBytesToDownload()
                    } else 0f
                    onStatusUpdate(ChessModuleInstallStatus.DOWNLOADING, progress)
                }
                SplitInstallSessionStatus.INSTALLING -> {
                    onStatusUpdate(ChessModuleInstallStatus.INSTALLING, 1f)
                }
                SplitInstallSessionStatus.INSTALLED -> {
                    onStatusUpdate(ChessModuleInstallStatus.INSTALLED, 1f)
                }
                SplitInstallSessionStatus.FAILED -> {
                    onStatusUpdate(ChessModuleInstallStatus.FAILED, 0f)
                }
                SplitInstallSessionStatus.CANCELED -> {
                    onStatusUpdate(ChessModuleInstallStatus.NOT_INSTALLED, 0f)
                }
                else -> {}
            }
            sessionId = state.sessionId()
        }

        manager.registerListener(listener)

        manager.startInstall(request)
            .addOnFailureListener { e ->
                onStatusUpdate(ChessModuleInstallStatus.FAILED, 0f)
            }
    }

    /**
     * 请求卸载模块
     */
    fun requestUninstall(context: Context) {
        val manager = SplitInstallManagerFactory.create(context)
        val moduleNames = listOf(MODULE_NAME)
        manager.deferredUninstall(moduleNames)
    }
}

/**
 * 模块安装界面
 * 当用户点击象棋游戏但模块未安装时显示
 */
@Composable
fun ChessModuleInstallScreen(
    onInstalled: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var installStatus by remember { mutableStateOf(ChessModuleInstallStatus.NOT_INSTALLED) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // 本次会话内完成安装时为 true：需重建 Activity，
    // 让导航图在模块类可加载后重新构建（反射注册才能成功）
    var installedThisSession by remember { mutableStateOf(false) }

    // 检查是否已安装
    LaunchedEffect(Unit) {
        if (ChessModuleManager.isModuleInstalled(context)) {
            installStatus = ChessModuleInstallStatus.INSTALLED
            onInstalled()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("象棋游戏") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "象棋游戏",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "中国象棋 - 单机/联网对战",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(48.dp))

            when (installStatus) {
                ChessModuleInstallStatus.NOT_INSTALLED -> {
                    // 未安装 - 显示安装按钮
                    Text(
                        text = "📦",
                        fontSize = 48.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "需要下载象棋模块（约 2MB）",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            installStatus = ChessModuleInstallStatus.DOWNLOADING
                            ChessModuleManager.requestInstall(context) { status, progress ->
                                installStatus = status
                                downloadProgress = progress
                                if (status == ChessModuleInstallStatus.INSTALLED) {
                                    installedThisSession = true
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("下载安装", fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("返回", fontSize = 16.sp)
                    }
                }

                ChessModuleInstallStatus.DOWNLOADING -> {
                    // 下载中
                    CircularProgressIndicator(
                        modifier = Modifier.size(64.dp),
                        progress = downloadProgress
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "正在下载... ${(downloadProgress * 100).toInt()}%",
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = downloadProgress,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ChessModuleInstallStatus.INSTALLING -> {
                    // 安装中
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(text = "正在安装...", fontSize = 16.sp)
                }

                ChessModuleInstallStatus.INSTALLED -> {
                    // 已安装
                    Text(
                        text = "✅",
                        fontSize = 48.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(text = "安装完成！", fontSize = 16.sp)
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            if (installedThisSession) {
                                // 模块在本次会话内刚安装完成，导航图构建时其类尚不可用。
                                // 重建 Activity 使导航图重新构建，反射注册象棋路由。
                                val activity = context as? android.app.Activity
                                activity?.recreate()
                            } else {
                                onInstalled()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("开始游戏", fontSize = 16.sp)
                    }
                }

                ChessModuleInstallStatus.FAILED -> {
                    // 安装失败
                    Text(
                        text = "❌",
                        fontSize = 48.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = errorMessage ?: "下载失败，请重试",
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            errorMessage = null
                            installStatus = ChessModuleInstallStatus.DOWNLOADING
                            ChessModuleManager.requestInstall(context) { status, progress ->
                                installStatus = status
                                downloadProgress = progress
                                if (status == ChessModuleInstallStatus.FAILED) {
                                    errorMessage = "网络连接失败，请检查网络后重试"
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("重新下载", fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("返回", fontSize = 16.sp)
                    }
                }
            }
        }
    }
}
