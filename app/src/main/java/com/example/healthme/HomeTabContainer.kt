package com.example.healthme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavController

enum class HomeTab { Home, Sleep, StepHistory, Profile }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTabContainer(@Suppress("UNUSED_PARAMETER") nav: NavController, userId: Int) {
    var selectTab by remember { mutableStateOf(HomeTab.Home) }
    Scaffold(bottomBar = {
        NavigationBar {
            NavigationBarItem(
                selected = selectTab == HomeTab.Home,
                onClick = { selectTab = HomeTab.Home },
                label = { Text("首页") },
                icon = {}
            )
            NavigationBarItem(
                selected = selectTab == HomeTab.Sleep,
                onClick = { selectTab = HomeTab.Sleep },
                label = { Text("睡眠") },
                icon = {}
            )
            NavigationBarItem(
                selected = selectTab == HomeTab.StepHistory,
                onClick = { selectTab = HomeTab.StepHistory },
                label = { Text("步数") },
                icon = {}
            )
            NavigationBarItem(
                selected = selectTab == HomeTab.Profile,
                onClick = { selectTab = HomeTab.Profile },
                label = { Text("我的") },
                icon = {}
            )
        }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            when (selectTab) {
                HomeTab.Home -> MainHomeContent(userId)
                HomeTab.Sleep -> SleepScreen(userId)
                HomeTab.StepHistory -> StepHistoryScreen(userId)
                HomeTab.Profile -> ProfileScreen(nav, userId)
            }
        }
    }
}
