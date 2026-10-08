package com.example.healthme

import android.app.Activity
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
import com.google.android.play.core.splitinstall.SplitInstallManagerFactory
import com.google.android.play.core.splitinstall.SplitInstallRequest
import com.google.android.play.core.splitinstall.SplitInstallStateUpdatedListener
import com.google.android.play.core.splitinstall.model.SplitInstallSessionStatus

/**
 * 聚合功能模块（features）安装状态
 */
enum class FeaturesModuleInstallStatus {
    INSTALLED,      // 已安装
    NOT_INSTALLED,  // 未安装
    INSTALLING,     // 安装中
    DOWNLOADING,    // 下载中
    FAILED          // 安装失败
}

/**
 * 聚合功能模块管理器（积分 / 消息 / 周报 / 云同步 / 账号安全 / 管理后台）
 * 管理 Dynamic Feature Module 的按需下载和安装
 *
 * 注意：本类必须位于 base 模块，因为安装流程发生在模块下载之前，
 * 此时 features 动态特性模块的代码尚不可用。
 */
object FeaturesModuleManager {
    const val MODULE_NAME = "features"

    /**
     * 检查模块是否可用。
     * features 为 install-time 模块（随 APK 一起安装），SplitInstallManager 不报告
     * install-time 模块的安装状态，因此以模块类能否加载作为判据。
     */
    fun isModuleInstalled(context: Context): Boolean {
        return try {
            Class.forName("com.example.healthme.features.FeaturesNavHostKt")
            true
        } catch (e: ClassNotFoundException) {
            false
        }
    }

    /**
     * 请求安装模块
     */
    fun requestInstall(
        context: Context,
        onStatusUpdate: (FeaturesModuleInstallStatus, Float) -> Unit
    ) {
        val manager = SplitInstallManagerFactory.create(context)

        val request = SplitInstallRequest.newBuilder()
            .addModule(MODULE_NAME)
            .build()

        val listener = SplitInstallStateUpdatedListener { state ->
            when (state.status()) {
                SplitInstallSessionStatus.DOWNLOADING -> {
                    val progress = if (state.totalBytesToDownload() > 0) {
                        state.bytesDownloaded().toFloat() / state.totalBytesToDownload()
                    } else 0f
                    onStatusUpdate(FeaturesModuleInstallStatus.DOWNLOADING, progress)
                }
                SplitInstallSessionStatus.INSTALLING -> {
                    onStatusUpdate(FeaturesModuleInstallStatus.INSTALLING, 1f)
                }
                SplitInstallSessionStatus.INSTALLED -> {
                    onStatusUpdate(FeaturesModuleInstallStatus.INSTALLED, 1f)
                }
                SplitInstallSessionStatus.FAILED -> {
                    onStatusUpdate(FeaturesModuleInstallStatus.FAILED, 0f)
                }
                SplitInstallSessionStatus.CANCELED -> {
                    onStatusUpdate(FeaturesModuleInstallStatus.NOT_INSTALLED, 0f)
                }
                else -> {}
            }
        }

        manager.registerListener(listener)

        manager.startInstall(request)
            .addOnFailureListener {
                onStatusUpdate(FeaturesModuleInstallStatus.FAILED, 0f)
            }
    }
}

/**
 * features 模块安装界面
 * 当用户点击积分/消息/周报/云同步/账号安全/管理后台但模块未安装时显示
 */
@Composable
fun FeaturesModuleInstallScreen(
    onInstalled: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var installStatus by remember { mutableStateOf(FeaturesModuleInstallStatus.NOT_INSTALLED) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // 本次会话内完成安装时为 true：需重建 Activity，
    // 让导航图在模块类可加载后重新构建（反射注册才能成功）
    var installedThisSession by remember { mutableStateOf(false) }

    // 检查是否已安装
    LaunchedEffect(Unit) {
        if (FeaturesModuleManager.isModuleInstalled(context)) {
            installStatus = FeaturesModuleInstallStatus.INSTALLED
            onInstalled()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("健康与账户功能") },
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
                text = "健康与账户功能",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "积分 / 消息通知 / 健康周报 / 云同步 / 账号安全 / 管理后台",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(48.dp))

            when (installStatus) {
                FeaturesModuleInstallStatus.NOT_INSTALLED -> {
                    Text(
                        text = "📦",
                        fontSize = 48.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "需要下载功能模块",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            installStatus = FeaturesModuleInstallStatus.DOWNLOADING
                            FeaturesModuleManager.requestInstall(context) { status, progress ->
                                installStatus = status
                                downloadProgress = progress
                                if (status == FeaturesModuleInstallStatus.INSTALLED) {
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

                FeaturesModuleInstallStatus.DOWNLOADING -> {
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

                FeaturesModuleInstallStatus.INSTALLING -> {
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(text = "正在安装...", fontSize = 16.sp)
                }

                FeaturesModuleInstallStatus.INSTALLED -> {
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
                                // 重建 Activity 使导航图重新构建，反射注册 features 路由。
                                val activity = context as? Activity
                                activity?.recreate()
                            } else {
                                onInstalled()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("进入功能", fontSize = 16.sp)
                    }
                }

                FeaturesModuleInstallStatus.FAILED -> {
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
                            installStatus = FeaturesModuleInstallStatus.DOWNLOADING
                            FeaturesModuleManager.requestInstall(context) { status, progress ->
                                installStatus = status
                                downloadProgress = progress
                                if (status == FeaturesModuleInstallStatus.FAILED) {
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
