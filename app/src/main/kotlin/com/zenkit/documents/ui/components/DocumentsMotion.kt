package com.zenkit.documents.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 页面 tonal 背景：顶部一层品牌暖色晕染，向下过渡到页面底色。 */
@Composable
fun DocumentsBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to palette.backgroundTop,
                    0.30f to palette.background,
                    1.0f to palette.background,
                ),
            ),
    ) {
        content()
    }
}

/** 带按压回弹与触感反馈的点击修饰符：按下时轻微缩小，松开回弹。 */
fun Modifier.pressClickable(
    enabled: Boolean = true,
    role: Role? = null,
    haptic: Boolean = true,
    pressedScale: Float = 0.94f,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressScale",
    )
    val haptics = LocalHapticFeedback.current
    val indication = LocalIndication.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = indication,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

/** 列表 / 卡片入场：淡入并自下而上轻移，按 index 递增延迟形成错落感。 */
fun Modifier.staggeredEntrance(
    index: Int = 0,
    stepMillis: Int = 26,
    maxSteps: Int = 10,
): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 300,
                delayMillis = index.coerceIn(0, maxSteps) * stepMillis,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 26.dp.toPx()
    }
}

/** 斜向扫光：给加载占位块叠加一道循环掠过的亮带。 */
@Composable
fun ShimmerOverlay(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerProgress",
    )
    val tint = color.copy(alpha = 0.24f)
    Box(
        modifier = modifier.drawBehind {
            val width = size.width
            val height = size.height
            val sweep = width * 0.6f
            val x = -sweep + (width + sweep * 2f) * progress
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, tint, Color.Transparent),
                    start = Offset(x - sweep / 2f, 0f),
                    end = Offset(x + sweep / 2f, height),
                ),
            )
        },
    )
}

/** 骨架屏占位块：圆角底色 + 扫光，用于加载态代替空白等待。 */
@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    color: Color? = null,
) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = modifier
            .clip(shape)
            .background(color ?: palette.surfaceAlt),
    ) {
        ShimmerOverlay(
            modifier = Modifier.matchParentSize(),
            color = if (palette.isDark) Color.White.copy(alpha = 0.55f) else Color.White,
        )
    }
}
