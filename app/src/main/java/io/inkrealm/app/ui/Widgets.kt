package io.inkrealm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import io.inkrealm.app.ui.liquid.LiquidSlider
import io.inkrealm.app.ui.liquid.LiquidToggle
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch

private val style @Composable get() = LocalThemeController.current?.state?.ui ?: UiStyle.M3E

/** 跟随界面风格的滑块。 */
@Composable
fun ThemedSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, enabled: Boolean = true) {
    // 液态玻璃滑块没有禁用态，禁用时退回 M3
    when (if (style == UiStyle.GLASS && !enabled) UiStyle.M3E else style) {
        UiStyle.M3E -> Slider(value, onChange, modifier, enabled = enabled, valueRange = range)
        UiStyle.MIUIX -> MiuixSlider(value, onChange, modifier, enabled = enabled, valueRange = range)
        UiStyle.GLASS -> {
            val under = MaterialTheme.colorScheme.surfaceContainer
            // raw 记手指的连续位置：调用方会取整时，慢慢拖也不会卡在原地
            var raw by remember { mutableFloatStateOf(value) }
            LaunchedEffect(value) { raw = value }
            val change by rememberUpdatedState(onChange)
            LiquidSlider(remember { { raw } }, remember { { v -> raw = v; change(v) } }, range,
                0.001f * (range.endInclusive - range.start), rememberCanvasBackdrop { drawRect(under) }, modifier)
        }
    }
}

/** 跟随界面风格的开关。 */
@Composable
fun ThemedSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    // 液态玻璃开关没有禁用态，禁用时退回 M3
    when (if (style == UiStyle.GLASS && !enabled) UiStyle.M3E else style) {
        UiStyle.M3E -> Switch(checked, onChange, enabled = enabled)
        UiStyle.MIUIX -> MiuixSwitch(checked, onChange, enabled = enabled)
        UiStyle.GLASS -> {
            val under = MaterialTheme.colorScheme.surfaceContainer
            // 组件内部只记住第一次传入的回调，这里给它稳定的、总读最新值的版本
            val latest by rememberUpdatedState(checked)
            val change by rememberUpdatedState(onChange)
            LiquidToggle(remember { { latest } }, remember { { v -> change(v) } }, rememberCanvasBackdrop { drawRect(under) })
        }
    }
}
