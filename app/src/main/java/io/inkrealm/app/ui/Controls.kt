package io.inkrealm.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import io.inkrealm.app.ui.liquid.LiquidButton
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard

/*
 * 全应用的按钮、标签、弹窗、菜单都从这里走：按界面风格换成液态玻璃 / Miuix / M3。
 * 参数名和 M3 一致。液态玻璃按钮没有禁用态，禁用时退回 M3。
 */

private enum class Kind { FILLED, TONAL, OUTLINED, TEXT }

@Composable
private fun StyledButton(kind: Kind, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, content: @Composable RowScope.() -> Unit) {
    val style = uiStyle()
    val c = MaterialTheme.colorScheme
    val strong = kind == Kind.FILLED
    val ink = if (strong) c.onPrimary else if (kind == Kind.TEXT) c.primary else c.onSurface
    val inked: @Composable RowScope.() -> Unit = {
        val row = this
        CompositionLocalProvider(LocalContentColor provides ink) { row.content() }
    }
    when {
        style == UiStyle.GLASS && enabled -> {
            val under = c.surfaceContainer
            LiquidButton(
                onClick, LocalGlassBackdrop.current ?: rememberCanvasBackdrop { drawRect(under) }, modifier,
                tint = if (strong) c.primary else Color.Unspecified,
                surfaceColor = if (strong) Color.Unspecified else under.copy(alpha = if (kind == Kind.TEXT) 0.2f else 0.45f),
                content = inked,
            )
        }
        style == UiStyle.MIUIX && enabled -> MiuixButton(
            onClick, modifier,
            colors = if (strong) MiuixButtonDefaults.buttonColorsPrimary() else MiuixButtonDefaults.buttonColors(),
            content = inked,
        )
        kind == Kind.FILLED -> Button(onClick, modifier, enabled = enabled, content = content)
        kind == Kind.TONAL -> FilledTonalButton(onClick, modifier, enabled = enabled, content = content)
        kind == Kind.OUTLINED -> OutlinedButton(onClick, modifier, enabled = enabled, content = content)
        else -> TextButton(onClick, modifier, enabled = enabled, content = content)
    }
}

@Composable
fun AppButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    StyledButton(Kind.FILLED, onClick, modifier, enabled, content)

@Composable
fun AppTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    StyledButton(Kind.TONAL, onClick, modifier, enabled, content)

@Composable
fun AppOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    StyledButton(Kind.OUTLINED, onClick, modifier, enabled, content)

@Composable
fun AppTextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    StyledButton(Kind.TEXT, onClick, modifier, enabled, content)

@Composable
fun AppFilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (uiStyle() == UiStyle.M3E || !enabled) FilterChip(selected, onClick, label, modifier, enabled = enabled)
    else StyledButton(if (selected) Kind.FILLED else Kind.TONAL, onClick, modifier, true) { label() }
}

@Composable
fun AppAssistChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) {
    if (uiStyle() == UiStyle.M3E) AssistChip(onClick, label, modifier)
    else StyledButton(Kind.TONAL, onClick, modifier, true) { label() }
}

@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val style = uiStyle()
    if (style == UiStyle.M3E) {
        AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text)
        return
    }
    val body: @Composable ColumnScope.() -> Unit = {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            title?.let { ProvideTextStyle(MaterialTheme.typography.titleLarge, it); Spacer(Modifier.height(12.dp)) }
            text?.let { Box(Modifier.weight(1f, fill = false)) { it() } }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
    // 系统弹窗是独立窗口，玻璃取不到背后的画面，这里用半透明玻璃色
    Dialog(onDismissRequest) {
        if (style == UiStyle.MIUIX) MiuixCard(insideMargin = PaddingValues(24.dp), content = body)
        else Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)) {
            Column(Modifier.padding(24.dp), content = body)
        }
    }
}

@Composable
fun AppDropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val style = uiStyle()
    val c = MaterialTheme.colorScheme
    DropdownMenu(
        expanded, onDismissRequest,
        shape = RoundedCornerShape(if (style == UiStyle.M3E) 12.dp else 24.dp),
        containerColor = if (style == UiStyle.GLASS) c.surface.copy(alpha = 0.85f) else c.surfaceContainer,
        content = content,
    )
}
