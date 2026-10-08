package com.example.healthme.features
import com.example.healthme.ApiResult

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.healthme.auth.AccountSecurityApiClient
import com.example.healthme.auth.TokenStore
import com.google.gson.JsonObject
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date

/**
 * 账号安全中心：修改密码 / 登录设备管理 / 注销账号。
 *
 * 改密与注销都会撤销全部会话（含当前设备），成功后 clear token 并回登录页；
 * 未登录后端账号（本地兜底登录）时整页显示离线提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSecurityScreen(onBack: () -> Unit, onNeedRelogin: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var loggedIn by remember { mutableStateOf(TokenStore.hasToken()) }

    // 修改密码表单
    var curPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var changingPwd by remember { mutableStateOf(false) }

    // 设备列表
    var devices by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var devicesLoading by remember { mutableStateOf(false) }
    var devicesError by remember { mutableStateOf("") }

    // 注销
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deletePwd by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }

    suspend fun loadDevices() {
        if (!TokenStore.hasToken()) return
        devicesLoading = true
        when (val r = AccountSecurityApiClient.fetchDevices()) {
            is ApiResult.Success -> {
                devicesError = ""
                devices = r.data
            }
            is ApiResult.Rejected -> devicesError = r.message
            ApiResult.Unreachable -> devicesError = "无法连接服务器，请检查网络"
        }
        devicesLoading = false
    }

    LaunchedEffect(Unit) {
        loggedIn = TokenStore.hasToken()
        loadDevices()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.primary, tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.White)
                    }
                    Text(
                        "账号安全",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (!loggedIn) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "请使用手机号登录后端账号后管理账号安全",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // ── 修改密码 ──────────────────────────────
                SectionCard(title = "修改密码", icon = Icons.Default.Lock) {
                    Text(
                        "修改成功后所有设备（包括本机）都需要重新登录",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = curPwd,
                        onValueChange = { curPwd = it },
                        label = { Text("当前密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newPwd,
                        onValueChange = { newPwd = it },
                        label = { Text("新密码（至少 6 位）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmPwd,
                        onValueChange = { confirmPwd = it },
                        label = { Text("确认新密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            when {
                                curPwd.isEmpty() -> scope.launch {
                                    snackbarHostState.showSnackbar("请输入当前密码")
                                }
                                newPwd.length < 6 -> scope.launch {
                                    snackbarHostState.showSnackbar("新密码至少 6 位")
                                }
                                newPwd != confirmPwd -> scope.launch {
                                    snackbarHostState.showSnackbar("两次输入的新密码不一致")
                                }
                                else -> scope.launch {
                                    changingPwd = true
                                    when (val r = AccountSecurityApiClient.changePassword(curPwd, newPwd)) {
                                        is ApiResult.Success -> {
                                            TokenStore.clear()
                                            snackbarHostState.showSnackbar("密码修改成功，请重新登录")
                                            onNeedRelogin()
                                        }
                                        is ApiResult.Rejected ->
                                            snackbarHostState.showSnackbar("修改失败：${r.message}")
                                        ApiResult.Unreachable ->
                                            snackbarHostState.showSnackbar("无法连接服务器，修改失败")
                                    }
                                    changingPwd = false
                                }
                            }
                        },
                        enabled = !changingPwd && !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (changingPwd) "修改中…" else "修改密码")
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── 登录设备 ──────────────────────────────
                SectionCard(
                    title = "登录设备",
                    icon = Icons.Default.Computer,
                    trailing = {
                        IconButton(onClick = { scope.launch { loadDevices() } }, enabled = !devicesLoading) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                    }
                ) {
                    if (devicesError.isNotEmpty()) {
                        Text(
                            devicesError,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (devicesLoading && devices.isEmpty()) {
                        Text("加载中…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (devices.isEmpty()) {
                        Text("暂无登录设备记录", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        devices.forEach { d ->
                            DeviceRow(
                                device = d,
                                onRevoke = { deviceId ->
                                    scope.launch {
                                        busy = true
                                        when (val r = AccountSecurityApiClient.revokeDevice(deviceId)) {
                                            is ApiResult.Success -> {
                                                snackbarHostState.showSnackbar("设备已下线")
                                                loadDevices()
                                            }
                                            is ApiResult.Rejected ->
                                                snackbarHostState.showSnackbar("下线失败：${r.message}")
                                            ApiResult.Unreachable ->
                                                snackbarHostState.showSnackbar("无法连接服务器")
                                        }
                                        busy = false
                                    }
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── 注销账号 ──────────────────────────────
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "注销账号",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "注销后账号将无法登录，手机号也不能重新注册。积分、健康数据等将保留在服务器用于审计，不可恢复。",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                deletePwd = ""
                                showDeleteDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("注销账号")
                        }
                    }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    // 注销：第一步输入密码
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("注销账号") },
            text = {
                Column {
                    Text("请输入当前密码以确认身份", fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = deletePwd,
                        onValueChange = { deletePwd = it },
                        label = { Text("当前密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (deletePwd.isEmpty()) {
                            scope.launch { snackbarHostState.showSnackbar("请输入当前密码") }
                        } else {
                            showDeleteDialog = false
                            showDeleteConfirm = true
                        }
                    }
                ) { Text("下一步") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }

    // 注销：第二步最终确认
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("确认注销？") },
            text = { Text("注销后该账号将无法登录，且不可恢复。确定继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            deleting = true
                            when (val r = AccountSecurityApiClient.deleteAccount(deletePwd)) {
                                is ApiResult.Success -> {
                                    TokenStore.clear()
                                    snackbarHostState.showSnackbar("账号已注销")
                                    onNeedRelogin()
                                }
                                is ApiResult.Rejected ->
                                    snackbarHostState.showSnackbar("注销失败：${r.message}")
                                ApiResult.Unreachable ->
                                    snackbarHostState.showSnackbar("无法连接服务器，注销失败")
                            }
                            deleting = false
                        }
                    }
                ) { Text(if (deleting) "注销中…" else "确认注销") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (trailing != null) trailing()
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun DeviceRow(device: JsonObject, onRevoke: (String) -> Unit) {
    fun str(f: String) = device.get(f)?.takeIf { !it.isJsonNull }?.asString ?: ""
    val deviceId = str("deviceId")
    val name = str("deviceName").ifBlank { "未知设备" }
    val ip = str("ip")
    val ts = device.get("lastLoginAt")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
    val time = if (ts > 0) SimpleDateFormat("yyyy-MM-dd HH:mm").format(Date(ts)) else "—"
    val isCurrent = device.get("isCurrent")?.takeIf { !it.isJsonNull }?.asBoolean ?: false

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (isCurrent) {
                AssistChip(onClick = {}, label = { Text("当前设备", fontSize = 11.sp) })
            } else {
                TextButton(onClick = { onRevoke(deviceId) }) { Text("下线", fontSize = 13.sp) }
            }
        }
        Text(
            "最近登录：$time" + if (ip.isNotEmpty()) " · IP：$ip" else "",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Divider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
