package com.example.healthme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 动画配置数据类
 * 所有动画参数集中管理，方便后续调整
 */
data class AnimationConfig(
    val durationMillis: Int,
    val initialValue: Float,
    val targetValue: Float,
    val repeatMode: RepeatMode = RepeatMode.Reverse,
    val easing: androidx.compose.animation.core.Easing = FastOutSlowInEasing
)

/**
 * 动画配置对象 - 集中管理所有动画参数
 */
object AnimationConfigs {
    // 呼吸动画配置 - 更慢更柔和
    val BreathingScale = AnimationConfig(
        durationMillis = 1500,
        initialValue = 1f,
        targetValue = 1.08f
    )
    
    val BreathingAlpha = AnimationConfig(
        durationMillis = 1500,
        initialValue = 0.7f,
        targetValue = 1f
    )
    
    // 浮动动画配置 - 更慢位移更小
    val FloatingOffsetY = AnimationConfig(
        durationMillis = 2000,
        initialValue = -3f,
        targetValue = 3f
    )
    
    val FloatingShadowAlpha = AnimationConfig(
        durationMillis = 2000,
        initialValue = 0.08f,
        targetValue = 0.25f
    )
    
    // 旋转动画配置 - 更慢角度更小
    val RotatingAngle = AnimationConfig(
        durationMillis = 2500,
        initialValue = -8f,
        targetValue = 8f
    )
    
    // 脉冲动画配置 - 更慢幅度更小
    val PulsingScale = AnimationConfig(
        durationMillis = 1200,
        initialValue = 1f,
        targetValue = 1.15f
    )
    
    val PulsingAlpha = AnimationConfig(
        durationMillis = 1200,
        initialValue = 0.25f,
        targetValue = 0f
    )
    
    // 弹跳动画配置 - 更慢幅度更小
    val BouncingScale = AnimationConfig(
        durationMillis = 1600,
        initialValue = 1f,
        targetValue = 1.1f,
        repeatMode = RepeatMode.Restart
    )
    
    val BouncingRotation = AnimationConfig(
        durationMillis = 1600,
        initialValue = -4f,
        targetValue = 4f,
        repeatMode = RepeatMode.Restart
    )
    
    // 卡片动画配置 - 更慢更微妙
    val CardScale = AnimationConfig(
        durationMillis = 2500,
        initialValue = 1f,
        targetValue = 1.015f
    )
    
    val CardAlpha = AnimationConfig(
        durationMillis = 2500,
        initialValue = 0.85f,
        targetValue = 1f
    )
    
    // 导航栏图标缩放配置 - 更慢更平滑
    val NavIconScale = AnimationConfig(
        durationMillis = 1000,
        initialValue = 1f,
        targetValue = 1.12f
    )
    
    // 首页卡片缩放配置 - 更慢更微妙
    val FeedCardScale = AnimationConfig(
        durationMillis = 3000,
        initialValue = 1f,
        targetValue = 1.008f
    )
    
    // 背景配置
    val BackgroundAlpha = 0.15f
    val BackgroundAlphaHalf = 0.5f
    val IconExtraSize = 16.dp
    val BackgroundExtraSize = 8.dp
    
    // 粒子效果配置 - 更慢更柔和
    val ParticleCount = 5
    val ParticleDurationBase = 2500
    val ParticleDurationRandom = 1500
    val ParticleAlphaBase = 0.08f
    val ParticleAlphaTarget = 0.25f
    val ParticleSizeRatio = 0.04f
    val ParticleEasing = FastOutSlowInEasing
    val ParticleRepeatMode = RepeatMode.Reverse
}
