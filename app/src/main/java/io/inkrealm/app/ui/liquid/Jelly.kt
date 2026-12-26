package io.inkrealm.app.ui.liquid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.tanh

/** Q 弹：按住放大、拖动时朝手指方向拉伸，松手弹回（算法同演示应用的 LiquidButton）。 */
@Composable
fun rememberJelly(): Pair<InteractiveHighlight, GraphicsLayerScope.() -> Unit> {
    val scope = rememberCoroutineScope()
    val touch = remember(scope) { InteractiveHighlight(animationScope = scope) }
    val layer: GraphicsLayerScope.() -> Unit = {
        val press = touch.pressProgress
        val scale = lerp(1f, 1f + 8.dp.toPx() / size.height, press)
        val max = size.minDimension
        val offset = touch.offset
        translationX = max * tanh(0.08f * offset.x / max)
        translationY = max * tanh(0.08f * offset.y / max)
        val stretch = 12.dp.toPx() / size.height
        scaleX = scale + stretch * (abs(offset.x) / size.maxDimension).coerceAtMost(1f)
        scaleY = scale + stretch * (abs(offset.y) / size.maxDimension).coerceAtMost(1f)
    }
    return touch to layer
}
