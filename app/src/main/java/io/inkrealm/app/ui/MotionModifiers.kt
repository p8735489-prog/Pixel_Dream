package io.inkrealm.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// 以下修饰器都是从 TagAI 搬来的（ChatUi.kt / MainActivity.kt），参数保持一致，手感才一样。

/** 按下时缩小再弹回（弹簧 0.55/500），不拦截点击。 */
fun Modifier.pressScale(minScale: Float = 0.96f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    // 缩放属于"空间"变化：用 Expressive 的 fastSpatialSpec（带一点回弹）
    val scale by animateFloatAsState(
        if (pressed) minScale else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "pressScale",
    )
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    pressed = e.changes.any { it.pressed }
                }
            }
        }
        .graphicsLayer { scaleX = scale; scaleY = scale }
}

/** 列表项首次出现：从下方 14dp 淡入上滑。 */
fun Modifier.enterRise(): Modifier = composed {
    val rise = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(Unit) {
        launch { rise.animateTo(1f, spatial) }
        fade.animateTo(1f, effects)   // 透明度不允许回弹，所以走效果弹簧
    }
    this.graphicsLayer { alpha = fade.value.coerceIn(0f, 1f); translationY = (1f - rise.value) * 14.dp.toPx() }
}

/** 逐项上浮：第 index 项晚 40ms 出现（弹簧 0.82/380），用在网格和列表上形成"波浪"进场。 */
fun Modifier.softEnter(index: Int = 0): Modifier = composed {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(index) {
        visible = false
        delay((index.coerceAtMost(12)) * 40L)   // 超过 12 项不再继续延迟，避免滚到后面等很久
        visible = true
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "softEnterAlpha")
    val offset by animateFloatAsState(if (visible) 0f else 14f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "softEnterOffset")
    this.graphicsLayer { this.alpha = alpha.coerceIn(0f, 1f); translationY = offset.dp.toPx() }
}

/** 内容顶部边缘淡出。 */
fun Modifier.fadeTopEdge(height: Dp): Modifier =
    this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val h = height.toPx()
            drawRect(
                brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h),
                size = Size(size.width, h),
                blendMode = BlendMode.DstIn,
            )
        }

/** 向上滚动时顶部才开始淡出；静止在顶部时不遮住第一项。 */
fun Modifier.fadeTopEdgeWhenScrolled(scrollPx: () -> Int, maxHeight: Dp): Modifier =
    this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val h = minOf(scrollPx().toFloat(), maxHeight.toPx())
            if (h > 1f) drawRect(
                brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h),
                size = Size(size.width, h),
                blendMode = BlendMode.DstIn,
            )
        }
