package com.example.healthme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

data class HealthModule(
    val id: String,
    val title: String,
    val description: String,
    val icon: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthModuleScreen(navController: NavController, userId: Int) {
    val healthModules = remember {
        listOf(
            HealthModule("daily_health", "生活方式评分", "每日健康行为量化评分", ""),
            HealthModule("steps", "走路步数", "记录每日步数数据", ""),
            HealthModule("sleep", "睡眠时长", "记录每日睡眠情况", ""),
            HealthModule("diet", "饮食习惯", "记录每日饮食摄入", ""),
            HealthModule("light", "光照时间", "记录每日光照暴露", ""),
            HealthModule("lifespan", "寿命计算", "基于先天后天因素计算预计寿命", "")
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("健康板块") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(healthModules) { module ->
                HealthModuleCard(
                    module = module,
                    onClick = {
                        when (module.id) {
                            "daily_health" -> navController.navigate("daily_health/$userId")
                            "steps" -> navController.navigate("health_steps/$userId")
                            "sleep" -> navController.navigate("health_sleep/$userId")
                            "diet" -> navController.navigate("health_diet/$userId")
                            "light" -> navController.navigate("health_light/$userId")
                            "lifespan" -> navController.navigate("lifespan/$userId")
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun HealthModuleCard(module: HealthModule, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().height(120.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(module.icon, fontSize = 40.sp)
            Spacer(Modifier.width(24.dp))
            Column {
                Text(module.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(module.description, fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
