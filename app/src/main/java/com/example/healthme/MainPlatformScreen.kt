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
fun MainPlatformScreen(userId: Int, onLogout: () -> Unit = {}) {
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
            composable("profile") {
                // features 模块入口门控：未安装时先走 base 的安装引导页
                val context = androidx.compose.ui.platform.LocalContext.current
                fun navigateFeatures(route: String) {
                    if (FeaturesModuleManager.isModuleInstalled(context)) {
                        navController.navigate(route)
                    } else {
                        navController.navigate("features_install?target=$route")
                    }
                }
                MyProfileScreen(
                    userId,
                    navController = navController,
                    onNavigateToAnimationTest = { navController.navigate("animation_test") },
                    onNavigateToPoints = { navigateFeatures("points") },
                    onNavigateToAdmin = { navigateFeatures("admin") },
                    onNavigateToMessages = { navigateFeatures("messages") },
                    onNavigateToWeeklyReport = { navigateFeatures("weekly_report") },
                    onNavigateToCloudSync = { navigateFeatures("health_sync") },
                    onNavigateToAccountSecurity = { navigateFeatures("account_security") },
                    onLogout = onLogout
                )
            }
            composable("animation_test") { AnimationTestScreen { navController.popBackStack() } }
            composable(
                "profile_detail/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                ProfileScreen(navController, it.arguments?.getInt("userId") ?: userId)
            }
            composable(
                "settings/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                SettingsScreen(navController, it.arguments?.getInt("userId") ?: 0)
            }
            // 聚合功能模块（积分/消息/周报/云同步/账号安全/管理后台）：
            // features 是动态特性模块，base 不能编译期引用，通过反射注册其导航图
            // （模块未安装时类不存在，静默跳过；入口在 MyProfileScreen 做安装门控）
            registerFeaturesNavGraph(navController, userId, onLogout)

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
                "daily_health/{userId}",
                arguments = listOf(navArgument("userId") { type = NavType.IntType })
            ) {
                DailyHealthScreen(it.arguments?.getInt("userId") ?: 0) { navController.popBackStack() }
            }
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
                com.example.healthme.guandan.MultiplayerGameScreen(
                    navController,
                    it.arguments?.getString("serverUserId") ?: "",
                    it.arguments?.getString("username") ?: "",
                    wsManager,
                    it.arguments?.getString("roomId") ?: ""
                )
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
                    onGameStart = { roomId ->
                        navController.navigate("game24_multiplayer_game/$uid/0/玩家$uid/${android.net.Uri.encode(roomId)}")
                    },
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
                val uid = it.arguments?.getString("serverUserId") ?: "0"
                com.example.healthme.game24.MultiplayerGame24Screen(
                    userId = uid,
                    roomId = it.arguments?.getString("roomId") ?: "",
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

            // features 模块安装引导路由（安装界面位于 base 模块）
            composable(
                "features_install?target={target}",
                arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "points" })
            ) {
                val target = it.arguments?.getString("target") ?: "points"
                FeaturesModuleInstallScreen(
                    onInstalled = {
                        navController.navigate(target) {
                            popUpTo("features_install?target=$target") { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

/**
 * 通过反射注册聚合功能动态特性模块（:features）的导航图。
 *
 * DFM 架构要求 base 模块（:app）不能编译期引用 feature 模块。
 * 模块已安装时其类存在于运行时 classpath，反射调用成功；
 * 模块未安装时类不存在（ClassNotFoundException），静默跳过。
 */
fun androidx.navigation.NavGraphBuilder.registerFeaturesNavGraph(
    nav: NavHostController,
    userId: Int,
    onNeedRelogin: () -> Unit
) {
    try {
        val clazz = Class.forName("com.example.healthme.features.FeaturesNavHostKt")
        val method = clazz.getMethod(
            "featuresNavGraph",
            androidx.navigation.NavGraphBuilder::class.java,
            NavHostController::class.java,
            Int::class.java,
            Function0::class.java
        )
        method.invoke(null, this, nav, userId, onNeedRelogin)
    } catch (e: ClassNotFoundException) {
        // features 模块未安装，静默跳过
    } catch (e: Exception) {
        android.util.Log.e("MainPlatformScreen", "注册 features 导航图失败", e)
    }
}
