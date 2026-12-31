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
fun PromptPanel(vm: MainViewModel, openPicker: () -> Unit, modifier: Modifier) {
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
            if (backdrop == null) QuickParams(vm) else {
                // 液态玻璃：参数收成一行摘要，点开再调
                var open by rememberSaveable { mutableStateOf(false) }
                if (vm.model != null) Text(
                    "${tr("步数 {0}", vm.steps)} · CFG ${"%.1f".format(vm.cfg)} · ${vm.size.first}×${vm.size.second}",
                    Modifier.fillMaxWidth().clip(CircleShape).clickable { open = !open }.padding(vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (open) QuickParams(vm)
            }
            if (vm.image != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::undo, enabled = vm.canUndo && !vm.busy) { Icon(Icons.AutoMirrored.Outlined.Undo, tr("撤销")) }
                    IconButton(onClick = vm::redo, enabled = vm.canRedo && !vm.busy) { Icon(Icons.AutoMirrored.Outlined.Redo, tr("重做")) }
                    ThemedSlider(vm.strength, { vm.strength = it }, 0.05f..1f, Modifier.weight(1f), enabled = vm.useAsReference)
                    Text("${(vm.strength * 100).toInt()}%", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilterChip(vm.useAsReference, { vm.useAsReference = !vm.useAsReference }, label = { Text(tr("图生图")) })
                    AppFilterChip(
                        selected = vm.mask != null && vm.maskVersion >= 0, enabled = !vm.busy,
                        onClick = vm::openMaskEditor,
                        label = { Text(tr("重绘")) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = openPicker) { Icon(Icons.Outlined.AttachFile, tr("添加参考图")) }
                IconButton(onClick = { showNegative = !showNegative }) { Icon(Icons.Outlined.RemoveCircleOutline, tr("反向提示词")) }
                IconButton(onClick = vm::randomGenerate, enabled = !vm.busy) { AppIcon(IconKey.SHUFFLE, tr("随机")) }
                Spacer(Modifier.weight(1f))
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
        // 液态玻璃：圆形发送按钮
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .background(if (vm.busy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                .clickable { if (vm.busy) vm.stopGenerating() else vm.generate() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (vm.busy) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                if (vm.busy) tr("停止") else tr("生成"),
                tint = if (vm.busy) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
            )
        }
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
