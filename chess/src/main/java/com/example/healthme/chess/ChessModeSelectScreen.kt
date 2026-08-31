package com.example.healthme.chess

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessModeSelectScreen(
    onStartSinglePlayer: (ChessPieceColor, Int) -> Unit,
    onStartMultiplayer: () -> Unit,
    onViewRecords: () -> Unit,
    onBack: () -> Unit
) {
    var showDifficultyDialog by remember { mutableStateOf(false) }
    var selectedColor by remember { mutableStateOf(ChessPieceColor.RED) }
    var selectedDifficulty by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("象棋游戏") },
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(32.dp))

            Text(
                text = "选择游戏模式",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(32.dp))

            // 单机模式
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clickable { showDifficultyDialog = true },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("单机模式", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("与 AI 对战", fontSize = 14.sp)
                }
            }

            // 联网模式
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clickable { onStartMultiplayer() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("联网模式", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("与真人对战", fontSize = 14.sp)
                }
            }

            // 棋谱回放
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clickable { onViewRecords() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("棋谱回放", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("查看历史对局", fontSize = 14.sp)
                }
            }
        }
    }

    // 难度选择对话框
    if (showDifficultyDialog) {
        DifficultySelectDialog(
            onDismiss = { showDifficultyDialog = false },
            onConfirm = { color, difficulty ->
                showDifficultyDialog = false
                onStartSinglePlayer(color, difficulty)
            }
        )
    }
}

@Composable
fun DifficultySelectDialog(
    onDismiss: () -> Unit,
    onConfirm: (ChessPieceColor, Int) -> Unit
) {
    var selectedColor by remember { mutableStateOf(ChessPieceColor.RED) }
    var selectedDifficulty by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择难度") },
        text = {
            Column {
                // 颜色选择
                Text("选择执棋", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    FilterChip(
                        selected = selectedColor == ChessPieceColor.RED,
                        onClick = { selectedColor = ChessPieceColor.RED },
                        label = { Text("红方") }
                    )
                    FilterChip(
                        selected = selectedColor == ChessPieceColor.BLACK,
                        onClick = { selectedColor = ChessPieceColor.BLACK },
                        label = { Text("黑方") }
                    )
                }

                Spacer(Modifier.height(16.dp))

                // 难度选择
                Text("AI 难度", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                val difficulties = listOf("简单", "中等", "困难", "大师")
                difficulties.forEachIndexed { index, name ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedDifficulty = index }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedDifficulty == index,
                            onClick = { selectedDifficulty = index }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedColor, selectedDifficulty) }) {
                Text("开始游戏")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
