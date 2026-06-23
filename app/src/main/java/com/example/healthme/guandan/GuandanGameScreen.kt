package com.example.healthme.guandan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.compose.ui.platform.LocalContext
import com.example.healthme.GameRecordManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.mapNotNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuandanGameScreen(navController: NavController, @Suppress("UNUSED_PARAMETER") userId: Int) {
    var gameState by remember { mutableStateOf(GuandanViewModel.createInitialState()) }
    var message by remember { mutableStateOf("点击「开始游戏」发牌") }
    val context = LocalContext.current
    var gameRecordSaved by remember { mutableStateOf(false) }

    // 游戏结束时保存记录
    LaunchedEffect(gameState.phase) {
        if (gameState.phase == GamePhase.GAME_END && !gameRecordSaved) {
            gameRecordSaved = true
            val isWin = gameState.roundWinner == PlayerPosition.SELF || gameState.roundWinner == PlayerPosition.TOP
            val result = if (gameState.scores[PlayerPosition.SELF]!! > 0) "win" else "lose"
            GameRecordManager.saveGameRecord(
                context = context,
                userId = userId,
                gameType = "guandan",
                gameMode = "single",
                result = result,
                score = gameState.scores[PlayerPosition.SELF]!!
            )
        }
    }

    // 30秒倒计时 - 仅当玩家回合时计时
    LaunchedEffect(gameState.currentPlayer, gameState.phase) {
        if (gameState.phase == GamePhase.PLAYING && gameState.currentPlayer == PlayerPosition.SELF) {
            while (gameState.timeRemaining > 0) {
                delay(1000)
                gameState = GuandanViewModel.tickTimer(gameState)
            }
            // 超时处理
            if (gameState.isTimeOut) {
                val result = GuandanViewModel.handleTimeout(gameState)
                gameState = result.first
                message = result.second
            }
        }
    }

    // AI 自动出牌 - 使用 snapshotFlow 观察状态变化
    LaunchedEffect(Unit) {
        snapshotFlow { gameState }
            .mapNotNull { gs ->
                if (gs.phase == GamePhase.PLAYING && gs.currentPlayer != PlayerPosition.SELF) gs.currentPlayer else null
            }
            .collect { currentPlayer ->
                delay(800) // 模拟思考时间
                val result = GuandanViewModel.aiPlay(gameState, currentPlayer)
                gameState = result.first
                message = result.second
            }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("掼蛋游戏") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GameInfoBar(gameState)
            Spacer(Modifier.height(8.dp))
            OpponentHand(gameState, PlayerPosition.TOP)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpponentHand(gameState, PlayerPosition.LEFT)
                PlayArea(gameState, Modifier.weight(1f))
                OpponentHand(gameState, PlayerPosition.RIGHT)
            }
            Spacer(Modifier.height(8.dp))
            SelfHand(gameState) { selectedCards ->
                gameState = gameState.copy(selfSelectedCards = selectedCards)
            }
            Spacer(Modifier.height(8.dp))
            ActionButtons(
                gameState = gameState,
                onPlay = {
                    val result = GuandanViewModel.playCards(gameState)
                    gameState = result.first
                    message = result.second
                },
                onPass = {
                    val result = GuandanViewModel.passTurn(gameState)
                    gameState = result.first
                    message = result.second
                },
                onStart = {
                    gameState = GuandanViewModel.startNewGame()
                    message = "游戏开始！当前级牌：${gameState.levelRank.displayName}"
                },
                onHint = {
                    message = GuandanViewModel.getHint(gameState)
                }
            )
            if (message.isNotEmpty()) {
                Text(
                    text = message,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun GameInfoBar(gameState: GameState) {
    val timerColor = if (gameState.currentPlayer == PlayerPosition.SELF && gameState.phase == GamePhase.PLAYING) {
        if (gameState.timeRemaining <= 10) Color.Red else Color(0xFF4CAF50)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("级牌: ${gameState.levelRank.displayName}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("回合: ${if (gameState.phase == GamePhase.PLAYING) "进行中" else "未开始"}", fontSize = 14.sp)
                Text("当前: ${gameState.currentPlayer.displayName}", fontSize = 14.sp)
            }
            if (gameState.phase == GamePhase.PLAYING && gameState.currentPlayer == PlayerPosition.SELF) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "出牌倒计时: ${gameState.timeRemaining}s",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = timerColor
                )
            }
        }
    }
}

