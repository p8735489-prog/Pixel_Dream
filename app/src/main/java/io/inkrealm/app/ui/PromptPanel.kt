package io.inkrealm.app.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import io.inkrealm.app.ui.liquid.glass

import io.inkrealm.app.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp

/** 首页底部面板：提示词、参数、生成。图片相关控件只在画布有图时出现。 */
@Composable
fun PromptPanel(vm: MainViewModel, openPicker: () -> Unit, onChat: () -> Unit, modifier: Modifier) {
    var showNegative by rememberSaveable { mutableStateOf(vm.negative.isNotBlank()) }
    val backdrop = LocalGlassBackdrop.current
    val shape = MaterialTheme.shapes.extraLarge
    val params = LocalThemeController.current?.state?.glass ?: io.inkrealm.app.ui.liquid.GlassParams()
    Surface(
        if (backdrop != null) modifier.glass(backdrop, params, shape) else modifier,
        shape = shape,
        color = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(vm.prompt, { vm.prompt = it }, tr("描述画面"), 2, false)
            TagSuggestions(vm.prompt) { vm.prompt = it }
            if (showNegative) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Field(vm.negative, { vm.negative = it }, tr("反向提示词"), 1, true)
            }
            QuickParams(vm)
            StatusMeter(vm.busy, vm.progress, vm.status, rememberRamUse(vm.busy))
            if (vm.image != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::undo, enabled = vm.canUndo && !vm.busy) { Icon(Icons.AutoMirrored.Outlined.Undo, tr("撤销")) }
                    IconButton(onClick = vm::redo, enabled = vm.canRedo && !vm.busy) { Icon(Icons.AutoMirrored.Outlined.Redo, tr("重做")) }
                    ThemedSlider(vm.strength, { vm.strength = it }, 0.05f..1f, Modifier.weight(1f), enabled = vm.useAsReference)
                    Text("${(vm.strength * 100).toInt()}%", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilterChip(vm.useAsReference, { vm.useAsReference = !vm.useAsReference }, label = { Text(tr("图生图")) })
                    // 裁切放在重绘之前：先选区域，再涂抹
                    AppFilterChip(vm.crop != null, { vm.editingCrop = true }, enabled = !vm.busy, label = { Text(tr("裁切")) })
                    AppFilterChip(
                        selected = vm.mask != null && vm.maskVersion >= 0, enabled = !vm.busy,
                        onClick = vm::openMaskEditor,
                        label = { Text(tr("重绘")) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 图标只占剩下的宽度：生成按钮先按自己的尺寸排，×N 才不会被挤掉
                Row(Modifier.weight(1f)) {
                    val slot = Modifier.weight(1f, fill = false)
                    IconButton(onClick = openPicker, modifier = slot) { Icon(Icons.Outlined.AttachFile, tr("添加参考图")) }
                    IconButton(onClick = { showNegative = !showNegative }, modifier = slot) { Icon(Icons.Outlined.RemoveCircleOutline, tr("反向提示词")) }
                    IconButton(onClick = vm::randomGenerate, modifier = slot, enabled = !vm.busy) { AppIcon(IconKey.SHUFFLE, tr("随机")) }
                    IconButton(onClick = onChat, modifier = slot) { Icon(Icons.Outlined.ChatBubbleOutline, tr("对话")) }
                }
                GenerateButton(vm)
            }
        }
    }
}

/**
 * 主操作按钮（Expressive 的 Medium 尺寸：高 56dp，全圆角）。
 * 按下时圆角从 28dp 收到 12dp 再弹回，这是 Expressive 按钮的“按压形变”；
 * 文字和图标用 onPrimary，深浅色、Monet 取色下都保证对比度。
 */
@Composable
internal fun GenerateButton(vm: MainViewModel) {
    if (uiStyle() != UiStyle.M3E) {
        // liquid glass 用自己的按钮；批量张数在面板里设
        ThemedButton(
            if (vm.busy) tr("停止") else tr("生成"),
            { if (vm.busy) vm.stopGenerating() else vm.generate() },
        )
        return
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(
        if (pressed) 12.dp else 28.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "generateCorner",
    )
    val container = if (vm.busy) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary
    val content = if (vm.busy) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
    Surface(
        onClick = { if (vm.busy) vm.stopGenerating() else vm.generate() },
        modifier = Modifier.heightIn(min = 56.dp),   // 用 min 而不是固定高度：字体放大时可以长高
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = content,
        interactionSource = source,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (vm.busy) Icons.Outlined.Stop else Icons.Outlined.AutoAwesome, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (vm.busy) tr("停止") else tr("生成"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            // 批量张数：单独一块可点区域，用内容色的 16% 做底（等同 M3 的 state layer 比例）
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(content.copy(alpha = 0.16f))
                    .clickable(enabled = !vm.busy) { vm.batch = if (vm.batch >= 8) 1 else vm.batch + 1 }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("×${vm.batch}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, lines: Int, dim: Boolean) {
    val color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    // 文字被外部改写（点选词条、套用历史参数）时光标移到末尾
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        value = field,
        onValueChange = { field = it; if (it.text != value) onChange(it.text) },
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = color),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        minLines = lines,
        maxLines = lines + 1,
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                inner()
            }
        },
    )
}
