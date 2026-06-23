package com.example.healthme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.healthme.ui.theme.HealthmeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HealthmeTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "login") {
                    composable("login") { LoginScreen(nav) }
                    composable("recover") { RecoverPasswordScreen(nav) }
                    composable(
                        "register/{phone}/{loginPassword}",
                        arguments = listOf(
                            navArgument("phone") { type = NavType.StringType },
                            navArgument("loginPassword") { type = NavType.StringType }
                        )
                    ) {
                        RegisterScreen(
                            nav,
                            it.arguments?.getString("phone") ?: "",
                            it.arguments?.getString("loginPassword") ?: ""
                        )
                    }
                    composable(
                        "modules/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        MainPlatformScreen(it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "profile/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        ProfileScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "health/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        HealthModuleScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "health_steps/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        HealthStepsScreen(it.arguments?.getInt("userId") ?: 0) { nav.popBackStack() }
                    }
                    composable(
                        "health_sleep/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        SleepScreen(it.arguments?.getInt("userId") ?: 0) { nav.popBackStack() }
                    }
                    composable(
                        "health_diet/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        HealthDietScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "taste_salty/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        TasteLevelScreen(nav, it.arguments?.getInt("userId") ?: 0, "咸度", "salty")
                    }
                    composable(
                        "taste_spicy/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        TasteLevelScreen(nav, it.arguments?.getInt("userId") ?: 0, "辣度", "spicy")
                    }
                    composable(
                        "taste_sweet/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        TasteLevelScreen(nav, it.arguments?.getInt("userId") ?: 0, "甜度", "sweet")
                    }
                    composable(
                        "taste_bitter/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        TasteLevelScreen(nav, it.arguments?.getInt("userId") ?: 0, "苦度", "bitter")
                    }
                    composable(
                        "taste_sour/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        TasteLevelScreen(nav, it.arguments?.getInt("userId") ?: 0, "酸度", "sour")
                    }
                    composable(
                        "health_light/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        HealthLightScreen(it.arguments?.getInt("userId") ?: 0) { nav.popBackStack() }
                    }
                    composable(
                        "game/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        GameModuleScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "guandan_mode/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        com.example.healthme.guandan.GuandanModeSelectScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "guandan_single/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        com.example.healthme.guandan.GuandanGameScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "guandan_multiplayer_room/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        val uid = it.arguments?.getInt("userId") ?: 0
                        val wsManager = remember { com.example.healthme.guandan.GuandanWebSocketManager() }
                        // 使用真实用户信息
                        com.example.healthme.guandan.MultiplayerRoomScreen(
                            nav,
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
                        val serverUserId = it.arguments?.getString("serverUserId") ?: ""
                        val token = it.arguments?.getString("token") ?: ""
                        val username = it.arguments?.getString("username") ?: ""
                        val roomId = it.arguments?.getString("roomId") ?: ""
                        val wsManager = remember { com.example.healthme.guandan.GuandanWebSocketManager() }
                        com.example.healthme.guandan.MultiplayerGameScreen(nav, 0, wsManager)
                    }
                    // 24分游戏路由
                    composable(
                        "game24_mode/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        val uid = it.arguments?.getInt("userId") ?: 0
                        com.example.healthme.game24.Game24ModeSelectScreen(
                            userId = uid.toString(),
                            onBack = { nav.popBackStack() },
                            onSelectSingle = { nav.navigate("game24_single/$uid") },
                            onSelectMultiplayer = { nav.navigate("game24_multiplayer_room/$uid") }
                        )
                    }
                    composable(
                        "game24_single/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        com.example.healthme.game24.Game24Screen(
                            userId = it.arguments?.getInt("userId")?.toString() ?: "0",
                            onBack = { nav.popBackStack() }
                        )
                    }
                    composable(
                        "game24_multiplayer_room/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.StringType })
                    ) {
                        val uid = it.arguments?.getString("userId") ?: "0"
                        val wsManager = remember { com.example.healthme.game24.Game24WebSocketManager() }
                        com.example.healthme.game24.Game24RoomScreen(
                            userId = uid,
                            onBack = { nav.popBackStack() },
                            onGameStart = { nav.navigate("game24_multiplayer_game/$uid/0/玩家$uid/room1") },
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
                        val serverUserId = it.arguments?.getString("serverUserId") ?: ""
                        val token = it.arguments?.getString("token") ?: ""
                        val username = it.arguments?.getString("username") ?: ""
                        val roomId = it.arguments?.getString("roomId") ?: ""
                        val wsManager = remember { com.example.healthme.game24.Game24WebSocketManager() }
                        com.example.healthme.game24.MultiplayerGame24Screen(
                            userId = serverUserId,
                            onBack = { nav.popBackStack() },
                            wsManager = wsManager
                        )
                    }
                    // 寿命计算路由
                    composable(
                        "lifespan/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        LifespanScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                }
            }
        }
    }
}
