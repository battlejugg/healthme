package com.example.healthme

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val animationType: IconAnimationType = IconAnimationType.Breathing
) {
    object Home : BottomNavItem("home", "首页", Icons.Default.Home, Icons.Default.Home, IconAnimationType.Floating)
    object Apps : BottomNavItem("apps", "应用", Icons.Default.GridView, Icons.Default.GridView, IconAnimationType.Bouncing)
    object Contact : BottomNavItem("contact", "联系", Icons.Default.ChatBubble, Icons.Default.ChatBubble, IconAnimationType.Pulsing)
    object Profile : BottomNavItem("profile", "我的", Icons.Default.Person, Icons.Default.Person, IconAnimationType.Rotating)
}

@Composable
fun BottomNavigationBar(
    items: List<BottomNavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            val infiniteTransition = rememberInfiniteTransition(label = "navAnimation")
            val iconScale by infiniteTransition.animateFloat(
                initialValue = AnimationConfigs.NavIconScale.initialValue,
                targetValue = if (selected) AnimationConfigs.NavIconScale.targetValue else AnimationConfigs.NavIconScale.initialValue,
                animationSpec = infiniteRepeatable(
                    animation = tween(AnimationConfigs.NavIconScale.durationMillis, easing = AnimationConfigs.NavIconScale.easing),
                    repeatMode = AnimationConfigs.NavIconScale.repeatMode
                ),
                label = "iconScale"
            )

            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(item.route) },
                icon = {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.icon,
                        contentDescription = item.label,
                        modifier = Modifier.scale(iconScale)
                    )
                },
                label = {
                    Text(
                        text = item.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}
