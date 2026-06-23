package com.example.healthme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 动态图标组件 - 支持多种动画效果
 * @param icon 图标向量
 * @param color 图标颜色
 * @param backgroundColor 背景颜色
 * @param size 图标大小
 * @param animationType 动画类型
 * @param enableBackground 是否启用灵动背景
 */
@Composable
fun AnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color = color.copy(alpha = AnimationConfigs.BackgroundAlpha),
    size: androidx.compose.ui.unit.Dp = 40.dp,
    animationType: IconAnimationType = IconAnimationType.Breathing,
    enableBackground: Boolean = true,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "iconAnimation")

    when (animationType) {
        IconAnimationType.Breathing -> {
            BreathingAnimatedIcon(
                icon = icon,
                color = color,
                backgroundColor = backgroundColor,
                size = size,
                infiniteTransition = infiniteTransition,
                enableBackground = enableBackground,
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
        IconAnimationType.Floating -> {
            FloatingAnimatedIcon(
                icon = icon,
                color = color,
                backgroundColor = backgroundColor,
                size = size,
                infiniteTransition = infiniteTransition,
                enableBackground = enableBackground,
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
        IconAnimationType.Rotating -> {
            RotatingAnimatedIcon(
                icon = icon,
                color = color,
                backgroundColor = backgroundColor,
                size = size,
                infiniteTransition = infiniteTransition,
                enableBackground = enableBackground,
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
        IconAnimationType.Pulsing -> {
            PulsingAnimatedIcon(
                icon = icon,
                color = color,
                backgroundColor = backgroundColor,
                size = size,
                infiniteTransition = infiniteTransition,
                enableBackground = enableBackground,
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
        IconAnimationType.Bouncing -> {
            BouncingAnimatedIcon(
                icon = icon,
                color = color,
                backgroundColor = backgroundColor,
                size = size,
                infiniteTransition = infiniteTransition,
                enableBackground = enableBackground,
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
    }
}

/**
 * 呼吸动画图标
 */
@Composable
private fun BreathingAnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color,
    size: androidx.compose.ui.unit.Dp,
    infiniteTransition: InfiniteTransition,
    enableBackground: Boolean,
    contentDescription: String?,
    modifier: Modifier
) {
    val scale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.BreathingScale.initialValue,
        targetValue = AnimationConfigs.BreathingScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.BreathingScale.durationMillis, easing = AnimationConfigs.BreathingScale.easing),
            repeatMode = AnimationConfigs.BreathingScale.repeatMode
        ),
        label = "breathingScale"
    )

    val alpha by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.BreathingAlpha.initialValue,
        targetValue = AnimationConfigs.BreathingAlpha.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.BreathingAlpha.durationMillis, easing = AnimationConfigs.BreathingAlpha.easing),
            repeatMode = AnimationConfigs.BreathingAlpha.repeatMode
        ),
        label = "breathingAlpha"
    )

    Box(
        modifier = modifier
            .size(size + AnimationConfigs.IconExtraSize)
            .scale(scale),
        contentAlignment = Alignment.Center
    ) {
        if (enableBackground) {
            Box(
                modifier = Modifier
                    .size(size + AnimationConfigs.BackgroundExtraSize)
                    .clip(CircleShape)
                    .background(backgroundColor.copy(alpha = alpha * AnimationConfigs.BackgroundAlphaHalf))
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color.copy(alpha = alpha),
            modifier = Modifier.size(size)
        )
    }
}

/**
 * 浮动动画图标
 */
@Composable
private fun FloatingAnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color,
    size: androidx.compose.ui.unit.Dp,
    infiniteTransition: InfiniteTransition,
    enableBackground: Boolean,
    contentDescription: String?,
    modifier: Modifier
) {
    val offsetY by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.FloatingOffsetY.initialValue,
        targetValue = AnimationConfigs.FloatingOffsetY.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.FloatingOffsetY.durationMillis, easing = AnimationConfigs.FloatingOffsetY.easing),
            repeatMode = AnimationConfigs.FloatingOffsetY.repeatMode
        ),
        label = "floatingOffsetY"
    )

    val shadowAlpha by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.FloatingShadowAlpha.initialValue,
        targetValue = AnimationConfigs.FloatingShadowAlpha.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.FloatingShadowAlpha.durationMillis, easing = AnimationConfigs.FloatingShadowAlpha.easing),
            repeatMode = AnimationConfigs.FloatingShadowAlpha.repeatMode
        ),
        label = "shadowAlpha"
    )

    Box(
        modifier = modifier
            .size(size + AnimationConfigs.IconExtraSize)
            .offset(y = offsetY.dp),
        contentAlignment = Alignment.Center
    ) {
        if (enableBackground) {
            Box(
                modifier = Modifier
                    .size(size + AnimationConfigs.BackgroundExtraSize)
                    .clip(CircleShape)
                    .background(backgroundColor)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * 旋转动画图标
 */
@Composable
private fun RotatingAnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color,
    size: androidx.compose.ui.unit.Dp,
    infiniteTransition: InfiniteTransition,
    enableBackground: Boolean,
    contentDescription: String?,
    modifier: Modifier
) {
    val rotation by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.RotatingAngle.initialValue,
        targetValue = AnimationConfigs.RotatingAngle.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.RotatingAngle.durationMillis, easing = AnimationConfigs.RotatingAngle.easing),
            repeatMode = AnimationConfigs.RotatingAngle.repeatMode
        ),
        label = "rotation"
    )

    Box(
        modifier = modifier
            .size(size + AnimationConfigs.IconExtraSize),
        contentAlignment = Alignment.Center
    ) {
        if (enableBackground) {
            Box(
                modifier = Modifier
                    .size(size + AnimationConfigs.BackgroundExtraSize)
                    .clip(CircleShape)
                    .background(backgroundColor)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier
                .size(size)
                .rotate(rotation)
        )
    }
}

