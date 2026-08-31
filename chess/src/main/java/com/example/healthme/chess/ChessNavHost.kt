package com.example.healthme.chess

import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/**
 * 象棋模块导航图。
 *
 * 动态特性模块（DFM）要求依赖方向只能是 chess -> app，base 模块（:app）
 * 不能在编译期引用本模块。因此本导航图由 base 模块在运行时通过反射注册
 * （见 MainActivity 中的 registerChessNavGraph）。
 *
 * 注意：chess_install 安装引导路由位于 base 模块（安装界面必须在模块下载前可用）。
 */
fun NavGraphBuilder.chessNavGraph(nav: NavHostController) {
    // 象棋模式选择路由
    composable(
        "chess_mode/{userId}",
        arguments = listOf(navArgument("userId") { type = NavType.IntType })
    ) { backStackEntry ->
        val userId = backStackEntry.arguments?.getInt("userId") ?: 0
        ChessModeSelectScreen(
            onStartSinglePlayer = { color, difficulty ->
                nav.navigate("chess_game/$userId?color=${color.name}&difficulty=$difficulty")
            },
            onStartMultiplayer = {
                nav.navigate("chess_multiplayer/$userId")
            },
            onViewRecords = {
                nav.navigate("chess_replay/$userId")
            },
            onBack = { nav.popBackStack() }
        )
    }

    // 象棋单人对局路由
    composable(
        "chess_game/{userId}?color={color}&difficulty={difficulty}",
        arguments = listOf(
            navArgument("userId") { type = NavType.IntType },
            navArgument("color") { type = NavType.StringType; defaultValue = "RED" },
            navArgument("difficulty") { type = NavType.IntType; defaultValue = 0 }
        )
    ) {
        val chessViewModel: ChessViewModel = viewModel()
        ChessGameScreen(
            viewModel = chessViewModel,
            onBack = { nav.popBackStack() }
        )
    }

    // 象棋多人对战路由
    composable(
        "chess_multiplayer/{userId}",
        arguments = listOf(navArgument("userId") { type = NavType.IntType })
    ) { backStackEntry ->
        val userId = backStackEntry.arguments?.getInt("userId") ?: 0
        val multiplayerViewModel: ChessMultiplayerViewModel = viewModel()
        ChessMultiplayerScreen(
            viewModel = multiplayerViewModel,
            userId = userId,
            onBack = { nav.popBackStack() }
        )
    }

    // 象棋棋谱回放路由
    composable(
        "chess_replay/{userId}",
        arguments = listOf(navArgument("userId") { type = NavType.IntType })
    ) {
        val recordManager = remember { ChessRecordManager() }
        ChessReplayScreen(
            recordManager = recordManager,
            onBack = { nav.popBackStack() }
        )
    }
}
