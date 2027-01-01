package io.inkrealm.app.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border

import androidx.compose.ui.graphics.Shape

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.liquid.GlassParams
import io.inkrealm.app.ui.liquid.LiquidButton
import io.inkrealm.app.ui.liquid.glass

/** 画布上可取样的背景层；只有液态玻璃风格下非空。 */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
fun uiStyle(): UiStyle = LocalThemeController.current?.state?.ui ?: UiStyle.M3E

/** 跟随界面风格的按钮。 */
@Composable
fun ThemedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true) {
    val style = uiStyle()
    val label: @Composable RowScope.() -> Unit = {
        Text(text, color = if (primary && enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge)
    }
    when {
        style == UiStyle.GLASS && enabled -> {
            val under = MaterialTheme.colorScheme.surfaceContainer
            LiquidButton(
                onClick, rememberCanvasBackdrop { drawRect(under) }, modifier,
                tint = if (primary) MaterialTheme.colorScheme.primary else Color.Unspecified,
                surfaceColor = if (primary) Color.Unspecified else under.copy(alpha = 0.3f),
                content = label,
            )
        }
        primary -> Button(onClick, modifier, enabled = enabled) { Text(text) }
        else -> OutlinedButton(onClick, modifier, enabled = enabled) { Text(text) }
    }
}

/** 跟随界面风格的分组卡片。 */
@Composable
fun ThemedCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (uiStyle() == UiStyle.GLASS) {
        GlassCard(modifier) { Column(Modifier.padding(16.dp), content = content) }
    } else {
        Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }
}

/**
 * 提示弹窗。液态玻璃风格画在当前窗口里（系统 Dialog 是另一个窗口，取不到背景）。
 */
@Composable
fun AppNotice(message: String, backdrop: Backdrop?, onShareLog: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val style = uiStyle()
    val body: @Composable ColumnScope.() -> Unit = {
        Text(tr("提示"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            onShareLog?.let { ThemedButton(tr("分享日志"), it, primary = false) }
            ThemedButton(tr("确认"), onDismiss)
        }
    }
    when {
        style == UiStyle.GLASS && backdrop != null -> Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val params = LocalThemeController.current?.state?.glass ?: GlassParams()
            Column(
                Modifier.padding(32.dp).widthIn(max = 420.dp).glass(backdrop, params, RoundedCornerShape(32.dp), 0.45f)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}.padding(24.dp),
                content = body,
            )
        }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("提示")) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(tr("确认")) } },
            dismissButton = onShareLog?.let { share -> { TextButton(onClick = share) { Text(tr("分享日志")) } } },
        )
    }
}

/** 浮层 / 卡片容器：液态玻璃风格是真玻璃（取样背后的画面），其它风格是不透明面 + 轻阴影。 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = MaterialTheme.shapes.large,
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    if (uiStyle() == UiStyle.GLASS && backdrop != null && !floating) {
        // 列表卡片不做实时模糊和折射：每张卡每帧取样太耗性能，半透明底加细描边即可
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Column(
                modifier.background(color.copy(alpha = ((LocalThemeController.current?.state?.glass ?: GlassParams()).opacity + 0.15f).coerceAtMost(1f)), shape)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
                    .clip(shape),
                content = content,
            )
        }
    } else if (uiStyle() == UiStyle.GLASS && backdrop != null) {
        val params = LocalThemeController.current?.state?.glass ?: GlassParams()
        // 只有悬浮按键投影、带 Q 弹；列表里的卡片用细描边
        val jelly = if (floating) io.inkrealm.app.ui.liquid.rememberJelly() else null
        val base = modifier.glass(backdrop, params, shape, color = color, shadow = floating, layer = jelly?.second)
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Column(
                if (jelly != null) base.then(jelly.first.modifier).then(jelly.first.gestureModifier)
                else base.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
                content = content,
            )
        }
    } else {
        Surface(modifier, shape = shape, color = color, contentColor = contentColor, shadowElevation = if (floating) 6.dp else 0.dp) {
            Column(content = content)
        }
    }
}
