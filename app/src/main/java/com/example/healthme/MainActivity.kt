package com.example.healthme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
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
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == "com.example.healthme.CREATE_TEST_DATA") {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    try {
                        val db = AppDatabase.instance
                        val userDao = db.userDao()
                        val userInfoDao = db.userInfoDao()
                        val friendDao = db.friendDao()

                        val avatarUrls = listOf(
                            "https://picsum.photos/seed/user1/200",
                            "https://picsum.photos/seed/user2/200",
                            "https://picsum.photos/seed/user3/200",
                            "https://picsum.photos/seed/user4/200",
                            "https://picsum.photos/seed/user5/200"
                        )

                        val testUsers = listOf(
                            Triple("13900001111", "张三", Pair(175f, 70f)),
                            Triple("13900002222", "李四", Pair(168f, 60f)),
                            Triple("13900003333", "王五", Pair(182f, 85f)),
                            Triple("13900004444", "赵六", Pair(160f, 55f)),
                            Triple("13900005555", "孙七", Pair(178f, 75f))
                        )

                        val createdUserIds = mutableListOf<Int>()

                        testUsers.forEachIndexed { index, (phone, username, bodyInfo) ->
                            val existingUser = userDao.findByPhone(phone)
                            if (existingUser == null) {
                                val user = User(
                                    phone = phone,
                                    username = username,
                                    loginPassword = "test123",
                                    userPassword = "test123",
                                    email = "test${index + 1}@example.com",
                                    avatarUrl = avatarUrls[index],
                                    isRestricted = index == 2,
                                    isPaidUser = index < 3
                                )
                                userDao.register(user)
                                val newUser = userDao.findByPhone(phone)
                                if (newUser != null) {
                                    createdUserIds.add(newUser.id)
                                    userInfoDao.initInfo(
                                        UserInfo(userId = newUser.id, height = bodyInfo.first, weight = bodyInfo.second)
                                    )
                                }
                            } else {
                                // 更新现有用户的头像
                                if (existingUser.avatarUrl.isEmpty()) {
                                    userDao.updateAvatar(existingUser.id, avatarUrls[index])
                                }
                                createdUserIds.add(existingUser.id)
                            }
                        }

                        // 为所有没有头像的用户设置默认头像
                        val allUsers = userDao.getAllUsers()
                        allUsers?.forEachIndexed { index, user ->
                            if (user.avatarUrl.isEmpty()) {
                                userDao.updateAvatar(user.id, "https://picsum.photos/seed/user${user.id}/200")
                            }
                        }

                        // 创建好友关系（第一个用户与其他用户互为好友）
                        if (createdUserIds.size >= 2) {
                            val mainUserId = createdUserIds[0]
                            for (i in 1 until createdUserIds.size) {
                                val friendId = createdUserIds[i]
                                // 检查是否已存在好友关系
                                val existingFriend = friendDao.getFriendRelation(mainUserId, friendId)
                                if (existingFriend == null) {
                                    friendDao.insertFriend(Friend(
                                        userId = mainUserId,
                                        friendId = friendId,
                                        matchedTags = "健康,运动"
                                    ))
                                }
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(testReceiver, IntentFilter("com.example.healthme.CREATE_TEST_DATA"), RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(testReceiver, IntentFilter("com.example.healthme.CREATE_TEST_DATA"))
        }
        
        // 应用启动时自动为所有用户设置默认头像
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val db = AppDatabase.instance
                val userDao = db.userDao()
                val allUsers = userDao.getAllUsers()
                android.util.Log.d("MainActivity", "Found ${allUsers?.size ?: 0} users")
                allUsers?.forEach { user ->
                    if (user.avatarUrl.isEmpty()) {
                        userDao.updateAvatar(user.id, "https://picsum.photos/seed/user${user.id}/200")
                        android.util.Log.d("MainActivity", "Updated avatar for user ${user.id}: ${user.username}")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Error setting avatars", e)
            }
        }
        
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
                    // 健康生活方式评分路由
                    composable(
                        "daily_health/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        DailyHealthScreen(
                            userId = it.arguments?.getInt("userId") ?: 0,
                            onBack = { nav.popBackStack() }
                        )
                    }
                    // 寿命计算路由
                    composable(
                        "lifespan/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        LifespanScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    composable(
                        "settings/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        SettingsScreen(nav, it.arguments?.getInt("userId") ?: 0)
                    }
                    // 象棋模块安装引导路由（安装界面位于 base 模块）
                    composable(
                        "chess_install/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.IntType })
                    ) {
                        val userId = it.arguments?.getInt("userId") ?: 0
                        ChessModuleInstallScreen(
                            onInstalled = {
                                nav.navigate("chess_mode/$userId") {
                                    popUpTo("chess_install/$userId") { inclusive = true }
                                }
                            },
                            onBack = { nav.popBackStack() }
                        )
                    }
                    // 象棋游戏路由：chess 是动态特性模块，base 模块不能编译期引用，
                    // 通过反射注册其导航图（模块未安装时类不存在，静默跳过）
                    registerChessNavGraph(nav)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(testReceiver)
    }
}

/**
 * 通过反射注册象棋动态特性模块的导航图。
 *
 * DFM 架构要求 base 模块（:app）不能编译期依赖 feature 模块（:chess）。
 * 模块已安装时其类存在于运行时 classpath，反射调用成功；
 * 模块未安装时类不存在（ClassNotFoundException），静默跳过。
 */
fun androidx.navigation.NavGraphBuilder.registerChessNavGraph(nav: androidx.navigation.NavHostController) {
    try {
        val clazz = Class.forName("com.example.healthme.chess.ChessNavHostKt")
        val method = clazz.getMethod(
            "chessNavGraph",
            androidx.navigation.NavGraphBuilder::class.java,
            androidx.navigation.NavHostController::class.java
        )
        method.invoke(null, this, nav)
    } catch (e: ClassNotFoundException) {
        // chess 模块未安装，静默跳过
    } catch (e: Exception) {
        android.util.Log.e("MainActivity", "注册象棋导航图失败", e)
    }
}
