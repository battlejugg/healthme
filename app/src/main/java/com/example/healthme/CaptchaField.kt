package com.example.healthme

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 图形人机验证码 UI 组件（Phase 2）
 *
 * 行布局：验证码图片（150×60dp，点击刷新）+ "换一张"按钮 + 输入框
 * 图片解码失败时显示占位文本（不崩）
 *
 * @param state CaptchaState 实例（由 remember 持有）
 * @param onValueChange 输入值变化回调
 * @param modifier 布局修饰符
 */
@Composable
fun CaptchaField(
    state: CaptchaState,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 验证码图片（150×60dp，点击刷新）
        if (state.pngBase64 != null) {
            val pngBytes = remember(state.pngBase64) {
                runCatching {
                    val base64 = state.pngBase64!!.substringAfter(",")
                    Base64.decode(base64, Base64.DEFAULT)
                }.getOrNull()
            }
            val bitmap = pngBytes?.let {
                runCatching {
                    BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "图形验证码",
                    modifier = Modifier
                        .width(150.dp)
                        .height(60.dp)
                        .clickable { scope.launch { state.refresh() } }
                )
            } else {
                Text(
                    "验证码加载失败，点击重试",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .width(150.dp)
                        .height(60.dp)
                        .clickable { scope.launch { state.refresh() } }
                )
            }
        } else {
            // 加载中占位
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(60.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
        }

        // "换一张"按钮
        OutlinedButton(
            onClick = { scope.launch { state.refresh() } },
            enabled = !state.loading,
            modifier = Modifier.height(60.dp)
        ) {
            Text("换一张")
        }

        // 输入框
        OutlinedTextField(
            value = state.input,
            onValueChange = { onValueChange(it) },
            label = { Text("图形验证码") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 图形验证码状态（由 remember 持有）
 *
 * 首帧自动加载，refresh() 可手动刷新
 */
class CaptchaState {
    var captchaId by mutableStateOf("")
        private set
    var pngBase64 by mutableStateOf<String?>(null)
        private set
    var input by mutableStateOf("")
    var loading by mutableStateOf(false)
        private set

    suspend fun refresh() {
        loading = true
        input = ""
        try {
            when (val r = ApiClient.fetchCaptcha()) {
                is ApiResult.Success -> {
                    captchaId = r.data.get("data")?.asJsonObject?.get("captchaId")?.asString ?: ""
                    pngBase64 = r.data.get("data")?.asJsonObject?.get("pngBase64")?.asString
                }
                is ApiResult.Rejected -> {
                    captchaId = ""
                    pngBase64 = null
                }
                ApiResult.Unreachable -> {
                    captchaId = ""
                    pngBase64 = null
                }
            }
        } finally {
            loading = false
        }
    }
}
