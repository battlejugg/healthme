package com.example.healthme.chess

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessReplayScreen(
    recordManager: ChessRecordManager,
    onBack: () -> Unit
) {
    var selectedRecord by remember { mutableStateOf<ChessGameRecord?>(null) }
    var currentMoveIndex by remember { mutableStateOf(0) }
    val records = recordManager.getRecords()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selectedRecord == null) "棋谱回放" else "对局回放") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedRecord != null) {
                            selectedRecord = null
                        } else {
                            onBack()
                        }
                    }) {
                        Text("←", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            )
        }
    ) { padding ->
        if (selectedRecord == null) {
            // 棋谱列表
            RecordList(
                records = records,
                onRecordClick = { record ->
                    selectedRecord = record
                    currentMoveIndex = 0
                }
            )
        } else {
            // 回放界面
            ReplayView(
                record = selectedRecord!!,
                currentMoveIndex = currentMoveIndex,
                onMoveIndexChange = { currentMoveIndex = it }
            )
        }
    }
}

@Composable
fun RecordList(
    records: List<ChessGameRecord>,
    onRecordClick: (ChessGameRecord) -> Unit
) {
    if (records.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("暂无棋谱记录", fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text("完成一局游戏后，棋谱将自动保存", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(records) { record ->
                RecordCard(
                    record = record,
                    onClick = { onRecordClick(record) }
                )
            }
        }
    }
}

@Composable
fun RecordCard(
    record: ChessGameRecord,
    onClick: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val resultText = when (record.result) {
        GameResult.WIN -> "胜"
        GameResult.LOSE -> "负"
        GameResult.DRAW -> "和"
        GameResult.ONGOING -> "进行中"
    }
    val difficultyText = when (record.aiDifficulty) {
        0 -> "简单"
        1 -> "中等"
        2 -> "困难"
        3 -> "大师"
        else -> "联网"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = dateFormat.format(Date(record.date)),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "难度: $difficultyText | 步数: ${record.totalMoves}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = when (record.result) {
                    GameResult.WIN -> MaterialTheme.colorScheme.primary
                    GameResult.LOSE -> MaterialTheme.colorScheme.error
                    GameResult.DRAW -> MaterialTheme.colorScheme.tertiary
                    GameResult.ONGOING -> MaterialTheme.colorScheme.secondary
                }
            ) {
                Text(
                    text = resultText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun ReplayView(
    record: ChessGameRecord,
    currentMoveIndex: Int,
    onMoveIndexChange: (Int) -> Unit
) {
    // 按当前步数同步构建棋盘（remember 随步数变化重建，保证 UI 与计数器一致）
    val engine = remember(currentMoveIndex) {
        ChessEngine().apply {
            setupBoard()
            for (i in 0 until currentMoveIndex) {
                if (i < record.moves.size) {
                    val move = record.moves[i]
                    movePiece(move.fromPosition, move.toPosition)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 棋盘
        ChessBoardScreen(
            engine = engine,
            selectedPosition = null,
            validMoves = emptyList(),
            lastMove = if (currentMoveIndex > 0 && currentMoveIndex <= record.moves.size) {
                val move = record.moves[currentMoveIndex - 1]
                ChessMove(
                    piece = ChessPiece(type = move.pieceType, color = move.pieceColor, position = move.fromPosition),
                    from = move.fromPosition,
                    to = move.toPosition
                )
            } else null,
            isFlipped = record.playerColor == ChessPieceColor.BLACK,
            onPositionClick = { }
        )

        Spacer(Modifier.height(16.dp))

        // 控制按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(
                onClick = { onMoveIndexChange(0) },
                enabled = currentMoveIndex > 0
            ) {
                Text("⏮", fontSize = 24.sp)
            }
            IconButton(
                onClick = { if (currentMoveIndex > 0) onMoveIndexChange(currentMoveIndex - 1) },
                enabled = currentMoveIndex > 0
            ) {
                Text("◀", fontSize = 24.sp)
            }
            Text(
                text = "${currentMoveIndex} / ${record.moves.size}",
                modifier = Modifier.align(Alignment.CenterVertically),
                fontSize = 16.sp
            )
            IconButton(
                onClick = { if (currentMoveIndex < record.moves.size) onMoveIndexChange(currentMoveIndex + 1) },
                enabled = currentMoveIndex < record.moves.size
            ) {
                Text("▶", fontSize = 24.sp)
            }
            IconButton(
                onClick = { onMoveIndexChange(record.moves.size) },
                enabled = currentMoveIndex < record.moves.size
            ) {
                Text("⏭", fontSize = 24.sp)
            }
        }

        Spacer(Modifier.height(16.dp))

        // 游戏信息
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("对局信息", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(8.dp))
                Text("执棋: ${if (record.playerColor == ChessPieceColor.RED) "红方" else "黑方"}")
                Text("步数: ${record.totalMoves}")
                Text("结果: ${when (record.result) {
                    GameResult.WIN -> "胜利"
                    GameResult.LOSE -> "失败"
                    GameResult.DRAW -> "和棋"
                    GameResult.ONGOING -> "进行中"
                }}")
            }
        }
    }
}
