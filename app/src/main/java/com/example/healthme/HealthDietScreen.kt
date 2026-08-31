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

data class TasteOption(
    val id: String,
    val name: String,
    val description: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthDietScreen(navController: NavController, @Suppress("UNUSED_PARAMETER") userId: Int) {
    val tasteOptions = remember {
        try {
            listOf(
                TasteOption("salty", "咸度", "调节食物咸淡偏好"),
                TasteOption("spicy", "辣度", "调节食物辛辣偏好"),
                TasteOption("sweet", "甜度", "调节食物甜腻偏好"),
                TasteOption("bitter", "苦度", "调节食物苦涩偏好"),
                TasteOption("sour", "酸度", "调节食物酸爽偏好")
            )
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("饮食习惯") },
                navigationIcon = {
                    IconButton(onClick = {
                        try {
                            navController.popBackStack()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(tasteOptions) { option ->
                    TasteOptionCard(
                        option = option,
                        onClick = {
                            navController.navigate("taste_${option.id}/$userId")
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun TasteOptionCard(option: TasteOption, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().height(100.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(option.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(option.description, fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
