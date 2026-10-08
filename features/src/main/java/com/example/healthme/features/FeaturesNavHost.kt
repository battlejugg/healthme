package com.example.healthme.features

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

/**
 * 聚合功能模块导航图（积分 / 消息 / 周报 / 云同步 / 账号安全 / 管理后台）。
 *
 * 动态特性模块（DFM）要求依赖方向只能是 features -> app，base 模块（:app）
 * 不能在编译期引用本模块。因此本导航图由 base 模块在运行时通过反射注册
 * （见 MainPlatformScreen 中的 registerFeaturesNavGraph）。
 *
 * 注意：features_install 安装引导路由位于 base 模块（安装界面必须在模块下载前可用）。
 */
fun NavGraphBuilder.featuresNavGraph(
    nav: NavHostController,
    userId: Int,
    onNeedRelogin: () -> Unit
) {
    composable("points") { PointsScreen { nav.popBackStack() } }
    composable("messages") { MessagesScreen { nav.popBackStack() } }
    composable("weekly_report") { WeeklyReportScreen(userId) { nav.popBackStack() } }
    composable("health_sync") { HealthSyncScreen(userId) { nav.popBackStack() } }
    composable("account_security") {
        AccountSecurityScreen(
            onBack = { nav.popBackStack() },
            onNeedRelogin = onNeedRelogin
        )
    }
    composable("admin") { AdminDashboardScreen { nav.popBackStack() } }
}
