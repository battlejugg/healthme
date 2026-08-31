package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataModelScreen(onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf<List<LifespanFactorModel>>(emptyList()) }
    var showEditDialog by remember { mutableStateOf(false) }
    var selectedModel by remember { mutableStateOf<LifespanFactorModel?>(null) }

    LaunchedEffect(Unit) {
        scope.launch {
            val count = db.lifespanDao().getFactorModelCount()
            if (count == 0) {
                // 初始化18项数据模型
                initializeFactorModels(db)
            }
            models = db.lifespanDao().getAllFactorModels() ?: emptyList()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("数据模型管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "共 ${models.size} 项因子",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            items(models) { model ->
                FactorModelCard(
                    model = model,
                    onEdit = {
                        selectedModel = model
                        showEditDialog = true
                    }
                )
            }
        }
    }

    if (showEditDialog && selectedModel != null) {
        EditFactorModelDialog(
            model = selectedModel!!,
            onDismiss = { showEditDialog = false },
            onSave = { updatedModel ->
                scope.launch {
                    db.lifespanDao().insertFactorModel(updatedModel)
                    models = db.lifespanDao().getAllFactorModels() ?: emptyList()
                    showEditDialog = false
                }
            }
        )
    }
}

@Composable
fun FactorModelCard(
    model: LifespanFactorModel,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${model.sortOrder}. ${model.factorName}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        model.description,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "编辑",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "权重: ${if (model.weight > 0) "+${model.weight}" else model.weight}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (model.weight >= 0) Color(0xFF4CAF50) else Color(0xFFF44336)
                )
                Text(
                    "关键字: ${model.formulaKeyword}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditFactorModelDialog(
    model: LifespanFactorModel,
    onDismiss: () -> Unit,
    onSave: (LifespanFactorModel) -> Unit
) {
    var factorName by remember { mutableStateOf(model.factorName) }
    var description by remember { mutableStateOf(model.description) }
    var formulaKeyword by remember { mutableStateOf(model.formulaKeyword) }
    var weight by remember { mutableStateOf(model.weight.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑数据模型") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = factorName,
                    onValueChange = { factorName = it },
                    label = { Text("因子名称") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("描述") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = formulaKeyword,
                    onValueChange = { formulaKeyword = it },
                    label = { Text("公式关键字（付费用户可见）") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text("权重") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    model.copy(
                        factorName = factorName,
                        description = description,
                        formulaKeyword = formulaKeyword,
                        weight = weight.toIntOrNull() ?: model.weight
                    )
                )
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

suspend fun initializeFactorModels(db: AppDatabase) {
    val models = listOf(
        LifespanFactorModel("smoking", "吸烟", "小到大减3到7岁", "尼古丁抑制", -3, 1, "[{\"score\":0,\"label\":\"不吸烟\"},{\"score\":-3,\"label\":\"少量\"},{\"score\":-5,\"label\":\"中等\"},{\"score\":-7,\"label\":\"大量\"}]"),
        LifespanFactorModel("drinking", "喝酒", "小到大减3到7岁", "酒精代谢负担", -3, 2, "[{\"score\":0,\"label\":\"不喝酒\"},{\"score\":-3,\"label\":\"少量\"},{\"score\":-5,\"label\":\"中等\"},{\"score\":-7,\"label\":\"大量\"}]"),
        LifespanFactorModel("sugar", "糖", "减1到3岁", "血糖波动", -1, 3, "[{\"score\":0,\"label\":\"不吃\"},{\"score\":-1,\"label\":\"少量\"},{\"score\":-2,\"label\":\"中等\"},{\"score\":-3,\"label\":\"大量\"}]"),
        LifespanFactorModel("hotFood", "烫", "减1到2岁", "食道黏膜损伤", -1, 4, "[{\"score\":0,\"label\":\"不吃烫食\"},{\"score\":-1,\"label\":\"偶尔\"},{\"score\":-2,\"label\":\"经常\"}]"),
        LifespanFactorModel("preservedFried", "腌制、油炸", "减1到3岁", "亚硝酸盐积累", -1, 5, "[{\"score\":0,\"label\":\"不吃\"},{\"score\":-1,\"label\":\"少量\"},{\"score\":-2,\"label\":\"中等\"},{\"score\":-3,\"label\":\"大量\"}]"),
        LifespanFactorModel("exercise", "运动量", "适量加2，少多减1岁", "心肺功能提升", 2, 6, "[{\"score\":-1,\"label\":\"不运动\"},{\"score\":2,\"label\":\"适量\"},{\"score\":-1,\"label\":\"过多\"}]"),
        LifespanFactorModel("dayNightExercise", "白天或黑夜", "白天运动加2，晚上减1岁", "生物钟调节", 2, 7, "[{\"score\":0,\"label\":\"不运动\"},{\"score\":2,\"label\":\"白天\"},{\"score\":-1,\"label\":\"晚上\"}]"),
        LifespanFactorModel("economicCondition", "经济条件", "条件好加1到3岁", "医疗资源获取", 1, 8, "[{\"score\":0,\"label\":\"差\"},{\"score\":1,\"label\":\"一般\"},{\"score\":2,\"label\":\"好\"},{\"score\":3,\"label\":\"很好\"}]"),
        LifespanFactorModel("psychologicalStress", "心理压力", "减1到3岁", "皮质醇水平", -1, 9, "[{\"score\":0,\"label\":\"无压力\"},{\"score\":-1,\"label\":\"小\"},{\"score\":-2,\"label\":\"中\"},{\"score\":-3,\"label\":\"大\"}]"),
        LifespanFactorModel("sedentary", "久坐", "打牌等根据程度减1到3岁", "血液循环障碍", -1, 10, "[{\"score\":0,\"label\":\"不久坐\"},{\"score\":-1,\"label\":\"偶尔\"},{\"score\":-2,\"label\":\"经常\"},{\"score\":-3,\"label\":\"严重\"}]"),
        LifespanFactorModel("lateNightSnack", "夜宵", "减1到3岁", "消化系统负担", -1, 11, "[{\"score\":0,\"label\":\"不吃\"},{\"score\":-1,\"label\":\"偶尔\"},{\"score\":-2,\"label\":\"经常\"},{\"score\":-3,\"label\":\"每天\"}]"),
        LifespanFactorModel("sleep", "睡眠", "加2到减3岁", "细胞修复时间", 2, 12, "[{\"score\":2,\"label\":\"充足\"},{\"score\":0,\"label\":\"一般\"},{\"score\":-1,\"label\":\"不足\"},{\"score\":-3,\"label\":\"严重不足\"}]"),
        LifespanFactorModel("tea", "喝茶", "加1到3岁", "茶多酚抗氧化", 1, 13, "[{\"score\":0,\"label\":\"不喝\"},{\"score\":1,\"label\":\"偶尔\"},{\"score\":2,\"label\":\"经常\"},{\"score\":3,\"label\":\"每天\"}]"),
        LifespanFactorModel("newClothesCarHouse", "新衣服车房", "减1到3岁", "化学物质暴露", -1, 14, "[{\"score\":0,\"label\":\"无\"},{\"score\":-1,\"label\":\"有\"},{\"score\":-2,\"label\":\"多\"},{\"score\":-3,\"label\":\"很多\"}]"),
        LifespanFactorModel("regularMeals", "准时吃饭", "晚饭早吃，加1到2岁", "胃肠节律", 1, 15, "[{\"score\":0,\"label\":\"不准时\"},{\"score\":1,\"label\":\"准时\"},{\"score\":2,\"label\":\"很准时\"}]"),
        LifespanFactorModel("talking", "说话", "从少到多，减1到2岁", "声带磨损", -1, 16, "[{\"score\":0,\"label\":\"少\"},{\"score\":-1,\"label\":\"中\"},{\"score\":-2,\"label\":\"多\"}]"),
        LifespanFactorModel("anger", "激动生气", "容易激动减1，生气减2", "心血管压力", -1, 17, "[{\"score\":0,\"label\":\"平静\"},{\"score\":-1,\"label\":\"容易激动\"},{\"score\":-2,\"label\":\"经常生气\"}]"),
        LifespanFactorModel("sunExposure", "晒太阳", "加1到2岁", "维生素D合成", 1, 18, "[{\"score\":0,\"label\":\"不晒\"},{\"score\":1,\"label\":\"偶尔\"},{\"score\":2,\"label\":\"经常\"}]")
    )
    
    val startTime = System.currentTimeMillis()
    db.lifespanDao().insertFactorModels(models)
    val elapsed = System.currentTimeMillis() - startTime
    android.util.Log.d("BatchWritePerf", "insertFactorModels: ${models.size} models in ${elapsed}ms (batch)")
}
