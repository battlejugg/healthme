package com.example.healthme.features
import com.example.healthme.ApiResult
import com.example.healthme.AppDatabase
import com.example.healthme.DailyHealthRecord
import com.example.healthme.HealthSyncApiClient

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.healthme.auth.TokenStore
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

/**
 * 健康云同步页：本地 Room 是唯一录入源，本页负责"上传全部到云端"与"从云端恢复"。
 * 每日记录保存时已自动单条推送，这里主要用于换机/重装后的整体恢复。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthSyncScreen(userId: Int, onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var loggedIn by remember { mutableStateOf(TokenStore.hasToken()) }
    var cloudCount by remember { mutableStateOf(0) }
    var cloudLatest by remember { mutableStateOf("") }
    var lastSyncAt by remember { mutableStateOf("") }
    var localCount by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var statsError by remember { mutableStateOf("") }
    var showRestoreDialog by remember { mutableStateOf(false) }

    suspend fun loadLocal() {
        localCount = db.dailyHealthDao().getRecordCount(userId)
    }

    suspend fun loadStats() {
        loggedIn = TokenStore.hasToken()
        if (!loggedIn) return
        when (val r = HealthSyncApiClient.fetchStats()) {
            is ApiResult.Success -> {
                statsError = ""
                cloudCount = r.data.get("count")?.asInt ?: 0
                cloudLatest = r.data.get("latestDate")?.takeIf { !it.isJsonNull }?.asString ?: "—"
                lastSyncAt = r.data.get("lastSyncAt")?.takeIf { !it.isJsonNull }?.asString ?: "—"
            }
            is ApiResult.Rejected -> statsError = r.message
            ApiResult.Unreachable -> statsError = "无法连接服务器，请检查网络或后端地址"
        }
    }

    LaunchedEffect(Unit) {
        loadLocal()
        loadStats()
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
                        "健康云同步",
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
                OfflineCard(onRetry = {
                    scope.launch { loadStats() }
                })
            } else {
                if (statsError.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            statsError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }

                SummaryCard(
                    title = "本机记录",
                    lines = listOf("共 $localCount 天记录"),
                    accent = MaterialTheme.colorScheme.primaryContainer
                )
                Spacer(Modifier.height(12.dp))
                SummaryCard(
                    title = "云端备份",
                    lines = listOf(
                        "共 $cloudCount 天记录",
                        "最新日期：$cloudLatest",
                        "上次同步：${if (lastSyncAt.isEmpty()) "—" else lastSyncAt}"
                    ),
                    accent = MaterialTheme.colorScheme.secondaryContainer
                )
                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            val all = db.dailyHealthDao().getRecordsByDateRange(
                                userId, "0000-01-01", "9999-12-31"
                            )
                            if (all.isEmpty()) {
                                snackbarHostState.showSnackbar("本机暂无健康记录可上传")
                                busy = false
                                return@launch
                            }
                            when (val r = HealthSyncApiClient.pushBatch(all)) {
                                is ApiResult.Success ->
                                    snackbarHostState.showSnackbar("已上传 ${all.size} 条记录到云端")
                                is ApiResult.Rejected ->
                                    snackbarHostState.showSnackbar("上传失败：${r.message}")
                                ApiResult.Unreachable ->
                                    snackbarHostState.showSnackbar("无法连接服务器，上传失败")
                            }
                            loadStats()
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("上传全部到云端")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showRestoreDialog = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("从云端恢复")
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "说明：每日记录保存后会自动备份到云端。换机或重装后，登录同一账号点「从云端恢复」即可拉回全部记录。恢复会用云端数据覆盖本机同日期记录。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("从云端恢复") },
            text = { Text("将拉取云端全部记录并覆盖本机同日期记录，本机独有且云端没有的日期会保留。确定继续？") },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreDialog = false
                    scope.launch {
                        busy = true
                        when (val r = HealthSyncApiClient.fetchAll()) {
                            is ApiResult.Success -> {
                                var restored = 0
                                for (obj in r.data) {
                                    val server = fromServer(obj, userId) ?: continue
                                    val existing = db.dailyHealthDao().getRecord(userId, server.date)
                                    val toSave = if (existing != null) {
                                        server.copy(id = existing.id)
                                    } else {
                                        server.copy(id = 0)
                                    }
                                    db.dailyHealthDao().insertRecord(toSave)
                                    restored++
                                }
                                loadLocal()
                                snackbarHostState.showSnackbar("已从云端恢复 $restored 条记录")
                            }
                            is ApiResult.Rejected ->
                                snackbarHostState.showSnackbar("恢复失败：${r.message}")
                            ApiResult.Unreachable ->
                                snackbarHostState.showSnackbar("无法连接服务器，恢复失败")
                        }
                        busy = false
                    }
                }) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) { Text("取消") }
            }
        )
    }
}

/** 后端返回的 0/1 布尔需手动映射，Gson 无法直接反序列化为 Kotlin Boolean */
private fun fromServer(obj: JsonObject, localUserId: Int): DailyHealthRecord? {
    val date = obj.get("date")?.takeIf { !it.isJsonNull }?.asString ?: return null
    fun intOf(f: String) = obj.get(f)?.takeIf { !it.isJsonNull }?.asInt ?: 0
    fun floatOf(f: String) = obj.get(f)?.takeIf { !it.isJsonNull }?.asFloat ?: 0f
    fun boolOf(f: String) = (obj.get(f)?.takeIf { !it.isJsonNull }?.asInt ?: 0) != 0
    return DailyHealthRecord(
        id = 0,
        userId = localUserId,
        date = date,
        waterGlasses = intOf("waterGlasses"),
        vegetableServings = intOf("vegetableServings"),
        fruitServings = intOf("fruitServings"),
        exerciseMinutes = intOf("exerciseMinutes"),
        sleepBeforeMidnight = boolOf("sleepBeforeMidnight"),
        sleepHours = floatOf("sleepHours"),
        breakfastEaten = boolOf("breakfastEaten"),
        sunExposureMinutes = intOf("sunExposureMinutes"),
        readingMinutes = intOf("readingMinutes"),
        teethBrushings = intOf("teethBrushings"),
        dentalCleaning = boolOf("dentalCleaning"),
        cigarettesSmoked = intOf("cigarettesSmoked"),
        alcoholDrinks = intOf("alcoholDrinks"),
        sugarIntake = intOf("sugarIntake"),
        friedFoodServings = intOf("friedFoodServings"),
        screenTimeHours = floatOf("screenTimeHours"),
        lateNightSnack = boolOf("lateNightSnack"),
        sedentaryHours = intOf("sedentaryHours"),
        totalScore = intOf("totalScore"),
        bonusScore = intOf("bonusScore"),
        penaltyScore = intOf("penaltyScore")
    )
}

@Composable
private fun SummaryCard(title: String, lines: List<String>, accent: Color) {
    Card(
        colors = CardDefaults.cardColors(containerColor = accent),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            lines.forEach { Text(it, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun OfflineCard(onRetry: () -> Unit) {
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
                Icons.Default.CloudSync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "需要联网登录后端账号后才能使用云同步",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("重试") }
        }
    }
}
