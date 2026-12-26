package io.inkrealm.app.ui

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

/** 底部浮动面板：反向提示词、正向提示词、撤销/重做、强度滑块、生成按钮。 */
@Composable
fun PromptPanel(vm: MainViewModel, openPicker: () -> Unit, modifier: Modifier, compact: Boolean = false) {
    // 手机上默认只露提示词和生成按钮，其余参数点开再看，把高度让给画布
    var more by rememberSaveable { mutableStateOf(false) }
    val full = !compact || more
    val backdrop = LocalGlassBackdrop.current
    val shape = MaterialTheme.shapes.extraLarge
    val params = LocalThemeController.current?.state?.glass ?: io.inkrealm.app.ui.liquid.GlassParams()
    Surface(
        if (backdrop != null) modifier.glass(backdrop, params, shape) else modifier,
        shape = shape,
        // 噩梦式镂空：面板没有实心底，只留一圈描边，画布透过它露出来
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (compact) {
                Text(tr("提示词"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Field(vm.prompt, { vm.prompt = it }, tr("输入绘画提示词……"), 2, false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppTextButton(onClick = { more = !more }) { Text(if (more) tr("收起参数") else tr("更多参数")) }
                    Spacer(Modifier.weight(1f))
                    GenerateButton(vm)
                }
            }
            if (full) Column(if (compact) Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()) else Modifier) {
            // 反向提示词行：左边输入、右边两个小图标（参考图布局）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.RemoveCircleOutline, null,
                    Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    Field(vm.negative, { vm.negative = it }, tr("添加反向提示词"), 1, true)
                }
                // 「新画布」已在顶栏左侧，这里不再重复
                IconButton(onClick = openPicker) {
                    Icon(Icons.Outlined.AttachFile, tr("添加参考图"), Modifier.size(20.dp))
                }
            }
            if (!compact) {
                Spacer(Modifier.height(8.dp))
                Field(vm.prompt, { vm.prompt = it }, tr("描述你想画什么（英文效果更好）"), 3, false)
            }
            HorizontalDivider(
                Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            QuickParams(vm)
            // 撤销/重做 + 强度滑块
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::undo, enabled = vm.canUndo && !vm.busy) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, tr("撤销"))
                }
                IconButton(onClick = vm::redo, enabled = vm.canRedo && !vm.busy) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, tr("重做"))
                }
                // 强度只在图生图时有意义
                ThemedSlider(
                    value = vm.strength, onChange = { vm.strength = it }, range = 0.05f..1f,
                    enabled = vm.useAsReference && vm.image != null, modifier = Modifier.weight(1f),
                )
                Text(
                    "${(vm.strength * 100).toInt()}%", Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // 底部：图生图 / 重绘开关 + 主操作按钮。芯片放在可滚动区里，系统字体放大时不会挤掉按钮
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppFilterChip(
                        selected = vm.useAsReference && vm.image != null,
                        enabled = vm.image != null,
                        onClick = { vm.useAsReference = !vm.useAsReference },
                        label = { Text(tr("图生图")) },
                    )
                    AppFilterChip(
                        selected = vm.maskMode,
                        enabled = vm.image != null && !vm.busy,
                        onClick = {
                            vm.maskMode = !vm.maskMode
                            if (vm.maskMode) vm.useAsReference = true
                        },
                        label = { Text(tr("重绘")) },
                    )
                }
                if (!compact) {
                    Spacer(Modifier.width(12.dp))
                    GenerateButton(vm)
                }
            }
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
    BasicTextField(
        value = value,
        onValueChange = onChange,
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
