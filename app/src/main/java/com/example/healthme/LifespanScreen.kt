package com.example.healthme

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifespanScreen(navController: NavController, @Suppress("UNUSED_PARAMETER") userId: Int) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()

    var factors by remember { mutableStateOf<LifespanFactors?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showResult by remember { mutableStateOf(false) }
    var isPaidUser by remember { mutableStateOf(false) }
    var factorModels by remember { mutableStateOf<List<LifespanFactorModel>>(emptyList()) }

    LaunchedEffect(userId) {
        factors = db.lifespanDao().getFactors(userId)
        // 获取用户付费状态
        val user = db.userDao().getUserById(userId)
        isPaidUser = user?.isPaidUser ?: false
        // 获取数据模型
        factorModels = db.lifespanDao().getAllFactorModels() ?: emptyList()
        isLoading = false
    }

    val calculatedResult = remember(factors) {
        factors?.let { LifespanCalculator.calculate(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("寿命计算") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    InnateSection(
                        factors = factors,
                        onFatherChange = { newAge ->
                            factors = factors?.copy(fatherLifespan = newAge)
                        },
                        onMotherChange = { newAge ->
                            factors = factors?.copy(motherLifespan = newAge)
                        },
                        onFatherAliveChange = { alive ->
                            factors = factors?.copy(fatherAlive = alive)
                        },
                        onMotherAliveChange = { alive ->
                            factors = factors?.copy(motherAlive = alive)
                        }
                    )
                }

                item {
                    Text("后天因素", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }

                items(LifespanCalculator.getFactorItems()) { factorItem ->
                    FactorItemCard(
                        factorItem = factorItem,
                        currentValue = factors?.let { LifespanCalculator.getFactorValue(it, factorItem.key) } ?: 0,
                        onValueChange = { newValue ->
                            factors = factors?.let { LifespanCalculator.updateFactorValue(it, factorItem.key, newValue) }
                        }
                    )
                }

                item {
                    Button(
                        onClick = {
                            scope.launch {
                                calculatedResult?.let { result ->
                                    android.util.Log.d("MyApp", "=== 寿命计算详情 ===")
                                    android.util.Log.d("MyApp", "先天: 父亲${result.fatherLifespan}岁(${if(result.fatherAlive) "在世" else "已故"}), 母亲${result.motherLifespan}岁(${if(result.motherAlive) "在世" else "已故"})")
                                    android.util.Log.d("MyApp", "先天寿命 = ${result.innateLifespan}岁")
                                    android.util.Log.d("MyApp", "后天总分 = ${result.totalScore}分")
                                    android.util.Log.d("MyApp", "预计寿命 = ${result.predictedLifespan}岁")
                                    android.util.Log.d("MyApp", "后天明细: 吸烟=${result.smoking}, 喝酒=${result.drinking}, 糖=${result.sugar}, 烫=${result.hotFood}, 腌制=${result.preservedFried}, 运动=${result.exercise}, 昼夜=${result.dayNightExercise}, 经济=${result.economicCondition}, 压力=${result.psychologicalStress}, 久坐=${result.sedentary}, 夜宵=${result.lateNightSnack}, 睡眠=${result.sleep}, 喝茶=${result.tea}, 车房=${result.newClothesCarHouse}, 吃饭=${result.regularMeals}, 说话=${result.talking}, 生气=${result.anger}, 晒太阳=${result.sunExposure}")
                                    db.lifespanDao().insertFactors(result)
                                    factors = result
                                    showResult = true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = factors?.fatherLifespan != null && factors?.motherLifespan != null
                    ) {
                        Text("计算寿命", fontSize = 16.sp)
                    }
                }

                if (showResult && calculatedResult != null) {
                    item {
                        ResultSection(result = calculatedResult)
                    }

                    // 付费用户可以查看分数明细和公式关键字
                    if (isPaidUser && factorModels.isNotEmpty()) {
                        item {
                            ScoreDetailsSection(result = calculatedResult, factorModels = factorModels)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InnateSection(
    factors: LifespanFactors?,
    onFatherChange: (Int?) -> Unit,
    onMotherChange: (Int?) -> Unit,
    onFatherAliveChange: (Boolean) -> Unit,
    onMotherAliveChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("先天因素", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))

            // 父亲
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("父亲", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    AliveStatusButton(
                        text = "在世",
                        selected = factors?.fatherAlive == true,
                        onClick = { onFatherAliveChange(true) }
                    )
                    Spacer(Modifier.width(4.dp))
                    AliveStatusButton(
                        text = "已故",
                        selected = factors?.fatherAlive == false,
                        onClick = { onFatherAliveChange(false) }
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = factors?.fatherLifespan?.toString() ?: "",
                    onValueChange = { onFatherChange(it.toIntOrNull()) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (factors?.fatherAlive == true) "当前年龄（岁）" else "寿命（岁）") }
                )
            }

            Spacer(Modifier.height(12.dp))

            // 母亲
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("母亲", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    AliveStatusButton(
                        text = "在世",
                        selected = factors?.motherAlive == true,
                        onClick = { onMotherAliveChange(true) }
                    )
                    Spacer(Modifier.width(4.dp))
                    AliveStatusButton(
                        text = "已故",
                        selected = factors?.motherAlive == false,
                        onClick = { onMotherAliveChange(false) }
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = factors?.motherLifespan?.toString() ?: "",
                    onValueChange = { onMotherChange(it.toIntOrNull()) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (factors?.motherAlive == true) "当前年龄（岁）" else "寿命（岁）") }
                )
            }

            if (factors?.fatherLifespan != null && factors?.motherLifespan != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "先天寿命 = (${factors.fatherLifespan} + ${factors.motherLifespan}) / 2 = ${LifespanCalculator.calculateInnateLifespan(factors.fatherLifespan, factors.motherLifespan)}岁",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FactorItemCard(
    factorItem: FactorItem,
    currentValue: Int,
    onValueChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(factorItem.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(factorItem.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                factorItem.options.forEach { option ->
                    FilterChip(
                        selected = currentValue == option.score,
                        onClick = { onValueChange(option.score) },
                        label = { Text(option.label, fontSize = 12.sp) }
                    )
                }
            }
        }
    }
}

@Composable
fun ResultSection(result: LifespanFactors) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("计算结果", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("先天寿命", fontSize = 14.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("${result.innateLifespan}岁", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("后天总分", fontSize = 14.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("${result.totalScore}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (result.totalScore >= 0) Color(0xFF4CAF50) else Color(0xFFF44336))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("预计寿命", fontSize = 14.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("${result.predictedLifespan}岁", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "公式：${result.innateLifespan} + (${result.totalScore}) = ${result.predictedLifespan}岁",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
fun ScoreDetailsSection(result: LifespanFactors, factorModels: List<LifespanFactorModel> = emptyList()) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("分数明细", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "付费用户专享 · 公式关键字可见",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))

            val details = LifespanCalculator.getScoreDetails(result)
            val modelMap = factorModels.associateBy { it.factorKey }
            val factorKeys = listOf(
                "smoking", "drinking", "sugar", "hotFood", "preservedFried",
                "exercise", "dayNightExercise", "economicCondition", "psychologicalStress",
                "sedentary", "lateNightSnack", "sleep", "tea", "newClothesCarHouse",
                "regularMeals", "talking", "anger", "sunExposure"
            )

            details.forEachIndexed { index, detail ->
                val model = modelMap[factorKeys.getOrElse(index) { "" }]
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(detail.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (detail.score > 0) "+${detail.score}" else detail.score.toString(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (detail.score >= 0) Color(0xFF4CAF50) else Color(0xFFF44336)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(detail.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (model != null) {
                            Text(
                                "关键字: ${model.formulaKeyword}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

data class FactorItem(
    val key: String,
    val name: String,
    val description: String,
    val options: List<FactorOption>
)

data class FactorOption(
    val score: Int,
    val label: String
)

@Composable
fun AliveStatusButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface

    val modifier = if (selected) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = backgroundColor
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 12.sp,
            color = textColor
        )
    }
}
