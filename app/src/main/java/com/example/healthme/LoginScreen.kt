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
                    navController.navigate("register/$phone/$loginPassword")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("注册") }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                scope.launch {
                    val user = db.userDao().login(phone, loginPassword)
                    if (user != null) {
                        if (user.isRestricted) {
                            msg = "该账号已被限制，无法登录"
                        } else {
                            navController.navigate("modules/${user.id}")
                        }
                    } else {
                        msg = "手机号或密码错误"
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
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
    }
}
