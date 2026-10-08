package com.example.healthme

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavController, userId: Int) {
    var serverUrl by remember { mutableStateOf(ServerConfig.getServerUrl()) }
    var showMessage by remember { mutableStateOf(false) }
    var messageText by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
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
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "服务器配置",
                style = MaterialTheme.typography.titleLarge
            )

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("服务器地址") },
                placeholder = { Text("http://192.168.1.100:9090") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true
            )

            Text(
                text = "提示：外部设备需要输入服务器的公网 IP 或域名，例如：http://your-domain.com:9090",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    if (ServerConfig.isValidUrl(serverUrl)) {
                        ServerConfig.setServerUrl(serverUrl)
                        messageText = "服务器地址已保存"
                        isError = false
                        showMessage = true
                    } else {
                        messageText = "请输入有效的服务器地址（以 http:// 或 https:// 开头）"
                        isError = true
                        showMessage = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("保存配置")
            }

            if (showMessage) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isError)
                            MaterialTheme.colorScheme.errorContainer
                        else
                            MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Text(
                        text = messageText,
                        modifier = Modifier.padding(16.dp),
                        color = if (isError)
                            MaterialTheme.colorScheme.onErrorContainer
                        else
                            MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "当前配置",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "服务器地址：${ServerConfig.getServerUrl()}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // ===== 后台保活：降低联机对局被系统查杀/冻结的概率 =====
            KeepAliveSection()
        }
    }
}

/**
 * 后台保活设置区：
 * 1) 通知权限——联机对局期间以前台服务提升进程优先级，需要通知展示
 * 2) 电池优化白名单——规避厂商/系统的后台冻结策略
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeepAliveSection() {
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(currentNotificationPermission(context)) }
    var batteryUnrestricted by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }

    // 从系统设置页返回（ON_RESUME）后重新读取权限/白名单状态
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                notificationsGranted = currentNotificationPermission(context)
                batteryUnrestricted = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsGranted = granted }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "后台保活",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "联机对局时 App 会以前台服务保持连接，减少被系统清理；以下开关可提高稳定性。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 通知权限（Android 13+ 运行时申请；低版本前台服务通知无需该权限）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ListItem(
                headlineContent = { Text("对局通知权限") },
                supportingContent = {
                    Text(if (notificationsGranted) "已开启" else "未开启：联机保活服务无法显示，可能被系统限制")
                },
                trailingContent = {
                    if (!notificationsGranted) {
                        Button(onClick = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) { Text("开启") }
                    }
                }
            )
        }

        // 电池优化白名单
        ListItem(
            headlineContent = { Text("忽略电池优化") },
            supportingContent = {
                Text(if (batteryUnrestricted) "已加入白名单，后台连接更稳定" else "未加入：息屏后台可能被冻结导致对局掉线")
            },
            trailingContent = {
                if (!batteryUnrestricted) {
                    Button(onClick = { requestIgnoreBatteryOptimizations(context) }) { Text("设置") }
                }
            }
        )
    }
}

private fun currentNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else true
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestIgnoreBatteryOptimizations(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        )
    } catch (e: Exception) {
        // 部分定制 ROM 不支持直接弹窗，退回电池优化列表页
        try {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e2: Exception) {
            android.util.Log.w("SettingsScreen", "无法打开电池优化设置", e2)
        }
    }
}
