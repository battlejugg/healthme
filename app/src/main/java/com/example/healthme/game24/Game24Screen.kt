package com.example.healthme.game24

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.platform.LocalContext
import com.example.healthme.GameRecordManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class Game24ViewModel : ViewModel() {
    private val _gameState = MutableStateFlow(Game24State())
    val gameState: StateFlow<Game24State> = _gameState

    private var timerJob: kotlinx.coroutines.Job? = null

    init {
        startNewGame()
    }

    fun startNewGame() {
        timerJob?.cancel()
        _gameState.value = Game24State(
            cards = Game24Engine.generateSolvableCards(),
            timeRemaining = 30,
            round = _gameState.value.round,
            score = _gameState.value.score
        )
        startTimer()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_gameState.value.timeRemaining > 0) {
                delay(1000)
                _gameState.value = _gameState.value.copy(
                    timeRemaining = _gameState.value.timeRemaining - 1
                )
            }
            if (_gameState.value.timeRemaining <= 0) {
                _gameState.value = _gameState.value.copy(isGameOver = true)
            }
        }
    }

    fun addToExpression(value: String) {
        _gameState.value = _gameState.value.copy(
            currentExpression = _gameState.value.currentExpression + value
        )
    }

    fun clearExpression() {
        _gameState.value = _gameState.value.copy(currentExpression = "")
    }

    fun submitExpression() {
        val expr = _gameState.value.currentExpression
        val result = Game24Engine.evaluateExpression(expr)
        val isCorrect = result == 24

        if (isCorrect) {
            val timeBonus = _gameState.value.timeRemaining * 2
            val newScore = _gameState.value.score + 100 + timeBonus
            val newRound = _gameState.value.round + 1

            if (newRound > _gameState.value.totalRounds) {
                _gameState.value = _gameState.value.copy(
                    result = result,
                    isCorrect = true,
                    score = newScore,
                    isGameOver = true
                )
                timerJob?.cancel()
            } else {
                _gameState.value = _gameState.value.copy(
                    result = result,
                    isCorrect = true,
                    score = newScore,
                    round = newRound,
                    currentExpression = "",
                    cards = Game24Engine.generateSolvableCards(),
                    timeRemaining = 30
                )
            }
        } else {
            _gameState.value = _gameState.value.copy(
                result = result,
                isCorrect = false
            )
        }
    }

    fun nextRound() {
        clearExpression()
        startNewGame()
    }

    fun restartGame() {
        _gameState.value = Game24State()
        startNewGame()
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Game24Screen(
    @Suppress("UNUSED_PARAMETER") userId: String,
    onBack: () -> Unit,
    viewModel: Game24ViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val gameState by viewModel.gameState.collectAsState()
    val context = LocalContext.current
    val userIdInt = userId.toIntOrNull() ?: 0

    // 游戏结束时保存记录
    LaunchedEffect(gameState.isGameOver) {
        if (gameState.isGameOver && gameState.round > 1) {
            val completedRounds = gameState.round - 1
            val result = if (completedRounds > 0) "win" else "lose"
            GameRecordManager.saveGameRecord(
                context = context,
                userId = userIdInt,
                gameType = "game24",
                gameMode = "single",
                result = result,
                score = gameState.score
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("24分游戏 - 单机版") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 分数和回合信息
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("回合: ${gameState.round}/${gameState.totalRounds}", fontSize = 16.sp)
                Text("得分: ${gameState.score}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 倒计时
            val timerColor = if (gameState.timeRemaining <= 10) Color.Red else Color.Black
            Text(
                "剩余时间: ${gameState.timeRemaining}s",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = timerColor
            )

            Spacer(modifier = Modifier.height(24.dp))

            // 卡片显示
            Text("请用以下4个数字计算出24:", fontSize = 16.sp)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                gameState.cards.forEach { card ->
                    Card24Item(card, Modifier.padding(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 表达式输入区域
            Text("你的表达式:", fontSize = 16.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .border(2.dp, Color.Gray, RoundedCornerShape(8.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (gameState.currentExpression.isEmpty()) "点击按钮输入表达式" else gameState.currentExpression,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (gameState.currentExpression.isEmpty()) Color.Gray else Color.Black
                )
            }

            // 结果显示
            gameState.isCorrect?.let { correct ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (correct) "✓ 正确! +${100 + gameState.timeRemaining * 2}分" else "✗ 错误! 结果: ${gameState.result}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (correct) Color(0xFF4CAF50) else Color.Red
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 数字按钮
            Text("数字:", fontSize = 14.sp, color = Color.Gray)
            Spacer(modifier = Modifier.height(4.dp))
            LazyRow {
                items(gameState.cards) { card ->
                    Button(
                        onClick = { viewModel.addToExpression(card.value.toString()) },
                        modifier = Modifier.padding(4.dp)
                    ) {
                        Text(card.display, fontSize = 18.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 运算符按钮
            Text("运算符:", fontSize = 14.sp, color = Color.Gray)
            Spacer(modifier = Modifier.height(4.dp))
            Row {
                listOf("+", "-", "×", "÷", "(", ")").forEach { op ->
                    Button(
                        onClick = { viewModel.addToExpression(op) },
                        modifier = Modifier.padding(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))
                    ) {
                        Text(op, fontSize = 18.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 操作按钮
            Row {
                Button(
                    onClick = { viewModel.clearExpression() },
                    modifier = Modifier.padding(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Gray)
                ) {
                    Text("清除", fontSize = 16.sp)
                }

                Spacer(modifier = Modifier.width(16.dp))

                Button(
                    onClick = { viewModel.submitExpression() },
                    modifier = Modifier.padding(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) {
                    Text("提交", fontSize = 16.sp)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 游戏结束弹窗
            if (gameState.isGameOver) {
                GameOverDialog(
                    score = gameState.score,
                    totalRounds = gameState.totalRounds,
                    completedRounds = gameState.round - 1,
                    onRestart = { viewModel.restartGame() },
                    onBack = onBack
                )
            }
        }
    }
}

@Composable
fun Card24Item(card: Card24, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(80.dp, 100.dp)
            .border(2.dp, Color(0xFF2196F3), RoundedCornerShape(8.dp))
            .background(Color.White, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = card.display,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF2196F3)
        )
    }
}

@Composable
fun GameOverDialog(
    score: Int,
    totalRounds: Int,
    completedRounds: Int,
    onRestart: () -> Unit,
    onBack: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text("游戏结束!", textAlign = TextAlign.Center) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("最终得分: $score", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text("完成回合: $completedRounds/$totalRounds", fontSize = 16.sp)
            }
        },
        confirmButton = {
            Button(onClick = onRestart) {
                Text("再来一局")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onBack) {
                Text("返回")
            }
        }
    )
}
