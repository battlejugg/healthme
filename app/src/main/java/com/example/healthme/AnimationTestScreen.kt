package com.example.healthme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.healthme.ui.theme.HealthmeTheme

/**
 * 动画测试屏幕 - 用于验证所有动画效果是否正常
 */
@Composable
fun AnimationTestScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("动画效果测试") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(AnimationTestItem.entries) { item ->
                AnimationTestCard(item)
            }
        }
    }
}

@Composable
fun AnimationTestCard(testItem: AnimationTestItem) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AnimatedIcon(
                icon = testItem.icon,
                color = testItem.color,
                animationType = testItem.animationType,
                size = 48.dp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = testItem.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = testItem.animationType.name,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

enum class AnimationTestItem(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val animationType: IconAnimationType
) {
    Breathing("呼吸动画", Icons.Default.Favorite, Color.Red, IconAnimationType.Breathing),
    Floating("浮动动画", Icons.Default.Home, Color.Blue, IconAnimationType.Floating),
    Rotating("旋转动画", Icons.Default.Settings, Color.Green, IconAnimationType.Rotating),
    Pulsing("脉冲动画", Icons.Default.Notifications, Color.Magenta, IconAnimationType.Pulsing),
    Bouncing("弹跳动画", Icons.Default.Star, Color.Yellow, IconAnimationType.Bouncing),
    BreathingBg("带背景呼吸", Icons.Default.FavoriteBorder, Color(0xFFFF6B6B), IconAnimationType.Breathing),
    FloatingBg("带背景浮动", Icons.Default.Pets, Color(0xFF4ECDC4), IconAnimationType.Floating),
    PulsingBg("带背景脉冲", Icons.Default.WbSunny, Color(0xFFFFE66D), IconAnimationType.Pulsing)
}
