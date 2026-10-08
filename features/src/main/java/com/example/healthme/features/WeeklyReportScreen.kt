package com.example.healthme.features
import com.example.healthme.AppDatabase
import com.example.healthme.DailyHealthRecord
import com.example.healthme.WeeklyReportApiClient
import com.example.healthme.auth.TokenStore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 健康数据周报：聚合本地 Room（daily_health_records）近 7 天记录，
 * Canvas 手绘柱状图 + 规则式亮点/建议。打开本周周报时向消息中心
 * 投递一条"周报已生成"提醒（后端按周幂等，失败静默）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyReportScreen(userId: Int, onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()

    // weekOffset: 0=本周, -1=上一周…（不允许未来周）
    var weekOffset by remember { mutableStateOf(0) }
    var report by remember { mutableStateOf<WeeklyReport?>(null) }
    var loading by remember { mutableStateOf(true) }

    val fmtDay = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val fmtLabel = SimpleDateFormat("MM-dd", Locale.getDefault())

    // 计算目标周的周一~周日（本地时区）
    val (weekStart, weekEnd, days) = remember(weekOffset) {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, weekOffset * 7)
        // 回退到本周一（Calendar 默认周日为第一天：周日要回退 6 天）
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val backToMonday = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
        cal.add(Calendar.DAY_OF_YEAR, -backToMonday)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val start = cal.time
        val dayList = (0 until 7).map { d ->
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, d)
            c.time
        }
        Triple(start, dayList.last(), dayList)
    }

    LaunchedEffect(weekOffset, userId) {
        loading = true
        val startStr = fmtDay.format(weekStart)
        val endStr = fmtDay.format(weekEnd)
        val records = db.dailyHealthDao().getRecordsByDateRange(userId, startStr, endStr)
        val byDate = records.associateBy { it.date }
        val perDay = days.map { byDate[fmtDay.format(it)] }
        val recorded = records

        val avg = if (recorded.isEmpty()) 0
        else Math.round(recorded.map { it.totalScore }.average()).toInt()
        val totalExercise = recorded.sumOf { it.exerciseMinutes }
        val avgSleep = if (recorded.isEmpty()) 0f
        else (recorded.map { it.sleepHours }.average()).toFloat()
        val avgWater = if (recorded.isEmpty()) 0f
        else recorded.map { it.waterGlasses }.average().toFloat()
        val goodDays = recorded.count { it.totalScore >= 60 }
        val best = recorded.maxByOrNull { it.totalScore }

        report = WeeklyReport(
            weekStartStr = startStr,
            weekLabel = fmtLabel.format(weekStart) + " ~ " + fmtLabel.format(weekEnd),
            perDay = perDay,
            dayLabels = days.map { fmtLabel.format(it) },
            days = recorded.size,
            avgScore = avg,
            totalExercise = totalExercise,
            avgSleep = avgSleep,
            avgWater = avgWater,
            goodDays = goodDays,
            best = best
        )
        loading = false

        // 联动消息中心：仅本周且已登录时提醒（后端按周幂等，失败静默）
        if (weekOffset == 0 && com.example.healthme.auth.TokenStore.hasToken()) {
            WeeklyReportApiClient.reportGenerated(startStr, avg, recorded.size)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("健康周报", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { padding ->
        if (loading && report == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val r = report
        if (r == null) {
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // 周切换
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { weekOffset-- }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "上一周")
                }
                Text(
                    if (weekOffset == 0) "本周（${r.weekLabel}）" else r.weekLabel,
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { if (weekOffset < 0) weekOffset++ }, enabled = weekOffset < 0) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "下一周")
                }
            }
            Spacer(Modifier.height(12.dp))

            // 总分卡片
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("周平均健康评分", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${r.avgScore}",
                        fontSize = 44.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "记录 ${r.days}/7 天 · 达标 ${r.goodDays} 天",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            // 每日评分柱状图（Canvas 手绘）
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("每日评分", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(12.dp))
                    ScoreBarChart(
                        scores = r.perDay.map { it?.totalScore },
                        barColor = MaterialTheme.colorScheme.primary,
                        emptyColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        r.dayLabels.forEach { label ->
                            Text(
                                label,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // 统计概览
            Text("本周概览", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            StatRow("运动总时长", "${r.totalExercise} 分钟")
            StatRow("平均睡眠", String.format(Locale.getDefault(), "%.1f 小时", r.avgSleep))
            StatRow("平均饮水", String.format(Locale.getDefault(), "%.1f 杯/天", r.avgWater))
            if (r.best != null) {
                StatRow("最佳一天", "${r.best.date}（${r.best.totalScore} 分）")
            }
            Spacer(Modifier.height(16.dp))

            // 亮点与建议（规则式）
            val tips = buildWeeklyTips(r)
            if (tips.isNotEmpty()) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("小结与建议", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.height(8.dp))
                        tips.forEach { tip ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                                Spacer(Modifier.width(8.dp))
                                Text(tip, fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 周报聚合结果 */
data class WeeklyReport(
    val weekStartStr: String,
    val weekLabel: String,
    val perDay: List<DailyHealthRecord?>,   // 周一~周日，缺数据为 null
    val dayLabels: List<String>,
    val days: Int,
    val avgScore: Int,
    val totalExercise: Int,
    val avgSleep: Float,
    val avgWater: Float,
    val goodDays: Int,
    val best: DailyHealthRecord?
)

/** 7 天评分柱状图：y 轴 0-100，缺数据画浅色占位柱 */
@Composable
private fun ScoreBarChart(scores: List<Int?>, barColor: Color, emptyColor: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val n = scores.size
            val slot = size.width / n
            val barWidth = slot * 0.55f
            // 参考线（50/100 分）
            val gridColor = Color.LightGray.copy(alpha = 0.35f)
            drawRect(gridColor, Offset(0f, size.height * 0.5f), Size(size.width, 1f))
            drawRect(gridColor, Offset(0f, 0f), Size(size.width, 1f))
            scores.forEachIndexed { i, score ->
                val h = if (score == null) size.height * 0.06f
                else size.height * (score.coerceIn(0, 100) / 100f)
                val x = i * slot + (slot - barWidth) / 2f
                drawRect(
                    color = if (score == null) emptyColor else barColor,
                    topLeft = Offset(x, size.height - h),
                    size = Size(barWidth, h)
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** 规则式小结与建议（无 AI） */
private fun buildWeeklyTips(r: WeeklyReport): List<String> {
    val tips = mutableListOf<String>()
    if (r.days == 0) {
        tips.add("本周还没有健康记录，打开「生活方式评分」记录每一天吧。")
        return tips
    }
    if (r.days < 7) tips.add("本周记录了 ${r.days} 天，坚持每天记录让数据更完整。")
    if (r.avgScore >= 80) tips.add("平均 ${r.avgScore} 分，表现优秀，继续保持！")
    else if (r.avgScore >= 60) tips.add("平均 ${r.avgScore} 分，整体良好，还有提升空间。")
    else tips.add("平均 ${r.avgScore} 分，偏低，关注下运动与睡眠哦。")
    if (r.avgSleep in 0.001f..6.99f) tips.add("平均睡眠 ${String.format(Locale.getDefault(), "%.1f", r.avgSleep)} 小时，建议保证 7 小时以上。")
    if (r.totalExercise < 150) tips.add("运动共 ${r.totalExercise} 分钟，建议每周累计 150 分钟以上。")
    if (r.avgWater < 6f) tips.add("平均饮水 ${String.format(Locale.getDefault(), "%.1f", r.avgWater)} 杯，建议每天 8 杯（约 2000ml）。")
    return tips
}
