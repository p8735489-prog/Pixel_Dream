package io.inkrealm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
fun PromptPanel(vm: MainViewModel, openPicker: () -> Unit, modifier: Modifier) {
    Surface(
        modifier,
        shape = MaterialTheme.shapes.medium,
        // 噩梦式镂空：面板没有实心底，只留一圈描边，画布透过它露出来
        color = androidx.compose.ui.graphics.Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(14.dp)) {
            // 反向提示词行：左边输入、右边两个小图标（参考图布局）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.RemoveCircleOutline, null,
                    Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    Field(vm.negative, { vm.negative = it }, "添加反向提示词", 1, true)
                }
                IconButton(onClick = openPicker, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.AttachFile, "添加参考图", Modifier.size(18.dp))
                }
                IconButton(onClick = vm::newCanvas, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.NoteAdd, "新画布", Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Field(vm.prompt, { vm.prompt = it }, "描述你想画什么（英文效果更好）", 3, false)
            HorizontalDivider(
                Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            QuickParams(vm)
            // 撤销/重做 + 强度滑块
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::undo, enabled = vm.canUndo && !vm.busy, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, "撤销", Modifier.size(19.dp))
                }
                IconButton(onClick = vm::redo, enabled = vm.canRedo && !vm.busy, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, "重做", Modifier.size(19.dp))
                }
                // 强度只在图生图时有意义
                Slider(
                    value = vm.strength, onValueChange = { vm.strength = it }, valueRange = 0.05f..1f,
                    enabled = vm.useAsReference && vm.image != null, modifier = Modifier.weight(1f),
                )
                Text(
                    "${(vm.strength * 100).toInt()}%", Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // 底部：图生图开关 + 橙色生成按钮（带批量数字）
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = vm.useAsReference && vm.image != null,
                    enabled = vm.image != null,
                    onClick = { vm.useAsReference = !vm.useAsReference },
                    label = { Text("图生图") },
                )
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = vm.maskMode,
                    enabled = vm.image != null && !vm.busy,
                    onClick = {
                        vm.maskMode = !vm.maskMode
                        if (vm.maskMode) vm.useAsReference = true
                    },
                    label = { Text("重绘") },
                )
                Spacer(Modifier.weight(1f))
                // 生成按钮：橙红实心、圆角 18，右边接批量张数
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.height(44.dp).pressScale(0.94f).clickable {
                        if (vm.busy) vm.stopGenerating() else vm.generate()
                    },
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (vm.busy) Icons.Outlined.Stop else Icons.Outlined.AutoAwesome,
                            null, Modifier.size(19.dp), tint = Color.White,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (vm.busy) "停止" else "生成",
                            style = MaterialTheme.typography.labelLarge, color = Color.White,
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .background(Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                                .clickable(enabled = !vm.busy) {
                                    vm.batch = if (vm.batch >= 8) 1 else vm.batch + 1
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(
                                "×${vm.batch}", style = MaterialTheme.typography.labelMedium, color = Color.White,
                            )
                        }
                    }
                }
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
