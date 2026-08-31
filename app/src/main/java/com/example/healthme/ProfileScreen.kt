package com.example.healthme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(navController: NavController, @Suppress("UNUSED_PARAMETER") userId: Int) {
    val db = AppDatabase.instance
    var userInfo by remember { mutableStateOf<UserInfo?>(null) }
    var user by remember { mutableStateOf<User?>(null) }
    var height by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var bmi by remember { mutableStateOf("BMI：--") }
    var gameRecords by remember { mutableStateOf(emptyList<GameRecord>()) }
    var guandanWins by remember { mutableStateOf(0) }
    var guandanTotal by remember { mutableStateOf(0) }
    var game24Wins by remember { mutableStateOf(0) }
    var game24Total by remember { mutableStateOf(0) }
    var showEditDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) } // 0: 个人信息, 1: 游戏记录, 2: 成就
    var achievementMap by remember { mutableStateOf<Map<com.example.healthme.AchievementType, Boolean>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            user = db.userDao().getUserById(userId)
            val info = db.userInfoDao().getUserInfo(userId) ?: UserInfo(userId).also { db.userInfoDao().initInfo(it) }
            userInfo = info
            height = info.height.toString()
            weight = info.weight.toString()
            val m = info.height / 100
            bmi = if (m > 0) "BMI：%.2f".format(info.weight / (m * m)) else "BMI：--"
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        // 加载游戏记录
        try {
            gameRecords = db.gameRecordDao().getRecords(userId, 10)
            guandanWins = db.gameRecordDao().getWinCount(userId, "guandan")
            guandanTotal = db.gameRecordDao().getTotalGames(userId, "guandan")
            game24Wins = db.gameRecordDao().getWinCount(userId, "game24")
            game24Total = db.gameRecordDao().getTotalGames(userId, "game24")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        // 加载成就状态
        achievementMap = com.example.healthme.GameRecordManager.getUserAchievements(
            MyApp.context,
            userId
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("个人中心") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        AnimatedIcon(
                            icon = Icons.Default.ArrowBack,
                            color = MaterialTheme.colorScheme.onSurface,
                            animationType = IconAnimationType.Breathing,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 顶部用户信息卡片
            UserHeaderCard(
                userInfo = userInfo,
                user = user,
                bmi = bmi,
                onEditClick = { showEditDialog = true }
            )

            // Tab选择
            TabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("个人信息") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("游戏记录") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("成就") }
                )
            }

            // Tab内容
            when (selectedTab) {
                0 -> PersonalInfoTab(
                    height = height,
                    weight = weight,
                    bmi = bmi,
                    onHeightChange = { height = it },
                    onWeightChange = { weight = it },
                    onSave = {
                        scope.launch {
                            val h = height.toFloatOrNull() ?: 0f
                            val w = weight.toFloatOrNull() ?: 0f
                            val newInfo = UserInfo(userId, h, w)
                            db.userInfoDao().updateInfo(newInfo)
                            val m = h / 100
                            bmi = if (m > 0) "BMI：%.2f".format(w / (m * m)) else "BMI：--"
                            userInfo = newInfo
                        }
                    }
                )
                1 -> GameRecordsTab(
                    gameRecords = gameRecords,
                    guandanWins = guandanWins,
                    guandanTotal = guandanTotal,
                    game24Wins = game24Wins,
                    game24Total = game24Total
                )
                2 -> AchievementsTab(
                    achievementMap = achievementMap,
                    guandanWins = guandanWins,
                    game24Wins = game24Wins,
                    guandanTotal = guandanTotal,
                    game24Total = game24Total
                )
            }

            // 退出登录按钮
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = { navController.navigate("login") { popUpTo("login") { inclusive = true } } },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                AnimatedIcon(
                    icon = Icons.Default.ExitToApp,
                    color = MaterialTheme.colorScheme.onSurface,
                    animationType = IconAnimationType.Bouncing,
                    size = 20.dp,
                    enableBackground = false
                )
                Spacer(Modifier.width(8.dp))
                Text("退出登录")
            }
        }

        // 编辑信息对话框
        if (showEditDialog) {
            AlertDialog(
                onDismissRequest = { showEditDialog = false },
                title = { Text("编辑个人信息") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = height,
                            onValueChange = { height = it },
                            label = { Text("身高 (cm)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = weight,
                            onValueChange = { weight = it },
                            label = { Text("体重 (kg)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            val h = height.toFloatOrNull() ?: 0f
                            val w = weight.toFloatOrNull() ?: 0f
                            val newInfo = UserInfo(userId, h, w)
                            db.userInfoDao().updateInfo(newInfo)
                            val m = h / 100
                            bmi = if (m > 0) "BMI：%.2f".format(w / (m * m)) else "BMI：--"
                            userInfo = newInfo
                        }
                        showEditDialog = false
                    }) {
                        Text("保存")
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { showEditDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

@Composable
fun UserHeaderCard(userInfo: UserInfo?, user: User?, bmi: String, onEditClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 头像
            if (!user?.avatarUrl.isNullOrEmpty()) {
                AsyncImage(
                    model = user?.avatarUrl,
                    contentDescription = "用户头像",
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedIcon(
                        icon = Icons.Default.Person,
                        color = Color.White,
                        animationType = IconAnimationType.Breathing,
                        size = 48.dp,
                        enableBackground = false
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = "用户 ${userInfo?.userId ?: 0}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = bmi,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            Spacer(Modifier.height(8.dp))

            Button(onClick = onEditClick) {
                AnimatedIcon(
                    icon = Icons.Default.Edit,
                    color = Color.White,
                    animationType = IconAnimationType.Breathing,
                    size = 16.dp,
                    enableBackground = false
                )
                Spacer(Modifier.width(4.dp))
                Text("编辑信息")
            }
        }
    }
}

@Composable
fun PersonalInfoTab(
    height: String,
    weight: String,
    bmi: String,
    onHeightChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onSave: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        item {
            Text("身体数据", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = height,
                onValueChange = onHeightChange,
                label = { Text("身高 (cm)") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = weight,
                onValueChange = onWeightChange,
                label = { Text("体重 (kg)") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                Text("保存")
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = bmi,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = getBmiCategory(bmi),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun GameRecordsTab(
    gameRecords: List<GameRecord>,
    guandanWins: Int,
    guandanTotal: Int,
    game24Wins: Int,
    game24Total: Int
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        item {
            // 统计卡片
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(
                    title = "掼蛋",
                    wins = guandanWins,
                    total = guandanTotal,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "24分",
                    wins = game24Wins,
                    total = game24Total,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))

            Text("最近游戏记录", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }

        items(gameRecords) { record ->
            GameRecordItem(record)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun StatCard(title: String, wins: Int, total: Int, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "$wins / $total",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text("胜率", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun GameRecordItem(record: GameRecord) {
    val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    val timeStr = dateFormat.format(Date(record.timestamp))
    val gameName = if (record.gameType == "guandan") "掼蛋" else "24分"
    val modeName = if (record.gameMode == "single") "单机" else "联机"
    val resultColor = when (record.result) {
        "win" -> Color(0xFF4CAF50)
        "lose" -> Color(0xFFF44336)
        else -> Color.Gray
    }
    val resultText = when (record.result) {
        "win" -> "胜利"
        "lose" -> "失败"
        else -> "超时"
    }

    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("$gameName - $modeName", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(timeStr, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                resultText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = resultColor
            )
        }
    }
}

@Composable
fun AchievementsTab(
    achievementMap: Map<com.example.healthme.AchievementType, Boolean>,
    guandanWins: Int,
    game24Wins: Int,
    guandanTotal: Int,
    game24Total: Int
) {
    val achievements = com.example.healthme.AchievementType.entries.map { type ->
        Achievement(
            title = type.title,
            description = type.description,
            isUnlocked = achievementMap[type] == true
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        item {
            Text("成就系统", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("已解锁: ${achievements.count { it.isUnlocked }} / ${achievements.size}", 
                 fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }

        items(achievements) { achievement ->
            AchievementItem(achievement)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun AchievementItem(achievement: Achievement) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (achievement.isUnlocked)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedIcon(
                icon = if (achievement.isUnlocked) Icons.Default.Star else Icons.Default.StarBorder,
                color = if (achievement.isUnlocked) Color(0xFFFFC107) else Color.Gray,
                animationType = if (achievement.isUnlocked) IconAnimationType.Pulsing else IconAnimationType.Breathing,
                size = 32.dp,
                enableBackground = false
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    achievement.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (achievement.isUnlocked)
                        MaterialTheme.colorScheme.onPrimaryContainer
                    else
                        Color.Gray
                )
                Text(
                    achievement.description,
                    fontSize = 12.sp,
                    color = if (achievement.isUnlocked)
                        MaterialTheme.colorScheme.onPrimaryContainer
                    else
                        Color.Gray
                )
            }
            if (achievement.isUnlocked) {
                Text("✓", fontSize = 20.sp, color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
            }
        }
    }
}

data class Achievement(
    val title: String,
    val description: String,
    val isUnlocked: Boolean
)

fun getBmiCategory(bmi: String): String {
    val bmiValue = bmi.replace("BMI：", "").toFloatOrNull() ?: return ""
    return when {
        bmiValue < 18.5 -> "偏瘦"
        bmiValue < 24.9 -> "正常"
        bmiValue < 29.9 -> "偏胖"
        else -> "肥胖"
    }
}
