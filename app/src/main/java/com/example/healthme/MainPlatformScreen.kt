package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun MainPlatformScreen(userId: Int) {
    android.util.Log.d("MainPlatformScreen", "MainPlatformScreen created with userId: $userId")
    val navController = rememberNavController()
    val navItems = listOf(
        BottomNavItem.Home,
        BottomNavItem.Apps,
        BottomNavItem.Contact,
        BottomNavItem.Profile
    )

    // Track if we're on a sub-page (hide bottom bar)
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route ?: "home"
    val isSubPage = currentRoute.contains("/") && !navItems.any { it.route == currentRoute.split("/")[0] }

    Scaffold(
        bottomBar = {
            if (!isSubPage) {
                BottomNavigationBar(
                    items = navItems,
                    currentRoute = currentRoute.split("/")[0],
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") { HomeScreen(userId) }
            composable("apps") { AppsScreen(userId) { route -> navController.navigate(route) } }
            composable("contact") {
                ContactScreen(
                    userId = userId,
                    onNavigateToTagSelection = { navController.navigate("tag_selection/$userId") },
                    onNavigateToFriendMatch = { navController.navigate("friend_match/$userId") }
                )
            }
            composable("profile") { MyProfileScreen(userId) { navController.navigate("animation_test") } }
            composable("animation_test") { AnimationTestScreen { navController.popBackStack() } }

            // Tag and Friend pages
            composable(
                "tag_selection/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                TagSelectionScreen(
                    userId = it.arguments?.getInt("userId") ?: 0,
                    onComplete = { navController.popBackStack() }
                )
            }
            composable(
                "friend_match/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                FriendMatchScreen(
                    userId = it.arguments?.getInt("userId") ?: 0,
                    onBack = { navController.popBackStack() }
                )
            }

            // Health sub-pages
            composable(
                "health_steps/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                HealthStepsScreen(it.arguments?.getInt("userId") ?: 0) { navController.popBackStack() }
            }
            composable(
                "health_sleep/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                SleepScreen(it.arguments?.getInt("userId") ?: 0) { navController.popBackStack() }
            }
            composable(
                "health_diet/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                HealthDietScreen(navController, it.arguments?.getInt("userId") ?: 0)
            }
            composable(
                "health_light/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                HealthLightScreen(it.arguments?.getInt("userId") ?: 0) { navController.popBackStack() }
            }
            composable(
                "lifespan/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                LifespanScreen(navController, it.arguments?.getInt("userId") ?: 0)
            }
            composable(
                "taste_salty/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                TasteLevelScreen(navController, it.arguments?.getInt("userId") ?: 0, "咸度", "salty")
            }

            // Game sub-pages
            composable(
                "guandan_mode/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                com.example.healthme.guandan.GuandanModeSelectScreen(navController, it.arguments?.getInt("userId") ?: 0)
            }
            composable(
                "guandan_single/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                com.example.healthme.guandan.GuandanGameScreen(navController, it.arguments?.getInt("userId") ?: 0)
            }
            composable(
                "guandan_multiplayer_room/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                val uid = it.arguments?.getInt("userId") ?: 0
                val wsManager = remember { com.example.healthme.guandan.GuandanWebSocketManager() }
                com.example.healthme.guandan.MultiplayerRoomScreen(
                    navController,
                    uid.toString(),
                    "",
                    "玩家$uid",
                    wsManager
                )
            }
            composable(
                "guandan_multiplayer_game/{serverUserId}/{token}/{username}/{roomId}",
                arguments = listOf(
                    navArgument("serverUserId") { type = NavType.StringType },
                    navArgument("token") { type = NavType.StringType },
                    navArgument("username") { type = NavType.StringType },
                    navArgument("roomId") { type = NavType.StringType }
                )
            ) {
                val wsManager = remember { com.example.healthme.guandan.GuandanWebSocketManager() }
                com.example.healthme.guandan.MultiplayerGameScreen(navController, 0, wsManager)
            }
            composable(
                "game24_mode/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                val uid = it.arguments?.getInt("userId") ?: 0
                com.example.healthme.game24.Game24ModeSelectScreen(
                    userId = uid.toString(),
                    onBack = { navController.popBackStack() },
                    onSelectSingle = { navController.navigate("game24_single/$uid") },
                    onSelectMultiplayer = { navController.navigate("game24_multiplayer_room/$uid") }
                )
            }
            composable(
                "game24_single/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                com.example.healthme.game24.Game24Screen(
                    userId = it.arguments?.getInt("userId")?.toString() ?: "0",
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                "game24_multiplayer_room/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                val uid = it.arguments?.getInt("userId") ?: 0
                val wsManager = remember { com.example.healthme.game24.Game24WebSocketManager() }
                com.example.healthme.game24.Game24RoomScreen(
                    userId = uid.toString(),
                    onBack = { navController.popBackStack() },
                    onGameStart = { navController.navigate("game24_multiplayer_game/$uid/0/玩家$uid/room1") },
                    wsManager = wsManager
                )
            }
            composable(
                "game24_multiplayer_game/{serverUserId}/{token}/{username}/{roomId}",
                arguments = listOf(
                    navArgument("serverUserId") { type = NavType.StringType },
                    navArgument("token") { type = NavType.StringType },
                    navArgument("username") { type = NavType.StringType },
                    navArgument("roomId") { type = NavType.StringType }
                )
            ) {
                val wsManager = remember { com.example.healthme.game24.Game24WebSocketManager() }
                com.example.healthme.game24.MultiplayerGame24Screen(
                    userId = it.arguments?.getString("serverUserId") ?: "0",
                    onBack = { navController.popBackStack() },
                    wsManager = wsManager
                )
            }

            // 象棋模块安装引导路由（AppsScreen 使用本内嵌 NavHost，必须在此注册）
            composable(
                "chess_install/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                val userId = it.arguments?.getInt("userId") ?: 0
                ChessModuleInstallScreen(
                    onInstalled = {
                        navController.navigate("chess_mode/$userId") {
                            popUpTo("chess_install/$userId") { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            // 象棋游戏路由：chess 是动态特性模块，通过反射注册（模块未安装时静默跳过）
            registerChessNavGraph(navController)
        }
    }
}
