package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun MainHomeContent(userId: Int) {
    val context = LocalContext.current
    val stepCounter = remember { StepCounter(context) }
    val steps by stepCounter.stepCount.collectAsState()
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    LaunchedEffect(Unit) { stepCounter.start() }
    DisposableEffect(Unit) {
        onDispose {
            stepCounter.stop()
            scope.launch {
                val today = db.stepDao().getTodaySteps(userId, date)
                if (today == null) db.stepDao().insertStep(StepData(userId = userId, date = date, steps = steps))
                else db.stepDao().updateStep(today.copy(steps = steps))
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("今日步数", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        Text("$steps", style = MaterialTheme.typography.displayLarge)
    }
}
