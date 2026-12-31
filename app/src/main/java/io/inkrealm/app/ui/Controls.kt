package io.inkrealm.app.ui

import io.inkrealm.app.i18n.tr
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.shape.CircleShape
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

/*
 * 全应用的按钮、标签、弹窗、菜单都从这里走：按界面风格换成liquid glass / M3。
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
    // M3E：不要描边小框，用填充胶囊，选中项用主色
    if (uiStyle() == UiStyle.M3E || !enabled) FilterChip(
        selected, onClick, label, modifier, enabled = enabled, shape = CircleShape, border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
    else StyledButton(if (selected) Kind.FILLED else Kind.TONAL, onClick, modifier, true) { label() }
}

@Composable
fun AppAssistChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) {
    if (uiStyle() == UiStyle.M3E) AssistChip(
        onClick, label, modifier, shape = CircleShape, border = null,
        colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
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
    val host = LocalGlassDialogHost.current
    if (host != null) {
        // 挂到主界面最上层，玻璃才能折射背后的画面
        val dismiss = rememberUpdatedState(onDismissRequest)
        val content = rememberUpdatedState(body)
        DisposableEffect(host) {
            val entry = GlassDialogHost.Entry(dismiss, content)
            host.entries.add(entry)
            onDispose { host.entries.remove(entry) }
        }
        return
    }
    // 系统弹窗是独立窗口，玻璃取不到背后的画面，这里用半透明玻璃色
    Dialog(onDismissRequest) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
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
        containerColor = c.surfaceContainer,
        content = content,
    )
}

/** 删除文件前的二次确认。name 为 null 时不显示。 */
@Composable
fun ConfirmDelete(name: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    if (name == null) return
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("删除“{0}”？", name)) },
        text = { Text(tr("删除后需要重新下载或导入。")) },
        confirmButton = { AppTextButton(onClick = { onConfirm(); onDismiss() }) { Text(tr("删除"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(tr("取消")) } },
    )
}
