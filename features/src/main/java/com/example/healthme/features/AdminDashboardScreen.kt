package com.example.healthme.features
import com.example.healthme.ApiResult
import com.example.healthme.PointsApiClient
import com.example.healthme.AdminApiClient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.healthme.auth.TokenStore
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

/**
 * 管理后台：用户管理 / 交费总览 / 封禁管理 / 积分调整 / 系统公告 五页签
 * 数据来源为后端 /api/v1/admin/ 系列接口（requireAdmin）；非管理员或离线时显示提示
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }

    val allowed = TokenStore.hasToken() && TokenStore.isAdmin()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.primary, tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.White)
                    }
                    Text(
                        "管理后台",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    ) { padding ->
        if (!allowed) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (!TokenStore.hasToken()) "需要联网登录后端账号" else "当前账号不是管理员",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Scaffold
        }

        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf("用户", "交费", "封禁", "积分", "公告").forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            val notify: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            when (tab) {
                0 -> UsersTab(notify)
                1 -> PaymentsTab(notify)
                2 -> BansTab(notify)
                3 -> AdjustTab(notify)
                4 -> AnnounceTab(notify)
            }
        }
    }
}

private fun JsonObject.str(key: String): String =
    get(key)?.let { if (it.isJsonNull) "" else it.asString } ?: ""

private fun JsonObject.int(key: String, default: Int = 0): Int =
    get(key)?.let { if (it.isJsonNull) default else it.asInt } ?: default

private fun JsonObject.has(key: String): Boolean =
    has(key) && !get(key).isJsonNull

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, modifier = Modifier.weight(1f), fontSize = 13.sp)
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}

// ── 用户管理 ─────────────────────────────────────────────────
@Composable
private fun UsersTab(notify: (String) -> Unit) {
    var keyword by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var total by remember { mutableStateOf(0) }
    var users by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableStateOf(0) }
    var adjustTarget by remember { mutableStateOf<JsonObject?>(null) }
    val scope = rememberCoroutineScope()

    val myId = TokenStore.getServerUserId()

    LaunchedEffect(refresh, page) {
        loading = true
        error = ""
        when (val r = AdminApiClient.fetchUsers(page, 20, keyword.trim())) {
            is ApiResult.Success -> {
                val data = r.data.getAsJsonObject("data")
                total = data.int("total")
                val arr = data.getAsJsonArray("list")
                users = arr?.map { it.asJsonObject } ?: emptyList()
            }
            is ApiResult.Rejected -> error = r.message
            ApiResult.Unreachable -> error = "无法连接服务器"
        }
        loading = false
    }

    fun patch(u: JsonObject, field: String, value: Int) {
        scope.launch {
            when (val r = AdminApiClient.patchUser(u.int("id"), field, value)) {
                is ApiResult.Success -> { notify(r.data.str("message").ifEmpty { "已更新" }); refresh++ }
                is ApiResult.Rejected -> notify(r.message)
                ApiResult.Unreachable -> notify("无法连接服务器")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                placeholder = { Text("搜索手机号/昵称") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { page = 1; refresh++ }) { Text("搜索") }
        }
        if (loading && users.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (error.isNotEmpty() && users.isEmpty()) {
            ErrorBanner(error) { refresh++ }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(users, key = { it.int("id") }) { u ->
                    val uid = u.int("id")
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { adjustTarget = u }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${u.str("nickname")} (#$uid)",
                                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${u.int("balance")} 分", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                            }
                            Text(u.str("phone") + " · 注册于 " + u.str("createdAt").take(10), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ToggleChip("受限", u.int("isRestricted") == 1) { patch(u, "isRestricted", if (u.int("isRestricted") == 1) 0 else 1) }
                                ToggleChip("会员", u.int("isPaidUser") == 1) { patch(u, "isPaidUser", if (u.int("isPaidUser") == 1) 0 else 1) }
                                ToggleChip("管理员", u.int("isAdmin") == 1) {
                                    val off = u.int("isAdmin") == 1
                                    if (off && uid == myId) {
                                        notify("不能取消自己的管理员权限")
                                    } else {
                                        patch(u, "isAdmin", if (off) 0 else 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            PagerRow(page = page, total = total, pageSize = 20, onPage = { page = it })
        }
    }

    adjustTarget?.let { target ->
        AdjustDialog(
            title = "积分调整 · ${target.str("nickname")}",
            userId = target.int("id"),
            currentBalance = target.int("balance"),
            onDismiss = { adjustTarget = null },
            onDone = { notify(it); adjustTarget = null; refresh++ }
        )
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp) },
        leadingIcon = {
            Icon(
                if (on) Icons.Default.CheckCircle else Icons.Default.Cancel,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
        }
    )
}

@Composable
private fun PagerRow(page: Int, total: Int, pageSize: Int, onPage: (Int) -> Unit) {
    val pages = ((total + pageSize - 1) / pageSize).coerceAtLeast(1)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { if (page > 1) onPage(page - 1) }, enabled = page > 1) { Text("上一页") }
        Text("第 $page/$pages 页 · 共 $total 条", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { if (page < pages) onPage(page + 1) }, enabled = page < pages) { Text("下一页") }
    }
}

// ── 交费总览 ─────────────────────────────────────────────────
@Composable
private fun PaymentsTab(notify: (String) -> Unit) {
    var page by remember { mutableStateOf(1) }
    var total by remember { mutableStateOf(0) }
    var rows by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh, page) {
        loading = true
        error = ""
        when (val r = AdminApiClient.fetchPayments(page)) {
            is ApiResult.Success -> {
                val data = r.data.getAsJsonObject("data")
                total = data.int("total")
                val arr = data.getAsJsonArray("list")
                rows = arr?.map { it.asJsonObject } ?: emptyList()
            }
            is ApiResult.Rejected -> error = r.message
            ApiResult.Unreachable -> error = "无法连接服务器"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        if (loading && rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (error.isNotEmpty() && rows.isEmpty()) {
            ErrorBanner(error) { refresh++ }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                items(rows, key = { it.int("id") }) { p ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${p.str("nickname")} (#${p.int("userId")}) · ${p.str("amount")} 元",
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                                )
                                Text(
                                    "交费日 ${p.str("paidAt")}" + (if (p.has("note") && p.str("note").isNotEmpty()) " · ${p.str("note")}" else ""),
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (p.int("status") == 1) {
                                TextButton(onClick = {
                                    scope.launch {
                                        when (val r = PointsApiClient.voidPayment(p.int("id"))) {
                                            is ApiResult.Success -> { notify(r.data.str("message").ifEmpty { "已作废" }); refresh++ }
                                            is ApiResult.Rejected -> notify(r.message)
                                            ApiResult.Unreachable -> notify("无法连接服务器")
                                        }
                                    }
                                }) { Text("作废", color = MaterialTheme.colorScheme.error) }
                            } else {
                                Text("已作废", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
            PagerRow(page = page, total = total, pageSize = 20, onPage = { page = it })
        }
    }
}

// ── 封禁管理 ─────────────────────────────────────────────────
@Composable
private fun BansTab(notify: (String) -> Unit) {
    var ipBans by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var devBans by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableStateOf(0) }

    var ipInput by remember { mutableStateOf("") }
    var ipReason by remember { mutableStateOf("") }
    var devInput by remember { mutableStateOf("") }
    var devReason by remember { mutableStateOf("") }
    var devPermanent by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh) {
        loading = true
        error = ""
        val ip = AdminApiClient.fetchIpBans()
        val dev = AdminApiClient.fetchDeviceBans()
        if (ip is ApiResult.Success) {
            val arr = ip.data.getAsJsonArray("data")
            ipBans = arr?.map { it.asJsonObject } ?: emptyList()
        }
        if (dev is ApiResult.Success) {
            val arr = dev.data.getAsJsonArray("data")
            devBans = arr?.map { it.asJsonObject } ?: emptyList()
        }
        if (ip is ApiResult.Rejected) error = ip.message
        else if (dev is ApiResult.Rejected) error = dev.message
        else if (ip is ApiResult.Unreachable || dev is ApiResult.Unreachable) error = "无法连接服务器"
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (loading && ipBans.isEmpty() && devBans.isEmpty()) {
            CircularProgressIndicator(Modifier.padding(vertical = 24.dp))
        } else if (error.isNotEmpty() && ipBans.isEmpty() && devBans.isEmpty()) {
            ErrorBanner(error) { refresh++ }
        } else {
        Text("IP 封禁", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(ipInput, { ipInput = it }, placeholder = { Text("IP 地址") }, modifier = Modifier.weight(1f), singleLine = true)
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(ipReason, { ipReason = it }, placeholder = { Text("原因") }, modifier = Modifier.weight(1f), singleLine = true)
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (ipInput.isBlank()) { notify("请输入 IP"); return@Button }
                scope.launch {
                    when (val r = AdminApiClient.addIpBan(ipInput.trim(), ipReason.trim(), 24)) {
                        is ApiResult.Success -> { notify("IP 已拉黑（24 小时）"); ipInput = ""; ipReason = ""; refresh++ }
                        is ApiResult.Rejected -> notify(r.message)
                        ApiResult.Unreachable -> notify("无法连接服务器")
                    }
                }
            }) { Text("拉黑") }
        }
        Spacer(Modifier.height(8.dp))
        if (ipBans.isEmpty()) Text("暂无 IP 封禁", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ipBans.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.str("ip"), fontSize = 14.sp)
                    Text("原因 ${b.str("reason")} · 命中 ${b.int("hits")} 次", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = {
                    scope.launch {
                        when (val r = AdminApiClient.removeIpBan(b.str("ip"))) {
                            is ApiResult.Success -> { notify("已解除"); refresh++ }
                            is ApiResult.Rejected -> notify(r.message)
                            ApiResult.Unreachable -> notify("无法连接服务器")
                        }
                    }
                }) { Text("解除") }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("设备封禁", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(devInput, { devInput = it }, placeholder = { Text("设备指纹（hex）") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(devReason, { devReason = it }, placeholder = { Text("原因") }, modifier = Modifier.weight(1f), singleLine = true)
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(devPermanent, { devPermanent = it })
                Text("永久", fontSize = 13.sp)
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (devInput.isBlank()) { notify("请输入设备指纹"); return@Button }
                scope.launch {
                    when (val r = AdminApiClient.addDeviceBan(devInput.trim(), devReason.trim(), devPermanent)) {
                        is ApiResult.Success -> { notify("设备已拉黑"); devInput = ""; devReason = ""; refresh++ }
                        is ApiResult.Rejected -> notify(r.message)
                        ApiResult.Unreachable -> notify("无法连接服务器")
                    }
                }
            }) { Text("拉黑") }
        }
        Spacer(Modifier.height(8.dp))
        if (devBans.isEmpty()) Text("暂无设备封禁", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        devBans.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.str("deviceId").take(16) + "…", fontSize = 14.sp)
                    Text(
                        "原因 ${b.str("reason")} · 命中 ${b.int("hits")} 次 · " +
                            if (b.has("expiresAt")) "有期限" else "永久",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    scope.launch {
                        when (val r = AdminApiClient.removeDeviceBan(b.str("deviceId"))) {
                            is ApiResult.Success -> { notify("已解除"); refresh++ }
                            is ApiResult.Rejected -> notify(r.message)
                            ApiResult.Unreachable -> notify("无法连接服务器")
                        }
                    }
                }) { Text("解除") }
            }
        }
        Spacer(Modifier.height(40.dp))
        }
    }
}

// ── 积分调整 ─────────────────────────────────────────────────
@Composable
private fun AdjustTab(notify: (String) -> Unit) {
    var rows by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    var target by remember { mutableStateOf<JsonObject?>(null) }
    var userIdInput by remember { mutableStateOf("") }

    LaunchedEffect(refresh) {
        val r = AdminApiClient.fetchAdjustments(1)
        if (r is ApiResult.Success) {
            val arr = r.data.getAsJsonArray("data")
            rows = arr?.map { it.asJsonObject } ?: emptyList()
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                userIdInput, { userIdInput = it.filter { c -> c.isDigit() } },
                placeholder = { Text("用户 ID") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f), singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val uid = userIdInput.toIntOrNull()
                if (uid == null || uid <= 0) { notify("请输入有效用户 ID"); return@Button }
                // 借用用户列表接口按 ID 精确查（keyword 支持手机号/昵称，ID 直接构造）
                target = JsonObject().apply { addProperty("id", uid); addProperty("nickname", "#$uid"); addProperty("balance", 0) }
            }) { Text("调整") }
        }
        Spacer(Modifier.height(12.dp))
        Text("最近调整记录", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(rows, key = { it.int("id") }) { a ->
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${a.str("nickname")} (#${a.int("userId")})",
                            fontSize = 14.sp, modifier = Modifier.weight(1f)
                        )
                        Text(
                            (if (a.int("delta") > 0) "+" else "") + a.int("delta"),
                            fontWeight = FontWeight.Bold,
                            color = if (a.int("delta") > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "操作人 ${a.str("operatorNickname")} · ${a.str("createdAt").take(16)}" +
                            (if (a.str("reason").isNotEmpty()) " · ${a.str("reason")}" else ""),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    target?.let { t ->
        AdjustDialog(
            title = "积分调整 · 用户 #${t.int("id")}",
            userId = t.int("id"),
            currentBalance = t.int("balance"),
            onDismiss = { target = null },
            onDone = { notify(it); target = null; refresh++ }
        )
    }
}

// 积分调整对话框（用户页签与积分页签共用）
@Composable
private fun AdjustDialog(
    title: String,
    userId: Int,
    currentBalance: Int,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    var deltaText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                if (currentBalance > 0) {
                    Text("当前余额：$currentBalance 分", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    deltaText, { deltaText = it.filter { c -> c.isDigit() || c == '-' } },
                    label = { Text("积分变动（正发放 / 负回收）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    reason, { reason = it },
                    label = { Text("原因（可选）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && deltaText.toIntOrNull() != null && deltaText.toIntOrNull() != 0, onClick = {
                busy = true
                scope.launch {
                    when (val r = AdminApiClient.adjustPoints(userId, deltaText.toInt(), reason.trim())) {
                        is ApiResult.Success -> onDone(r.data.str("message").ifEmpty { "调整成功" })
                        is ApiResult.Rejected -> { onDone(r.message); busy = false }
                        ApiResult.Unreachable -> { onDone("无法连接服务器"); busy = false }
                    }
                }
            }) { Text(if (busy) "提交中…" else "确认") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } }
    )
}

// ── 系统公告 ─────────────────────────────────────────────────
@Composable
private fun AnnounceTab(notify: (String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh) {
        val r = AdminApiClient.fetchAnnouncements(1)
        if (r is ApiResult.Success) {
            val data = r.data.getAsJsonObject("data")
            val arr = data?.getAsJsonArray("list")
            rows = arr?.map { it.asJsonObject } ?: emptyList()
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            title, { title = it },
            label = { Text("公告标题") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            body, { body = it },
            label = { Text("公告正文（可选）") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = !busy && title.trim().isNotEmpty(),
            onClick = {
                busy = true
                scope.launch {
                    when (val r = AdminApiClient.publishAnnouncement(title.trim(), body.trim())) {
                        is ApiResult.Success -> {
                            notify(r.data.str("message").ifEmpty { "公告已发布" })
                            title = ""; body = ""; refresh++
                        }
                        is ApiResult.Rejected -> notify(r.message)
                        ApiResult.Unreachable -> notify("无法连接服务器")
                    }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "发布中…" else "发布公告（全体送达）") }
        Spacer(Modifier.height(16.dp))
        Text("已发布公告", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(rows, key = { it.int("id") }) { a ->
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(a.str("title"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (a.str("body").isNotEmpty()) {
                            Text(a.str("body"), fontSize = 12.sp, maxLines = 3)
                        }
                        Text(
                            "发布人 ${a.str("publisherNickname")} · ${a.str("createdAt").take(16)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
