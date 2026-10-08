package com.example.healthme.features
import com.example.healthme.ApiResult
import com.example.healthme.MessagesApiClient
import com.example.healthme.auth.TokenStore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

/**
 * 消息通知中心：积分到账 / 系统公告 / 周年祝福
 * 数据来源为后端 /api/v1/messages/ 系列接口（Bearer token）
 */
@Composable
fun MessagesScreen(onBack: () -> Unit) {
    var messages by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var unread by remember { mutableStateOf(0) }
    var loadError by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(refreshKey) {
        if (!com.example.healthme.auth.TokenStore.hasToken()) {
            loadError = "需要联网登录后端账号后才能查看消息"
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = ""
        when (val r = MessagesApiClient.fetchList()) {
            is ApiResult.Success -> {
                val data = r.data.getAsJsonObject("data")
                val arr = data?.getAsJsonArray("list")
                messages = if (arr != null) {
                    com.google.gson.Gson().fromJson(
                        arr, object : com.google.gson.reflect.TypeToken<List<JsonObject>>() {}.type
                    ) ?: emptyList()
                } else emptyList()
                unread = data?.get("unread")?.asInt ?: 0
            }
            is ApiResult.Rejected -> loadError = r.message
            ApiResult.Unreachable -> loadError = "无法连接服务器，请稍后重试"
        }
        loading = false
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                        "消息通知",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    if (unread > 0) {
                        TextButton(onClick = {
                            scope.launch {
                                if (MessagesApiClient.markAllRead() is ApiResult.Success) {
                                    refreshKey++
                                }
                            }
                        }) {
                            Text("全部已读", color = Color.White, fontSize = 13.sp)
                        }
                    }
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

        if (loadError.isNotEmpty() && messages.isEmpty()) {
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

        if (messages.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("暂无消息", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp)
            ) {
                items(messages, key = { it.get("id").asInt }) { msg ->
                    MessageRow(
                        msg = msg,
                        onClick = {
                            val isRead = msg.get("isRead")?.asInt ?: 0
                            if (isRead == 0) {
                                scope.launch {
                                    val id = msg.get("id").asInt
                                    if (MessagesApiClient.markRead(id) is ApiResult.Success) {
                                        refreshKey++
                                    }
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                val id = msg.get("id").asInt
                                when (val r = MessagesApiClient.delete(id)) {
                                    is ApiResult.Success -> refreshKey++
                                    is ApiResult.Rejected ->
                                        snackbarHostState.showSnackbar(r.message)
                                    ApiResult.Unreachable ->
                                        snackbarHostState.showSnackbar("无法连接服务器")
                                }
                            }
                        }
                    )
                    Divider()
                }
            }
        }
    }
}

@Composable
private fun MessageRow(msg: JsonObject, onClick: () -> Unit, onDelete: () -> Unit) {
    val type = msg.get("type")?.asString ?: ""
    val isRead = (msg.get("isRead")?.asInt ?: 0) == 1
    val (icon, container, iconTint) = when (type) {
        "gift_in" -> Triple(
            Icons.Default.CardGiftcard,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.primary
        )
        "announcement" -> Triple(
            Icons.Default.Campaign,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.tertiary
        )
        "anniversary" -> Triple(
            Icons.Default.Celebration,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error
        )
        "report" -> Triple(
            Icons.Default.Insights,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary
        )
        else -> Triple(
            Icons.Default.Notifications,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(container),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = iconTint)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isRead) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    msg.get("title")?.asString ?: "",
                    fontSize = 15.sp,
                    fontWeight = if (isRead) FontWeight.Normal else FontWeight.Bold,
                    color = if (isRead) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            val body = msg.get("body")?.asString ?: ""
            if (body.isNotEmpty()) {
                Text(
                    body,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Text(
                (msg.get("createdAt")?.asString ?: "").replace('T', ' ').take(16),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.DeleteOutline,
                contentDescription = "删除",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
