package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyHealthScreen(userId: Int, onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    var record by remember {
        mutableStateOf(
            DailyHealthRecord(
                userId = userId,
                date = date,
                waterGlasses = 0,
                vegetableServings = 0,
                fruitServings = 0,
                exerciseMinutes = 0,
                sleepBeforeMidnight = false,
                sleepHours = 0f,
                breakfastEaten = false,
                sunExposureMinutes = 0,
                readingMinutes = 0,
                teethBrushings = 0,
                dentalCleaning = false,
                cigarettesSmoked = 0,
                alcoholDrinks = 0,
                sugarIntake = 0,
                friedFoodServings = 0,
                screenTimeHours = 0f,
                lateNightSnack = false,
                sedentaryHours = 0
            )
        )
    }

    var calculatedRecord by remember { mutableStateOf<DailyHealthRecord?>(null) }

    // 加载今日记录
    LaunchedEffect(Unit) {
        scope.launch {
            val existing = db.dailyHealthDao().getRecord(userId, date)
            if (existing != null) {
                record = existing
                calculatedRecord = existing
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("健康生活方式评分") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 加分项标题
            item {
                Text(
                    "加分项",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF4CAF50),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            // 喝水
            item {
                HealthItemCard(
                    title = "喝水",
                    description = "每杯 +1 分（最高 +8 分）",
                    value = record.waterGlasses,
                    unit = "杯",
                    onValueChange = { record = record.copy(waterGlasses = it) }
                )
            }

            // 蔬菜
            item {
                HealthItemCard(
                    title = "蔬菜",
                    description = "每份 +2 分（最高 +6 分）",
                    value = record.vegetableServings,
                    unit = "份",
                    onValueChange = { record = record.copy(vegetableServings = it) }
                )
            }

            // 水果
            item {
                HealthItemCard(
                    title = "水果",
                    description = "每份 +2 分（最高 +4 分）",
                    value = record.fruitServings,
                    unit = "份",
                    onValueChange = { record = record.copy(fruitServings = it) }
                )
            }

            // 运动
            item {
                HealthItemCard(
                    title = "运动",
                    description = "每 30 分钟 +2 分（最高 +10 分）",
                    value = record.exerciseMinutes,
                    unit = "分钟",
                    onValueChange = { record = record.copy(exerciseMinutes = it) }
                )
            }

            // 早睡
            item {
                BooleanHealthItemCard(
                    title = "早睡",
                    description = "23 点前入睡 +3 分",
                    value = record.sleepBeforeMidnight,
                    onValueChange = { record = record.copy(sleepBeforeMidnight = it) }
                )
            }

            // 睡眠时长
            item {
                FloatHealthItemCard(
                    title = "睡眠时长",
                    description = "7-9 小时 +3 分",
                    value = record.sleepHours,
                    unit = "小时",
                    onValueChange = { record = record.copy(sleepHours = it) }
                )
            }

            // 早餐
            item {
                BooleanHealthItemCard(
                    title = "早餐",
                    description = "吃早餐 +2 分",
                    value = record.breakfastEaten,
                    onValueChange = { record = record.copy(breakfastEaten = it) }
                )
            }

            // 晒太阳
            item {
                HealthItemCard(
                    title = "晒太阳",
                    description = "每 15 分钟 +1 分（最高 +4 分）",
                    value = record.sunExposureMinutes,
                    unit = "分钟",
                    onValueChange = { record = record.copy(sunExposureMinutes = it) }
                )
            }

            // 阅读
            item {
                HealthItemCard(
                    title = "阅读/学习",
                    description = "每 30 分钟 +1 分（最高 +4 分）",
                    value = record.readingMinutes,
                    unit = "分钟",
                    onValueChange = { record = record.copy(readingMinutes = it) }
                )
            }

            // 刷牙
            item {
                HealthItemCard(
                    title = "刷牙",
                    description = "每次 +1 分（最高 +2 分，早晚各一次）",
                    value = record.teethBrushings,
                    unit = "次",
                    onValueChange = { record = record.copy(teethBrushings = it) }
                )
            }

            // 洗牙
            item {
                BooleanHealthItemCard(
                    title = "洗牙",
                    description = "当天洗牙 +5 分（建议每半年一次）",
                    value = record.dentalCleaning,
                    onValueChange = { record = record.copy(dentalCleaning = it) }
                )
            }

            // 扣分项标题
            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    "扣分项",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF44336),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            // 抽烟
            item {
                HealthItemCard(
                    title = "抽烟",
                    description = "每支 -2 分（最高 -10 分）",
                    value = record.cigarettesSmoked,
                    unit = "支",
                    onValueChange = { record = record.copy(cigarettesSmoked = it) }
                )
            }

            // 饮酒
            item {
                HealthItemCard(
                    title = "饮酒",
                    description = "每杯 -3 分（最高 -9 分）",
                    value = record.alcoholDrinks,
                    unit = "杯",
                    onValueChange = { record = record.copy(alcoholDrinks = it) }
                )
            }

            // 含糖食品
            item {
                HealthItemCard(
                    title = "含糖食品",
                    description = "每次 -2 分（最高 -6 分）",
                    value = record.sugarIntake,
                    unit = "次",
                    onValueChange = { record = record.copy(sugarIntake = it) }
                )
            }

            // 油炸食品
            item {
                HealthItemCard(
                    title = "油炸食品",
                    description = "每份 -3 分（最高 -9 分）",
                    value = record.friedFoodServings,
                    unit = "份",
                    onValueChange = { record = record.copy(friedFoodServings = it) }
                )
            }

            // 屏幕时间
            item {
                FloatHealthItemCard(
                    title = "屏幕时间",
                    description = "每小时 -1 分（最高 -5 分）",
                    value = record.screenTimeHours,
                    unit = "小时",
                    onValueChange = { record = record.copy(screenTimeHours = it) }
                )
            }

            // 夜宵
            item {
                BooleanHealthItemCard(
                    title = "夜宵",
                    description = "吃夜宵 -3 分",
                    value = record.lateNightSnack,
                    onValueChange = { record = record.copy(lateNightSnack = it) }
                )
            }

            // 久坐
            item {
                HealthItemCard(
                    title = "久坐",
                    description = "每小时 -2 分（最高 -6 分）",
                    value = record.sedentaryHours,
                    unit = "小时",
                    onValueChange = { record = record.copy(sedentaryHours = it) }
                )
            }

            // 计算按钮
            item {
                Spacer(Modifier.height(16.dp))
                val computed = DailyHealthCalculator.calculateTotalScore(record)
                Button(
                    onClick = {
                        scope.launch {
                            calculatedRecord = computed
                            db.dailyHealthDao().insertRecord(computed)
                            // 保存即推：已登录时静默备份到云端，失败不打扰（云同步页可手动全量兜底）
                            if (com.example.healthme.auth.TokenStore.hasToken()) {
                                runCatching { HealthSyncApiClient.pushRecord(computed) }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = calculatedRecord != computed
                ) {
                    Text("计算并保存")
                }
            }

            // 结果显示
            calculatedRecord?.let { result ->
                item {
                    Spacer(Modifier.height(16.dp))
                    ResultCard(result)
                }

                item {
                    ScoreDetailsCard(result)
                }
            }
        }
    }
}

@Composable
fun HealthItemCard(
    title: String,
    description: String,
    value: Int,
    unit: String,
    onValueChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(description, fontSize = 12.sp, color = Color.Gray)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (value > 0) onValueChange(value - 1) },
                        enabled = value > 0
                    ) {
                        Text("−", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "$value $unit",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = { onValueChange(value + 1) }) {
                        Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BooleanHealthItemCard(
    title: String,
    description: String,
    value: Boolean,
    onValueChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(description, fontSize = 12.sp, color = Color.Gray)
            }
            Switch(
                checked = value,
                onCheckedChange = onValueChange
            )
        }
    }
}

@Composable
fun FloatHealthItemCard(
    title: String,
    description: String,
    value: Float,
    unit: String,
    onValueChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(description, fontSize = 12.sp, color = Color.Gray)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (value > 0f) onValueChange(value - 0.5f) },
                        enabled = value > 0f
                    ) {
                        Text("−", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "$value $unit",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = { onValueChange(value + 0.5f) }) {
                        Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ResultCard(record: DailyHealthRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (record.totalScore >= 0) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "今日总分",
                fontSize = 16.sp,
                color = Color.Gray
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "${record.totalScore} 分",
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                color = if (record.totalScore >= 0) Color(0xFF4CAF50) else Color(0xFFF44336)
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("加分", fontSize = 14.sp, color = Color.Gray)
                    Text(
                        "+${record.bonusScore}",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4CAF50)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("扣分", fontSize = 14.sp, color = Color.Gray)
                    Text(
                        "${record.penaltyScore}",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF44336)
                    )
                }
            }
        }
    }
}

@Composable
fun ScoreDetailsCard(record: DailyHealthRecord) {
    val details = DailyHealthCalculator.getScoreDetails(record)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                "评分明细",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            details.forEach { detail ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(detail.name, fontSize = 14.sp)
                        Text(detail.detail, fontSize = 12.sp, color = Color.Gray)
                    }
                    Text(
                        if (detail.score >= 0) "+${detail.score}" else "${detail.score}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (detail.score >= 0) Color(0xFF4CAF50) else Color(0xFFF44336)
                    )
                }
            }
        }
    }
}
