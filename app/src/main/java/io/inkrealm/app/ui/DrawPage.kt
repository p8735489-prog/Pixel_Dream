package io.inkrealm.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 绘画页：创作画布卡片 → 提示词 → 模型选择（可上滑展开）。平板右侧常驻设置面板。 */
@Composable
fun DrawPage(vm: MainViewModel, openPicker: () -> Unit, wide: Boolean, onStore: () -> Unit) {
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxHeight().imePadding().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ElevatedCard(Modifier.weight(1f).fillMaxWidth()) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("创作画布", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { fullscreen = !fullscreen }) {
                        Icon(
                            if (fullscreen) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                            if (fullscreen) "还原画布" else "放大画布",
                        )
                    }
                }
                CanvasArea(vm, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp))
            }
            if (!fullscreen) {
                val width = if (wide) Modifier.widthIn(max = 640.dp) else Modifier.fillMaxWidth()
                PromptPanel(vm, openPicker, width, compact = !wide)
                ModelSelector(vm, width, onStore)
            }
        }
        if (wide) {
            Surface(Modifier.width(380.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surface) {
                PanelContent(Panel.SETTINGS, vm)
            }
        }
    }
}

/** 底部模型栏：显示当前模型；点标题或向上滑展开已下载列表，向下滑收起。 */
@Composable
private fun ModelSelector(vm: MainViewModel, modifier: Modifier, onStore: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ElevatedCard(
        modifier
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
            .draggable(
                rememberDraggableState { delta -> if (delta < -8f) open = true else if (delta > 8f) open = false },
                Orientation.Vertical,
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("模型选择", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, if (open) "收起" else "展开")
        }
        val current = vm.model
        if (current == null) {
            TextButton(onClick = onStore, Modifier.padding(start = 8.dp, bottom = 4.dp)) { Text("去商店下载模型") }
        } else if (!open) {
            val (w, h) = vm.size
            ModelRow(current.label, "$w × $h · ${if (current.type.needsNpu) "NPU" else "CPU"}", "已下载") { open = true }
        } else {
            Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                vm.models.forEach { m ->
                    ModelRow(m.label, if (m.type.needsNpu) "NPU" else "CPU", if (m.id == current.id) "使用中" else "已下载") {
                        vm.select(m)
                        open = false
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelRow(name: String, detail: String, badge: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(badge, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
    }
}
