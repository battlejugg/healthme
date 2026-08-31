package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.round

fun calculateSleepDuration(startTime: String, endTime: String): Float? {
    if (startTime.isBlank() || endTime.isBlank()) return null
    return try {
        val format = SimpleDateFormat("HH:mm", Locale.getDefault())
        val start = format.parse(startTime) ?: return null
        val end = format.parse(endTime) ?: return null
        var diffMillis = end.time - start.time
        if (diffMillis <= 0) diffMillis += 24 * 60 * 60 * 1000
        val hours = diffMillis / (1000.0 * 60 * 60)
        (round(hours * 10) / 10).toFloat()
    } catch (e: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepScreen(@Suppress("UNUSED_PARAMETER") userId: Int, onBack: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    var startTime by remember { mutableStateOf("") }
    var endTime by remember { mutableStateOf("") }
    var tip by remember { mutableStateOf("") }

    val calculatedDuration = remember(startTime, endTime) {
        calculateSleepDuration(startTime, endTime)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("睡眠时长") },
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
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("睡眠时长", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = startTime,
                onValueChange = { startTime = it },
                label = { Text("入睡时间 (如 22:00)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = endTime,
                onValueChange = { endTime = it },
                label = { Text("醒来时间 (如 06:00)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            if (calculatedDuration != null) {
                Text("睡眠时长: ${calculatedDuration} 小时", style = MaterialTheme.typography.bodyLarge)
            } else if (startTime.isNotBlank() && endTime.isNotBlank()) {
                Text("请输入有效的时间格式 (HH:mm)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val duration = calculatedDuration
                    if (duration != null && duration > 0f) {
                        scope.launch {
                            db.sleepDao().addSleep(SleepRecord(userId = userId, date = date, startTime = startTime, endTime = endTime, sleepHour = duration))
                        }
                        tip = "保存成功 (时长: $duration 小时)"
                        startTime = ""
                        endTime = ""
                    } else {
                        tip = "请输入有效的时间"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("保存") }
            Spacer(Modifier.height(12.dp))
            Text(tip)
        }
    }
}