/**
 * 脉冲动画图标
 */
@Composable
private fun PulsingAnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color,
    size: androidx.compose.ui.unit.Dp,
    infiniteTransition: InfiniteTransition,
    enableBackground: Boolean,
    contentDescription: String?,
    modifier: Modifier
) {
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.PulsingScale.initialValue,
        targetValue = AnimationConfigs.PulsingScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.PulsingScale.durationMillis, easing = AnimationConfigs.PulsingScale.easing),
            repeatMode = AnimationConfigs.PulsingScale.repeatMode
        ),
        label = "pulseScale"
    )

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.PulsingAlpha.initialValue,
        targetValue = AnimationConfigs.PulsingAlpha.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.PulsingAlpha.durationMillis, easing = AnimationConfigs.PulsingAlpha.easing),
            repeatMode = AnimationConfigs.PulsingAlpha.repeatMode
        ),
        label = "pulseAlpha"
    )

    Box(
        modifier = modifier
            .size(size + AnimationConfigs.IconExtraSize),
        contentAlignment = Alignment.Center
    ) {
        if (enableBackground) {
            // 脉冲背景效果
            Box(
                modifier = Modifier
                    .size((size + AnimationConfigs.BackgroundExtraSize) * pulseScale)
                    .clip(CircleShape)
                    .background(backgroundColor.copy(alpha = pulseAlpha))
            )
            Box(
                modifier = Modifier
                    .size(size + AnimationConfigs.BackgroundExtraSize)
                    .clip(CircleShape)
                    .background(backgroundColor)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * 弹跳动画图标
 */
@Composable
private fun BouncingAnimatedIcon(
    icon: ImageVector,
    color: Color,
    backgroundColor: Color,
    size: androidx.compose.ui.unit.Dp,
    infiniteTransition: InfiniteTransition,
    enableBackground: Boolean,
    contentDescription: String?,
    modifier: Modifier
) {
    val bounceScale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.BouncingScale.initialValue,
        targetValue = AnimationConfigs.BouncingScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = AnimationConfigs.BouncingScale.durationMillis
                AnimationConfigs.BouncingScale.initialValue at 0
                AnimationConfigs.BouncingScale.targetValue at 300
                AnimationConfigs.BouncingScale.initialValue at 600
                AnimationConfigs.BouncingScale.targetValue at 900
                AnimationConfigs.BouncingScale.initialValue at AnimationConfigs.BouncingScale.durationMillis
            },
            repeatMode = AnimationConfigs.BouncingScale.repeatMode
        ),
        label = "bounceScale"
    )

    val bounceRotation by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.BouncingRotation.initialValue,
        targetValue = AnimationConfigs.BouncingRotation.targetValue,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = AnimationConfigs.BouncingRotation.durationMillis
                AnimationConfigs.BouncingRotation.initialValue at 0
                AnimationConfigs.BouncingRotation.targetValue at 300
                AnimationConfigs.BouncingRotation.initialValue at 600
                AnimationConfigs.BouncingRotation.targetValue at 900
                AnimationConfigs.BouncingRotation.initialValue at AnimationConfigs.BouncingRotation.durationMillis
            },
            repeatMode = AnimationConfigs.BouncingRotation.repeatMode
        ),
        label = "bounceRotation"
    )

    Box(
        modifier = modifier
            .size(size + AnimationConfigs.IconExtraSize)
            .scale(bounceScale)
            .rotate(bounceRotation),
        contentAlignment = Alignment.Center
    ) {
        if (enableBackground) {
            Box(
                modifier = Modifier
                    .size(size + AnimationConfigs.BackgroundExtraSize)
                    .clip(CircleShape)
                    .background(backgroundColor)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * 灵动背景组件 - 带有粒子效果和渐变动画
 */
@Composable
fun DynamicBackground(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bgAnimation")

    val particlePositions = remember {
        List(AnimationConfigs.ParticleCount) {
            Offset(Random.nextFloat(), Random.nextFloat())
        }
    }

    val particleOffsets = particlePositions.map { pos ->
        infiniteTransition.animateFloat(
            initialValue = pos.x,
            targetValue = pos.x + 0.1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = AnimationConfigs.ParticleDurationBase + Random.nextInt(AnimationConfigs.ParticleDurationRandom),
                    easing = AnimationConfigs.ParticleEasing
                ),
                repeatMode = AnimationConfigs.ParticleRepeatMode
            ),
            label = "particleX"
        )
    }

    val particleAlphas = particlePositions.map { pos ->
        infiniteTransition.animateFloat(
            initialValue = AnimationConfigs.ParticleAlphaBase,
            targetValue = AnimationConfigs.ParticleAlphaTarget,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = AnimationConfigs.ParticleDurationBase + Random.nextInt(AnimationConfigs.ParticleDurationRandom),
                    easing = AnimationConfigs.ParticleEasing
                ),
                repeatMode = AnimationConfigs.ParticleRepeatMode
            ),
            label = "particleAlpha"
        )
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(backgroundColor)
    ) {
        // 粒子效果
        Canvas(modifier = Modifier.matchParentSize()) {
            particleOffsets.forEachIndexed { index, offsetAnim ->
                val alpha = particleAlphas[index].value
                val particleSize = size.minDimension * AnimationConfigs.ParticleSizeRatio
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = particleSize,
                    center = Offset(
                        offsetAnim.value * size.width,
                        particlePositions[index].y * size.height
                    )
                )
            }
        }
        content()
    }
}

