package com.example.healthme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet

@Composable
fun StepHistoryScreen(userId: Int) {
    val db = AppDatabase.instance
    var stepList by remember { mutableStateOf(emptyList<StepData>()) }
    LaunchedEffect(Unit) {
        stepList = runCatching { db.stepDao().getRecentByUser(userId, limit = 7).reversed() }.getOrDefault(emptyList())
    }

    AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
        LineChart(ctx).apply {
            val entries = stepList.mapIndexed { i, s -> Entry(i.toFloat(), s.steps.toFloat()) }
            val set = LineDataSet(entries, "近7天步数").apply { circleRadius = 4f }
            data = LineData(set)
            invalidate()
        }
    })
}
