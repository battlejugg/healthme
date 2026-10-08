package com.example.healthme

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.healthme.BuildConfig
import com.example.healthme.auth.AdminAuthMiddleware
import com.example.healthme.auth.AdminForgotPasswordScreen
import com.example.healthme.auth.AdminLoginDialog
import com.example.healthme.auth.AdminRegisterScreen
import kotlinx.coroutines.launch

data class ProfileMenuItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val route: String? = null
)

@Composable
fun MyProfileScreen(
    userId: Int,
    navController: androidx.navigation.NavController? = null,
    onNavigateToAnimationTest: (() -> Unit)? = null,
    onNavigateToPoints: (() -> Unit)? = null,
    onNavigateToAdmin: (() -> Unit)? = null,
    onNavigateToMessages: (() -> Unit)? = null,
    onNavigateToWeeklyReport: (() -> Unit)? = null,
    onNavigateToCloudSync: (() -> Unit)? = null,
    onNavigateToAccountSecurity: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null
) {
    val db = AppDatabase.instance
    var user by remember { mutableStateOf<User?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showAdminPanel by remember { mutableStateOf(false) }
    var showForgotPassword by remember { mutableStateOf(false) }
    var showRegisterAdmin by remember { mutableStateOf(false) }
    var showEditProfile by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        scope.launch {
            user = db.userDao().getUserById(userId)
        }
    }

    // Admin mode state (only available in debug builds)
    var isAdminMode by remember { mutableStateOf(AdminAuthMiddleware.isAuthenticated()) }
    var showAdminLogin by remember { mutableStateOf(false) }

    fun setAdminMode(enabled: Boolean) {
        if (enabled) {
            AdminAuthMiddleware.login(context, "admin", "admin123")
        } else {
            AdminAuthMiddleware.logout(context)
        }
        isAdminMode = AdminAuthMiddleware.isAuthenticated()
    }

    val baseMenuItems = listOf(
        ProfileMenuItem("profile", "个人信息", "查看和编辑个人资料", Icons.Default.Person, null),
        ProfileMenuItem("points", "我的积分", "积分余额与赠送记录", Icons.Default.Stars, null),
        ProfileMenuItem("weekly_report", "健康周报", "每周健康数据汇总", Icons.Default.Insights, null),
        ProfileMenuItem("health_sync", "健康云同步", "备份与恢复健康记录", Icons.Default.CloudSync, null),
        ProfileMenuItem("account_security", "账号安全", "密码 / 登录设备 / 注销", Icons.Default.Security, null),
        ProfileMenuItem("messages", "消息通知", "积分到账 / 公告 / 祝福", Icons.Default.Notifications, null),
        ProfileMenuItem("health_data", "健康数据", "步数、睡眠、饮食记录", Icons.Default.Favorite, null),
        ProfileMenuItem("game_records", "游戏记录", "掼蛋、24分游戏战绩", Icons.Default.SportsEsports, null),
        ProfileMenuItem("settings", "设置", "应用设置和偏好", Icons.Default.Settings, null),
        ProfileMenuItem("about", "关于我们", "版本信息和帮助", Icons.Default.Info, null),
        ProfileMenuItem("animation_test", "动画效果测试", "查看所有动态图标效果", Icons.Default.AutoAwesome, null)
    )

    // 后端管理后台入口（依据后端 JWT 的 isAdmin，登录管理员账号后出现）
    val showServerAdmin = com.example.healthme.auth.TokenStore.hasToken() &&
        com.example.healthme.auth.TokenStore.isAdmin()

    // 消息未读角标（有后端 token 时拉取；返回本页时 recompose 自动刷新）
    var unreadCount by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        if (com.example.healthme.auth.TokenStore.hasToken()) {
            val r = MessagesApiClient.fetchUnreadCount()
            if (r is ApiResult.Success) unreadCount = r.data
        }
    }

    val menuItems = buildList {
        addAll(baseMenuItems)
        if (showServerAdmin) {
            add(ProfileMenuItem("server_admin", "管理后台", "用户 / 交费 / 封禁 / 积分管理", Icons.Default.AdminPanelSettings, null))
        }
        if (isAdminMode && BuildConfig.DEBUG_MODE) {
            add(ProfileMenuItem("admin_panel", "管理员面板", "数据管理和系统控制", Icons.Default.AdminPanelSettings, null))
        }
    }

    Scaffold(
        topBar = {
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
                        "我的",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    IconButton(onClick = {}) {
                        AnimatedIcon(
                            icon = Icons.Default.Settings,
                            color = Color.White,
                            animationType = IconAnimationType.Rotating,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // User info header
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!user?.avatarUrl.isNullOrEmpty()) {
                            AsyncImage(
                                model = user?.avatarUrl,
                                contentDescription = "用户头像",
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = user?.username?.firstOrNull()?.toString() ?: "U",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user?.username ?: "用户",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "手机号: ${user?.phone ?: "未设置"}",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!user?.email.isNullOrEmpty()) {
                                Text(
                                    text = "邮箱: ${user?.email}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { showEditProfile = true }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "编辑",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Stats cards
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(title = "步数", value = "8,520", icon = Icons.Default.DirectionsWalk, color = Color(0xFF4CAF50), modifier = Modifier.weight(1f))
                    StatCard(title = "睡眠", value = "7.5h", icon = Icons.Default.Bedtime, color = Color(0xFF2196F3), modifier = Modifier.weight(1f))
                    StatCard(title = "游戏", value = "12", icon = Icons.Default.SportsEsports, color = Color(0xFFFF5722), modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Menu items
            items(menuItems.size) { index ->
                val item = menuItems[index]
                ProfileMenuItemRow(
                    item = item,
                    badgeCount = if (item.id == "messages") unreadCount else 0,
                    onClick = {
                    when (item.id) {
                        "profile" -> { showEditProfile = true }
                        "points" -> onNavigateToPoints?.invoke()
                        "weekly_report" -> onNavigateToWeeklyReport?.invoke()
                        "health_sync" -> onNavigateToCloudSync?.invoke()
                        "account_security" -> onNavigateToAccountSecurity?.invoke()
                        "messages" -> onNavigateToMessages?.invoke()
                        "server_admin" -> onNavigateToAdmin?.invoke()
                        "settings" -> navController?.navigate("settings/$userId")
                        "game_records" -> navController?.navigate("profile_detail/$userId")
                        "animation_test" -> onNavigateToAnimationTest?.invoke()
                        "admin_panel" -> { showAdminPanel = true }
                        "about" -> {
                            android.util.Log.d("MyProfileScreen", "About clicked, DEBUG_MODE=${BuildConfig.DEBUG_MODE}")
                            // Only trigger admin login in debug mode
                            if (BuildConfig.DEBUG_MODE == true) {
                                android.util.Log.d("MyProfileScreen", "Showing admin login dialog")
                                showAdminLogin = true
                            }
                        }
                    }
                })
                if (index < menuItems.size - 1) {
                    Divider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }

            // Admin logout (only visible in admin mode + debug mode)
            if (isAdminMode && BuildConfig.DEBUG_MODE) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { setAdminMode(false) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        AnimatedIcon(
                            icon = Icons.Default.LockOpen,
                            color = MaterialTheme.colorScheme.error,
                            animationType = IconAnimationType.Breathing,
                            size = 20.dp,
                            enableBackground = false
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("退出管理员模式", fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Logout button
            item {
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        // 退出登录：先尝试撤销后端会话（失败不阻塞），再清本地 token 回登录页
                        scope.launch {
                            if (com.example.healthme.auth.TokenStore.hasToken()) {
                                runCatching { com.example.healthme.auth.AccountSecurityApiClient.logout() }
                            }
                            com.example.healthme.auth.TokenStore.clear()
                            onLogout?.invoke()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFF1744)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    AnimatedIcon(
                        icon = Icons.Default.Logout,
                        color = Color.White,
                        animationType = IconAnimationType.Bouncing,
                        size = 20.dp,
                        enableBackground = false
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("退出登录", fontSize = 16.sp)
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // 编辑个人信息对话框
    if (showEditProfile && user != null) {
        EditProfileDialog(
            user = user!!,
            onDismiss = { showEditProfile = false },
            onSave = { updatedUser ->
                scope.launch {
                    db.userDao().updateUser(updatedUser)
                    user = updatedUser
                    showEditProfile = false
                }
            }
        )
    }

    // Admin login dialog
    if (showAdminLogin) {
        AdminLoginDialog(
            onDismiss = { showAdminLogin = false },
            onLoginSuccess = {
                showAdminLogin = false
                isAdminMode = true
            },
            onForgotPassword = {
                showAdminLogin = false
                showForgotPassword = true
            },
            onRegisterNewAdmin = {
                showAdminLogin = false
                showRegisterAdmin = true
            }
        )
    }

    // Forgot password screen
    if (showForgotPassword) {
        AdminForgotPasswordScreen(
            onBack = {
                showForgotPassword = false
                showAdminLogin = true
            },
            onPasswordReset = {
                showForgotPassword = false
                showAdminLogin = true
            }
        )
    }

    // Register new admin screen
    if (showRegisterAdmin) {
        AdminRegisterScreen(
            onBack = {
                showRegisterAdmin = false
                showAdminLogin = true
            },
            onRegisterSuccess = {
                showRegisterAdmin = false
                showAdminLogin = true
            }
        )
    }

    // Admin panel screen
    if (showAdminPanel) {
        AdminPanelScreen(
            onBack = { showAdminPanel = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileDialog(
    user: User,
    onDismiss: () -> Unit,
    onSave: (User) -> Unit
) {
    var phone by remember { mutableStateOf(user.phone) }
    var username by remember { mutableStateOf(user.username) }
    var email by remember { mutableStateOf(user.email) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var avatarUrl by remember { mutableStateOf(user.avatarUrl) }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑个人信息") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 头像预览
                if (avatarUrl.isNotEmpty()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = "头像预览",
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .align(Alignment.CenterHorizontally)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = username.firstOrNull()?.toString() ?: "U",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                OutlinedTextField(
                    value = avatarUrl,
                    onValueChange = { avatarUrl = it },
                    label = { Text("头像URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("手机号码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Phone, contentDescription = null)
                    }
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("昵称") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null)
                    }
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("联系邮箱") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Email, contentDescription = null)
                    }
                )

                Divider(modifier = Modifier.padding(vertical = 8.dp))

                Text(
                    text = "修改密码（可选）",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("新密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else {
                        androidx.compose.ui.text.input.PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "隐藏密码" else "显示密码"
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Lock, contentDescription = null)
                    }
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("确认新密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else {
                        androidx.compose.ui.text.input.PasswordVisualTransformation()
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Lock, contentDescription = null)
                    }
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    // 验证输入
                    if (phone.isBlank()) {
                        errorMessage = "手机号码不能为空"
                        return@Button
                    }
                    if (username.isBlank()) {
                        errorMessage = "昵称不能为空"
                        return@Button
                    }
                    if (password.isNotEmpty() && password != confirmPassword) {
                        errorMessage = "两次输入的密码不一致"
                        return@Button
                    }
                    if (password.isNotEmpty() && password.length < 6) {
                        errorMessage = "密码长度至少6位"
                        return@Button
                    }

                    // 更新用户信息
                    val updatedUser = user.copy(
                        phone = phone,
                        username = username,
                        email = email,
                        avatarUrl = avatarUrl,
                        loginPassword = if (password.isNotEmpty()) password else user.loginPassword,
                        userPassword = if (password.isNotEmpty()) password else user.userPassword
                    )
                    onSave(updatedUser)
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun StatCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedIcon(
                icon = icon,
                color = color,
                animationType = IconAnimationType.Breathing,
                size = 24.dp,
                enableBackground = false
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = title,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ProfileMenuItemRow(
    item: ProfileMenuItem,
    badgeCount: Int = 0,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick?.invoke() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedIcon(
            icon = item.icon,
            color = MaterialTheme.colorScheme.primary,
            animationType = IconAnimationType.Breathing,
            size = 24.dp,
            enableBackground = false
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = item.subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedIcon(
            icon = Icons.Default.ChevronRight,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            animationType = IconAnimationType.Breathing,
            size = 20.dp,
            enableBackground = false
        )
        if (badgeCount > 0) {
            Spacer(modifier = Modifier.width(8.dp))
            Badge(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            ) {
                Text(if (badgeCount > 99) "99+" else "$badgeCount")
            }
        }
    }
}
