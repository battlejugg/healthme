package com.example.healthme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class FeedItem(
    val id: Int,
    val title: String,
    val content: String,
    val author: String,
    val likes: Int,
    val color: Color,
    val icon: ImageVector = Icons.Default.FavoriteBorder,
    val animationType: IconAnimationType = IconAnimationType.Breathing
)

@Composable
fun HomeScreen(@Suppress("UNUSED_PARAMETER") userId: Int) {
    val feedItems = remember {
        listOf(
            FeedItem(1, "今日步数达标", "恭喜你完成了今日8000步目标！继续保持健康的生活方式。", "健康助手", 128, Color(0xFF4CAF50), Icons.Default.DirectionsWalk, IconAnimationType.Bouncing),
            FeedItem(2, "睡眠质量分析", "昨晚睡眠7.5小时，深度睡眠占比32%，睡眠质量良好。", "睡眠管家", 86, Color(0xFF2196F3), Icons.Default.Bedtime, IconAnimationType.Floating),
            FeedItem(3, "掼蛋技巧分享", "蛋中记牌是关键，要学会记住出过的A和K，判断对手手牌。", "掼蛋达人", 256, Color(0xFFFF5722), Icons.Default.Casino, IconAnimationType.Pulsing),
            FeedItem(4, "饮食建议", "今日摄入热量1800千卡，建议晚餐清淡，多吃蔬菜。", "营养师", 64, Color(0xFFFF9800), Icons.Default.Restaurant, IconAnimationType.Breathing),
            FeedItem(5, "24分游戏攻略", "24分游戏需要灵活运用加减乘除，多练习可以提高解题速度。", "游戏高手", 192, Color(0xFF9C27B0), Icons.Default.Calculate, IconAnimationType.Rotating),
            FeedItem(6, "光照健康", "今日光照时长6小时，建议多到户外活动，补充维生素D。", "光照管家", 45, Color(0xFFFFEB3B), Icons.Default.WbSunny, IconAnimationType.Pulsing),
            FeedItem(7, "健康小贴士", "每天喝水8杯，保持身体水分充足，有助于新陈代谢。", "健康助手", 312, Color(0xFF00BCD4), Icons.Default.WaterDrop, IconAnimationType.Floating),
            FeedItem(8, "运动推荐", "推荐今日运动：快走30分钟，有助于心肺健康。", "运动教练", 178, Color(0xFFE91E63), Icons.Default.FitnessCenter, IconAnimationType.Bouncing)
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top bar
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
                    "Health Me",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Row {
                    IconButton(onClick = {}) {
                        AnimatedIcon(
                            icon = Icons.Default.Search,
                            color = Color.White,
                            animationType = IconAnimationType.Floating,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                    IconButton(onClick = {}) {
                        AnimatedIcon(
                            icon = Icons.Default.Notifications,
                            color = Color.White,
                            animationType = IconAnimationType.Pulsing,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                }
            }
        }

        // Tab bar
        TabRow(
            selectedTabIndex = 0,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Tab(
                selected = true,
                onClick = {},
                text = { Text("推荐", fontWeight = FontWeight.Bold) }
            )
            Tab(
                selected = false,
                onClick = {},
                text = { Text("关注") }
            )
            Tab(
                selected = false,
                onClick = {},
                text = { Text("健康") }
            )
            Tab(
                selected = false,
                onClick = {},
                text = { Text("游戏") }
            )
        }

        // Feed grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(feedItems) { item ->
                FeedCard(item = item)
            }
        }
    }
}

@Composable
fun FeedCard(item: FeedItem) {
    val infiniteTransition = rememberInfiniteTransition(label = "feedCardAnimation")

    val cardScale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.FeedCardScale.initialValue,
        targetValue = AnimationConfigs.FeedCardScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.FeedCardScale.durationMillis, easing = AnimationConfigs.FeedCardScale.easing),
            repeatMode = AnimationConfigs.FeedCardScale.repeatMode
        ),
        label = "feedCardScale"
    )

    val iconAlpha by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.ParticleAlphaBase,
        targetValue = AnimationConfigs.ParticleAlphaTarget,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.ParticleDurationBase, easing = AnimationConfigs.ParticleEasing),
            repeatMode = AnimationConfigs.ParticleRepeatMode
        ),
        label = "feedIconAlpha"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .scale(cardScale)
            .clickable { },
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 灵动背景 - 渐变粒子效果
            Canvas(modifier = Modifier.matchParentSize()) {
                val particleSize = size.minDimension * 0.15f
                drawCircle(
                    color = item.color.copy(alpha = iconAlpha),
                    radius = particleSize,
                    center = Offset(size.width * 0.8f, size.height * 0.2f)
                )
                drawCircle(
                    color = item.color.copy(alpha = iconAlpha * 0.6f),
                    radius = particleSize * 0.7f,
                    center = Offset(size.width * 0.2f, size.height * 0.7f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(item.color.copy(alpha = 0.15f), Color.White)
                        )
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 动态图标 + 标题
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedIcon(
                        icon = item.icon,
                        color = item.color,
                        animationType = item.animationType,
                        size = 20.dp,
                        enableBackground = false
                    )
                    Text(
                        text = item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                }
                Text(
                    text = item.content,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.author,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedIcon(
                            icon = Icons.Default.FavoriteBorder,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            animationType = IconAnimationType.Breathing,
                            size = 14.dp,
                            enableBackground = false
                        )
                        Text(
                            text = "${item.likes}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
