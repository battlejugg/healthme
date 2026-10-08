package com.example.healthme

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AppItem(
    val id: String,
    val name: String,
    val description: String,
    val icon: ImageVector,
    val color: Color,
    val route: String,
    val animationType: IconAnimationType = IconAnimationType.Breathing
)

@Composable
fun AppsScreen(userId: Int, onNavigate: (String) -> Unit) {
    val healthApps = remember {
        listOf(
            AppItem("daily_health", "生活方式评分", "每日健康行为量化", Icons.Default.Assessment, Color(0xFF009688), "daily_health/$userId", IconAnimationType.Floating),
            AppItem("steps", "计步器", "记录每日步数", Icons.Default.DirectionsWalk, Color(0xFF4CAF50), "health_steps/$userId", IconAnimationType.Bouncing),
            AppItem("sleep", "睡眠记录", "追踪睡眠质量", Icons.Default.Bedtime, Color(0xFF2196F3), "health_sleep/$userId", IconAnimationType.Floating),
            AppItem("diet", "饮食管理", "健康饮食建议", Icons.Default.Restaurant, Color(0xFFFF9800), "health_diet/$userId", IconAnimationType.Breathing),
            AppItem("light", "光照记录", "光照时长监测", Icons.Default.WbSunny, Color(0xFFFFEB3B), "health_light/$userId", IconAnimationType.Pulsing),
            AppItem("taste", "味觉偏好", "五味偏好设置", Icons.Default.Settings, Color(0xFF9C27B0), "taste_salty/$userId", IconAnimationType.Rotating),
            AppItem("lifespan", "寿命计算", "先天后天寿命预测", Icons.Default.Favorite, Color(0xFFE91E63), "lifespan/$userId", IconAnimationType.Breathing)
        )
    }

    val gameApps = remember {
        listOf(
            AppItem("guandan", "掼蛋", "经典扑克游戏", Icons.Default.Casino, Color(0xFFFF5722), "guandan_mode/$userId", IconAnimationType.Bouncing),
            AppItem("game24", "24分", "数学益智游戏", Icons.Default.Calculate, Color(0xFF00BCD4), "game24_mode/$userId", IconAnimationType.Pulsing),
            // 象棋为动态特性模块：路由到安装引导页，已安装时会自动跳转至模式选择
            AppItem("chess", "象棋", "中国象棋·按需下载", Icons.Default.Extension, Color(0xFF795548), "chess_install/$userId", IconAnimationType.Rotating)
        )
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "应用中心",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    IconButton(onClick = {}) {
                        AnimatedIcon(
                            icon = Icons.Default.Search,
                            color = Color.White,
                            animationType = IconAnimationType.Floating,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Health section
            SectionHeader(title = "健康板块", icon = Icons.Default.Favorite)
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(healthApps) { app ->
                    AppGridItem(
                        app = app,
                        onClick = { onNavigate(app.route) }
                    )
                }
            }

            // Game section
            SectionHeader(title = "游戏板块", icon = Icons.Default.SportsEsports)
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(gameApps) { app ->
                    AppGridItem(
                        app = app,
                        onClick = { onNavigate(app.route) }
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, icon: ImageVector) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedIcon(
            icon = icon,
            color = MaterialTheme.colorScheme.primary,
            animationType = IconAnimationType.Breathing,
            size = 20.dp,
            enableBackground = false
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun AppGridItem(app: AppItem, onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "cardAnimation")

    val cardScale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.CardScale.initialValue,
        targetValue = AnimationConfigs.CardScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.CardScale.durationMillis, easing = AnimationConfigs.CardScale.easing),
            repeatMode = AnimationConfigs.CardScale.repeatMode
        ),
        label = "cardScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .scale(cardScale)
            .clip(RoundedCornerShape(16.dp))
            .background(app.color.copy(alpha = 0.1f))
            .clickable { onClick() }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AnimatedIcon(
            icon = app.icon,
            color = app.color,
            animationType = app.animationType,
            size = 40.dp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = app.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = app.description,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
