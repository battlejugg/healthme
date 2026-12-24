package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(navController: NavController) {
    var phone by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    // 未登录也可改服务器地址：外网测试者拿到隧道地址后直接粘贴使用
    var showServerDialog by remember { mutableStateOf(false) }
    var serverInput by remember { mutableStateOf(ServerConfig.getServerUrl()) }
    val scope = rememberCoroutineScope()
    // 延迟获取数据库实例，不阻塞首次渲染
    val db by lazy {
        android.util.Log.d("LoginScreen", "数据库实例首次访问，开始初始化")
        val start = System.currentTimeMillis()
        AppDatabase.instance.also {
            android.util.Log.d("LoginScreen", "数据库初始化完成，耗时=${System.currentTimeMillis() - start}ms")
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Text("Health Me", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        TextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("手机号") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            value = loginPassword,
            onValueChange = { loginPassword = it },
            label = { Text("密码") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                if (phone.isBlank()) {
                    msg = "请输入手机号"
                } else if (loginPassword.isBlank()) {
                    msg = "请输入密码"
                } else {
                    // 密码不进路由（路由会留在返回栈/日志中），经内存草稿一次性传递
                    RegistrationDraft.phone = phone
                    RegistrationDraft.password = loginPassword
                    navController.navigate("register/${android.net.Uri.encode(phone)}")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("注册") }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                scope.launch {
                    msg = ""
                    // 登录优先走后端校验；后端不可达或无此账号时回退本地库（兼容历史本地账号/离线）
                    when (val r = ApiClient.login(phone, loginPassword)) {
                        is ApiResult.Success -> {
                            // 保存后端会话（token 供积分等鉴权 API 使用）
                            r.data.getAsJsonObject("data")?.let { ApiClient.saveSession(it) }
                            val local = db.userDao().login(phone, loginPassword)
                            if (local != null) {
                                if (local.isRestricted) {
                                    msg = "该账号已被限制，无法登录"
                                } else {
                                    navController.navigate("modules/${local.id}")
                                }
                            } else {
                                // 后端有账号但本地没有（其他设备注册）：以昵称建本地记录
                                val data = r.data.getAsJsonObject("user")
                                val nickname = data?.get("nickname")?.asString ?: phone
                                val existing = db.userDao().findByPhone(phone)
                                val userId = if (existing != null) {
                                    existing.id
                                } else {
                                    db.userDao().register(
                                        User(
                                            phone = phone,
                                            username = nickname,
                                            loginPassword = loginPassword,
                                            userPassword = ""
                                        )
                                    )
                                    db.userDao().findByPhone(phone)?.id ?: 0
                                }
                                navController.navigate("modules/$userId")
                            }
                        }
                        is ApiResult.Rejected -> {
                            // 后端拒绝：尝试本地兜底（历史本地账号未同步到后端的情况）
                            val user = db.userDao().login(phone, loginPassword)
                            if (user != null) {
                                if (user.isRestricted) {
                                    msg = "该账号已被限制，无法登录"
                                } else {
                                    navController.navigate("modules/${user.id}")
                                }
                            } else {
                                msg = r.message
                            }
                        }
                        ApiResult.Unreachable -> {
                            val user = db.userDao().login(phone, loginPassword)
                            if (user != null) {
                                if (user.isRestricted) {
                                    msg = "该账号已被限制，无法登录"
                                } else {
                                    navController.navigate("modules/${user.id}")
                                }
                            } else {
                                msg = "无法连接服务器，且本地无此账号"
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("登录") }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { navController.navigate("recover") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("忘记密码？") }
        TextButton(
            onClick = { serverInput = ServerConfig.getServerUrl(); showServerDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text("服务器设置（当前：${ServerConfig.getServerUrl()}）", style = MaterialTheme.typography.bodySmall) }
        if (showServerDialog) {
            AlertDialog(
                onDismissRequest = { showServerDialog = false },
                title = { Text("服务器地址") },
                text = {
                    Column {
                        TextField(
                            value = serverInput,
                            onValueChange = { serverInput = it },
                            singleLine = true,
                            label = { Text("http(s)://主机:端口") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("留空恢复构建默认地址", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val url = serverInput.trim()
                        if (url.isEmpty()) {
                            ServerConfig.resetToDefault()
                            msg = "已恢复默认地址"
                        } else if (url.startsWith("http://") || url.startsWith("https://")) {
                            ServerConfig.setServerUrl(url)
                            msg = "已保存，重新登录生效"
                        } else {
                            msg = "地址需以 http:// 或 https:// 开头"
                        }
                        showServerDialog = false
                    }) { Text("保存") }
                },
                dismissButton = { TextButton(onClick = { showServerDialog = false }) { Text("取消") } }
            )
        }
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
    }
}
