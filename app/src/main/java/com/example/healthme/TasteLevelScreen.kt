package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TasteLevel { Light, Medium, Heavy }

val TasteLevel.displayName: String
    get() = when (this) {
        TasteLevel.Light -> "轻度"
        TasteLevel.Medium -> "中度"
        TasteLevel.Heavy -> "重度"
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasteLevelScreen(navController: NavController, userId: Int, tasteName: String, tasteId: String) {
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    var selectedLevel by remember { mutableStateOf(TasteLevel.Medium) }
    var tip by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tasteName) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("选择" + tasteName + "偏好", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TasteLevel.values().forEach { level ->
                    FilterChip(
                        selected = selectedLevel == level,
                        onClick = { selectedLevel = level },
                        label = { Text(level.displayName, fontSize = 18.sp) },
                        modifier = Modifier.weight(1f).height(60.dp)
                    )
                }
            }
            
            Text("当前选择：" + selectedLevel.displayName, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
            
            Button(
                onClick = {
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                    scope.launch {
                        db.tasteDao().addTasteRecord(
                            TasteRecord(
                                userId = userId,
                                date = date,
                                tasteType = tasteId,
                                tasteLevel = selectedLevel.name
                            )
                        )
                    }
                    tip = "保存成功"
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存", fontSize = 18.sp)
            }
            
            if (tip.isNotEmpty()) {
                Text(tip, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