@Composable
fun OpponentHand(gameState: GameState, position: PlayerPosition) {
    val hand = gameState.players[position] ?: emptyList()
    val cardCount = hand.size

    Column(
        modifier = Modifier.width(80.dp).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(position.displayName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(70.dp)
                .background(Color(0xFF4A6FA5), RoundedCornerShape(4.dp))
                .border(1.dp, Color.White, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("${cardCount}张", fontSize = 12.sp, color = Color.White)
        }
        if (gameState.lastPlayer == position && gameState.lastPlay != null) {
            Spacer(Modifier.height(4.dp))
            LastPlayDisplay(gameState.lastPlay)
        }
    }
}

@Composable
fun PlayArea(gameState: GameState, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (gameState.lastPlay != null && gameState.lastPlayer != gameState.currentPlayer) {
                Text("上一手牌:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LastPlayDisplay(gameState.lastPlay)
            } else {
                Text(
                    if (gameState.phase == GamePhase.PLAYING) "请出牌" else "等待开始",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (gameState.selfSelectedCards.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("已选:", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                SelectedCardsDisplay(gameState.selfSelectedCards)
            }
        }
    }
}

@Composable
fun LastPlayDisplay(play: PlayCombination) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(50.dp)
    ) {
        items(play.cards) { card ->
            MiniCardView(card)
        }
    }
}

@Composable
fun SelectedCardsDisplay(cards: List<Card>) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(50.dp)
    ) {
        items(cards) { card ->
            MiniCardView(card, isSelected = true)
        }
    }
}

@Composable
fun MiniCardView(card: Card, isSelected: Boolean = false) {
    val bgColor = when {
        isSelected -> Color(0xFFFFEB3B)
        card.suit.isRed -> Color(0xFFFFEBEE)
        else -> Color.White
    }
    val textColor = if (card.suit.isRed) Color(0xFFD32F2F) else Color.Black

    Box(
        modifier = Modifier
            .width(32.dp)
            .height(44.dp)
            .background(bgColor, RoundedCornerShape(3.dp))
            .border(1.dp, if (isSelected) Color(0xFFFF9800) else Color.Gray, RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = card.displayText(),
            fontSize = 10.sp,
            color = textColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun SelfHand(gameState: GameState, onCardSelect: (List<Card>) -> Unit) {
    val hand = gameState.players[PlayerPosition.SELF] ?: emptyList()
    val selectedCards = gameState.selfSelectedCards

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("我的手牌 (${hand.size}张)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy((-12).dp),
            modifier = Modifier.height(100.dp)
        ) {
            items(hand) { card ->
                val isSelected = selectedCards.contains(card)
                HandCardView(
                    card = card,
                    isSelected = isSelected,
                    levelRank = gameState.levelRank,
                    onClick = {
                        val newSelected = if (isSelected) {
                            selectedCards - card
                        } else {
                            selectedCards + card
                        }
                        onCardSelect(newSelected)
                    }
                )
            }
        }
    }
}

@Composable
fun HandCardView(
    card: Card,
    isSelected: Boolean,
    levelRank: Rank,
    onClick: () -> Unit
) {
    val bgColor = when {
        isSelected -> Color(0xFFFFEB3B)
        card.suit.isRed -> Color(0xFFFFEBEE)
        else -> Color.White
    }
    val textColor = if (card.suit.isRed) Color(0xFFD32F2F) else Color.Black
    val offsetY = if (isSelected) (-16).dp else 0.dp

    Box(
        modifier = Modifier
            .width(48.dp)
            .height(72.dp)
            .offset(y = offsetY)
            .background(bgColor, RoundedCornerShape(6.dp))
            .border(
                2.dp,
                if (isSelected) Color(0xFFFF9800) else Color(0xFFBDBDBD),
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = card.displayText(),
                fontSize = 14.sp,
                fontWeight = if (card.rank == levelRank) FontWeight.Bold else FontWeight.Normal,
                color = textColor
            )
            if (card.rank == levelRank) {
                Text("级", fontSize = 8.sp, color = Color(0xFFFF5722))
            }
        }
    }
}

@Composable
fun ActionButtons(
    gameState: GameState,
    onPlay: () -> Unit,
    onPass: () -> Unit,
    onStart: () -> Unit,
    onHint: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (gameState.phase == GamePhase.NOT_STARTED || gameState.phase == GamePhase.GAME_END) {
            Button(onClick = onStart) {
                Text("开始游戏")
            }
        } else {
            Button(
                onClick = onPlay,
                enabled = gameState.currentPlayer == PlayerPosition.SELF && gameState.selfSelectedCards.isNotEmpty()
            ) {
                Text("出牌")
            }
            OutlinedButton(
                onClick = onPass,
                enabled = gameState.currentPlayer == PlayerPosition.SELF &&
                    gameState.lastPlay != null && gameState.lastPlayer != PlayerPosition.SELF
            ) {
                Text("不出")
            }
            OutlinedButton(onClick = onHint) {
                Text("提示")
            }
        }
    }
}
