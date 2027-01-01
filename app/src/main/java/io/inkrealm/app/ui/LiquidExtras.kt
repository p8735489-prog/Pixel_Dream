package io.inkrealm.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import io.inkrealm.app.ui.liquid.GlassParams
import io.inkrealm.app.ui.liquid.glass

/** 弹窗挂载点：液态玻璃弹窗要画在应用窗口里才能取到背后的画面，系统 Dialog 做不到。 */
class GlassDialogHost {
    class Entry(val dismiss: State<() -> Unit>, val body: State<@Composable ColumnScope.() -> Unit>)

    val entries = mutableStateListOf<Entry>()
}

val LocalGlassDialogHost = staticCompositionLocalOf<GlassDialogHost?> { null }

@Composable
fun GlassDialogLayer(host: GlassDialogHost, backdrop: Backdrop) {
    val params = LocalThemeController.current?.state?.glass ?: GlassParams()
    host.entries.forEach { entry ->
        key(entry) {
            BackHandler { entry.dismiss.value() }
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { entry.dismiss.value() }
                    .systemBarsPadding().imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.padding(32.dp).widthIn(max = 420.dp).fillMaxWidth()
                        .glass(backdrop, params, RoundedCornerShape(44.dp), 0.45f)
                        .clickable(remember { MutableInteractionSource() }, indication = null) {}
                        .padding(24.dp),
                    content = entry.body.value,
                )
            }
        }
    }
}

/** 液态玻璃进度条：细胶囊轨道加白色胶囊滑块，样式对齐液态滑块；progress 为空时来回滑动。 */
@Composable
fun LiquidProgress(progress: Float?, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val sweep = if (progress == null) {
        rememberInfiniteTransition(label = "liquidProgress").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "sweep",
        ).value
    } else 0f
    BoxWithConstraints(modifier.height(24.dp), contentAlignment = Alignment.CenterStart) {
        val total = maxWidth
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF787878).copy(alpha = 0.22f), CircleShape))
        if (progress == null) {
            Box(Modifier.offset(x = total * 0.65f * sweep).width(total * 0.35f).height(6.dp).background(accent, CircleShape))
        } else {
            val done = progress.coerceIn(0f, 1f)
            Box(Modifier.width(total * done).height(6.dp).background(accent, CircleShape))
            Box(
                Modifier.offset(x = (total - 30.dp).coerceAtLeast(0.dp) * done).size(30.dp, 18.dp)
                    .shadow(4.dp, CircleShape).background(Color.White, CircleShape),
            )
        }
    }
}