/**
 * 动画类型枚举
 */
enum class IconAnimationType {
    Breathing,    // 呼吸动画 - 缩放和透明度变化
    Floating,     // 浮动动画 - 上下移动
    Rotating,     // 旋转动画 - 轻微旋转
    Pulsing,      // 脉冲动画 - 扩散效果
    Bouncing      // 弹跳动画 - 弹跳效果
}

/**
 * 动态图标卡片组件 - 用于应用网格项
 */
@Composable
fun AnimatedIconCard(
    icon: ImageVector,
    color: Color,
    title: String,
    description: String,
    animationType: IconAnimationType = IconAnimationType.Breathing,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cardAnimation")

    val cardScale by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.CardScale.initialValue,
        targetValue = AnimationConfigs.CardScale.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.CardScale.durationMillis, easing = AnimationConfigs.CardScale.easing),
            repeatMode = AnimationConfigs.CardScale.repeatMode
        ),
        label = "cardScale"
    )

    val cardAlpha by infiniteTransition.animateFloat(
        initialValue = AnimationConfigs.CardAlpha.initialValue,
        targetValue = AnimationConfigs.CardAlpha.targetValue,
        animationSpec = infiniteRepeatable(
            animation = tween(AnimationConfigs.CardAlpha.durationMillis, easing = AnimationConfigs.CardAlpha.easing),
            repeatMode = AnimationConfigs.CardAlpha.repeatMode
        ),
        label = "cardAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .scale(cardScale)
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = AnimationConfigs.BackgroundAlpha * cardAlpha))
            .clickable { onClick() }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AnimatedIcon(
            icon = icon,
            color = color,
            animationType = animationType,
            size = 40.dp
        )
        Spacer(modifier = Modifier.height(8.dp))
        androidx.compose.material3.Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
        )
        androidx.compose.material3.Text(
            text = description,
            fontSize = 10.sp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
