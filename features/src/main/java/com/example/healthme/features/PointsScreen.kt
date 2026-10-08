package com.example.healthme.features
import com.example.healthme.ApiResult
import com.example.healthme.PointsApiClient
import com.example.healthme.auth.TokenStore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * 我的积分页：余额/封顶进度、明细、赠送流水、赠送入口
 * 数据来源为后端 /api/v1/points/ 系列接口（Bearer token）；无 token 或不可达时显示离线提示
 */
@Composable
fun PointsScreen(onBack: () -> Unit) {
    var overview by remember { mutableStateOf<com.google.gson.JsonObject?>(null) }
    var ledger by remember { mutableStateOf<List<com.google.gson.JsonObject>>(emptyList()) }
    var loadError by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var showGiftDialog by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    val isAdmin = com.example.healthme.auth.TokenStore.isAdmin()
    var giftMessage by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    LaunchedEffect(refreshKey) {
        if (!com.example.healthme.auth.TokenStore.hasToken()) {
            loadError = "需要联网登录后端账号后才能查看积分"
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = ""
        when (val r = PointsApiClient.fetchOverview()) {
            is ApiResult.Success -> {
                overview = r.data.getAsJsonObject("data")
                val l = PointsApiClient.fetchLedger()
                if (l is ApiResult.Success) ledger = l.data
            }
            is ApiResult.Rejected -> loadError = r.message
            ApiResult.Unreachable -> loadError = "无法连接服务器，请稍后重试"
        }
        loading = false
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                tonalElevation = 4.dp
            ) {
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
                        "我的积分",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (loadError.isNotEmpty() && overview == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(loadError, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { refreshKey++ }) { Text("重试") }
                }
            }
            return@Scaffold
        }

        val data = overview
        val balance = data?.get("balance")?.asInt ?: 0
        val cap = data?.get("cap")?.asInt ?: 10000
        val giftable = data?.get("giftable")?.asInt ?: 0
        val days = data?.get("registeredDays")?.asInt ?: 0
        val breakdown = data?.getAsJsonObject("breakdown")
        val paymentPoints = breakdown?.get("paymentPoints")?.asInt ?: 0
        val milestonePoints = breakdown?.get("milestonePoints")?.asInt ?: 0
        val netGift = data?.get("netGift")?.asInt ?: 0
        val nextMilestone = data?.getAsJsonObject("nextMilestone")

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp)
        ) {
            // 积分大卡片
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("当前积分", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "$balance",
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = (balance.toFloat() / cap).coerceIn(0f, 1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "上限 $cap · 已用 ${"%.1f".format(balance * 100.0 / cap)}%",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { showGiftDialog = true },
                            enabled = giftable > 0,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.CardGiftcard, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (giftable > 0) "赠送积分（今日可赠 $giftable）" else "今日可赠额度已用完")
                        }
                        if (isAdmin) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { showPaymentDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.RequestQuote, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("代录交费记录（管理员）")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // 明细
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("积分明细", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        DetailRow("交费折算", "+$paymentPoints")
                        DetailRow("注册时长奖励（${days} 天）", "+$milestonePoints")
                        DetailRow("赠送净额", (if (netGift >= 0) "+" else "") + netGift)
                        if (nextMilestone != null) {
                            val nd = nextMilestone.get("days").asInt
                            val np = nextMilestone.get("points").asInt
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "再注册满 $nd 天可获 $np 分奖励",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            giftMessage?.let { msg ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, Modifier.padding(12.dp), fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            // 流水
            item {
                Text("赠送记录", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
            }
            if (ledger.isEmpty()) {
                item {
                    Text("暂无赠送记录", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(ledger) { entry ->
                    val out = entry.get("direction")?.asString == "out"
                    val counterparty = entry.getAsJsonObject("counterparty")?.get("nickname")?.asString ?: "用户"
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (out) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.secondaryContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (out) Icons.Default.TrendingDown else Icons.Default.TrendingUp,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (out) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                (if (out) "赠送给 " else "收到 ") + counterparty +
                                    (entry.get("message")?.asString?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                                fontSize = 14.sp
                            )
                            Text(entry.get("createdAt")?.asString ?: "", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            (if (out) "-" else "+") + entry.get("amount")?.asInt,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (out) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                    Divider()
                }
            }
        }
    }

    if (showGiftDialog) {
        GiftDialog(
            onDismiss = { showGiftDialog = false },
            onGifted = { msg ->
                showGiftDialog = false
                giftMessage = msg
                refreshKey++
            }
        )
    }

    if (showPaymentDialog) {
        PaymentAdminDialog(
            onDismiss = { showPaymentDialog = false },
            onChanged = { refreshKey++ }
        )
    }
}

/**
 * 管理员代录交费对话框：
 * 搜索用户（昵称/手机号）→ 选目标 → 看历史交费 → 录入新记录 / 作废
 */
@Composable
private fun PaymentAdminDialog(onDismiss: () -> Unit, onChanged: () -> Unit) {
    var keyword by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.google.gson.JsonObject>>(emptyList()) }
    var selected by remember { mutableStateOf<com.google.gson.JsonObject?>(null) }
    var payments by remember { mutableStateOf<List<com.google.gson.JsonObject>>(emptyList()) }
    var amountInput by remember { mutableStateOf("") }
    var dateInput by remember {
        mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()))
    }
    var noteInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun loadPayments(userId: Int) {
        scope.launch {
            val r = PointsApiClient.fetchPayments(userId)
            if (r is ApiResult.Success) payments = r.data
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("代录交费记录") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = { Text("搜索用户手机号/昵称") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = keyword.isNotBlank() && !busy,
                        onClick = {
                            scope.launch {
                                busy = true; error = ""
                                when (val r = PointsApiClient.searchUsers(keyword)) {
                                    is ApiResult.Success -> results = r.data
                                    is ApiResult.Rejected -> error = r.message
                                    ApiResult.Unreachable -> error = "无法连接服务器"
                                }
                                busy = false
                            }
                        }
                    ) { Text("搜索") }
                }
                if (results.isNotEmpty() && selected == null) {
                    LazyColumn(Modifier.heightIn(max = 120.dp)) {
                        items(results) { u ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selected = u
                                        loadPayments(u.get("id").asInt)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Column {
                                    Text(u.get("nickname").asString, fontSize = 14.sp)
                                    val phone = u.get("phone")?.asString ?: ""
                                    if (phone.isNotEmpty()) Text(phone, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                selected?.let { target ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "已选：${target.get("nickname").asString}（ID ${target.get("id").asInt}）",
                        fontSize = 13.sp, fontWeight = FontWeight.Medium
                    )
                    TextButton(onClick = { selected = null; payments = emptyList() }) { Text("重新选择", fontSize = 12.sp) }

                    if (payments.isNotEmpty()) {
                        Text("历史交费：", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyColumn(Modifier.heightIn(max = 120.dp)) {
                            items(payments) { p ->
                                val active = p.get("status").asInt == 1
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${p.get("paidAt").asString} · ${p.get("amount").asDouble.toInt()} 元" +
                                                (if (!active) "（已作废）" else ""),
                                            fontSize = 13.sp,
                                            color = if (active) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val note = p.get("note")?.asString ?: ""
                                        if (note.isNotEmpty()) Text(note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (active) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    busy = true
                                                    val r = PointsApiClient.voidPayment(p.get("id").asInt)
                                                    if (r is ApiResult.Rejected) error = r.message
                                                    loadPayments(target.get("id").asInt)
                                                    onChanged()
                                                    busy = false
                                                }
                                            }
                                        ) { Text("作废", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("交费金额（元）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = dateInput,
                        onValueChange = { dateInput = it },
                        label = { Text("交费日期 YYYY-MM-DD") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("备注（可选）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                if (error.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (selected != null) {
                Button(
                    enabled = !busy,
                    onClick = {
                        val target = selected ?: return@Button
                        val amount = amountInput.toDoubleOrNull() ?: 0.0
                        if (amount <= 0) { error = "请输入有效金额"; return@Button }
                        scope.launch {
                            busy = true; error = ""
                            when (val r = PointsApiClient.recordPayment(target.get("id").asInt, amount, dateInput, noteInput)) {
                                is ApiResult.Success -> {
                                    amountInput = ""; noteInput = ""
                                    loadPayments(target.get("id").asInt)
                                    onChanged()
                                }
                                is ApiResult.Rejected -> error = r.message
                                ApiResult.Unreachable -> error = "无法连接服务器"
                            }
                            busy = false
                        }
                    }
                ) { Text(if (busy) "提交中..." else "录入") }
            } else {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
        dismissButton = {
            if (selected != null) TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * 赠送积分对话框：好友列表 + 搜索指定用户 → 金额 + 留言 → 确认
 */
@Composable
private fun GiftDialog(onDismiss: () -> Unit, onGifted: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var friends by remember { mutableStateOf<List<com.google.gson.JsonObject>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<com.google.gson.JsonObject>>(emptyList()) }
    var keyword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<com.google.gson.JsonObject?>(null) }
    var amountInput by remember { mutableStateOf("") }
    var messageInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val r = PointsApiClient.fetchFriends()
        if (r is ApiResult.Success) friends = r.data
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("赠送积分") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
            ) {
                // 目标选择：好友 / 搜索结果
                Text("选择接收人", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.heightIn(max = 160.dp)) {
                    val candidates = if (keyword.isEmpty()) friends else searchResults
                    if (candidates.isEmpty()) {
                        item {
                            Text(
                                if (keyword.isEmpty()) "暂无好友，可搜索手机号/昵称指定用户" else "无匹配用户",
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else {
                        items(candidates) { u ->
                            val id = u.get("id").asInt
                            val name = u.get("nickname").asString
                            val selectedHere = selected?.get("id")?.asInt == id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selectedHere) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                    .clickable { selected = u }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, fontSize = 14.sp)
                                    if (keyword.isEmpty()) {
                                        Text("好友", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (selectedHere) Icon(Icons.Default.Check, contentDescription = null)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = { Text("搜索手机号/昵称") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                error = ""
                                val r = PointsApiClient.searchUsers(keyword)
                                when (r) {
                                    is ApiResult.Success -> searchResults = r.data
                                    is ApiResult.Rejected -> error = r.message
                                    ApiResult.Unreachable -> error = "无法连接服务器"
                                }
                            }
                        },
                        enabled = keyword.isNotBlank()
                    ) { Text("搜索") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it.filter { c -> c.isDigit() } },
                    label = { Text("赠送积分数") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = messageInput,
                    onValueChange = { messageInput = it },
                    label = { Text("留言（可选）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (error.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selected != null && (amountInput.toIntOrNull() ?: 0) > 0 && !submitting,
                onClick = {
                    val target = selected ?: return@Button
                    val amount = amountInput.toIntOrNull() ?: return@Button
                    if (amount <= 0) { error = "赠送积分必须为正整数"; return@Button }
                    scope.launch {
                        submitting = true
                        error = ""
                        when (val r = PointsApiClient.gift(target.get("id").asInt, amount, messageInput)) {
                            is ApiResult.Success -> onGifted("已成功赠送 $amount 积分给 ${target.get("nickname").asString}")
                            is ApiResult.Rejected -> error = r.message
                            ApiResult.Unreachable -> error = "无法连接服务器"
                        }
                        submitting = false
                    }
                }
            ) { Text(if (submitting) "赠送中..." else "确认赠送") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
