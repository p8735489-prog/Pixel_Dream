package io.inkrealm.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.Inspect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin as PinFilled
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.LoraPreset
import io.inkrealm.app.i18n.tr
import java.io.File
import kotlin.math.roundToInt

private fun step(value: Float) = (value * 20).roundToInt() / 20f

/** LoRA：预设、置顶、备注、封面。只对 DiT 模型显示。 */
@Composable
fun LoraPage(vm: MainViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importLora) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LoraPreset?>(null) }
    var noting by remember { mutableStateOf<File?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("LoRA 预设"), style = MaterialTheme.typography.titleMedium)
        vm.presets.forEach { p ->
            val active = vm.activePreset == p.id
            val c = MaterialTheme.colorScheme
            GlassCard(Modifier.fillMaxWidth(), color = if (active) c.secondaryContainer else c.surfaceContainer) {
                Row(Modifier.clickable { vm.togglePreset(p) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(vm, "p_" + p.id)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (active) tr("使用中 · {0} 个 LoRA", p.items.size) else tr("{0} 个 LoRA", p.items.size),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { editing = p }) { Icon(Icons.Outlined.Edit, tr("编辑")) }
                }
            }
        }
        AppOutlinedButton(onClick = {
            // 新预设默认带上当前已启用的 LoRA
            editing = LoraPreset(System.currentTimeMillis().toString(), "", vm.loraOn.toMap())
        }) { Text(tr("新建预设")) }

        Text("LoRA", style = MaterialTheme.typography.titleMedium)
        if (vm.userLoras.isEmpty()) {
            Text(
                tr("尚未导入 LoRA。LoRA 须与当前模型属于同一家族。"),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // 默认只列出置顶和已启用的
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("已启用 {0} / {1}", vm.userLoras.count { vm.loraOn[it.name] != null }, vm.userLoras.size),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                )
                Text(if (expanded) tr("收起") else tr("展开全部"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        vm.userLoras.sortedByDescending { it.name in vm.pins }
            .filter { expanded || it.name in vm.pins || vm.loraOn[it.name] != null }
            .forEach { f ->
                key(f.name) {
                    val strength = vm.loraOn[f.name]
                    val note = vm.notes[f.name].orEmpty()
                    val family by produceState<String?>("", f) {
                        value = withContext(Dispatchers.IO) { DitImport.safetensorsHeader(f)?.let(Inspect::loraFamily) }
                    }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Cover(vm, "l_" + f.name)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(f.name.removeSuffix(".safetensors"), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                    if (family != "") Text(
                                        family?.let { tr("适用模型：{0}", it) } ?: tr("适用模型：未识别"),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (note.isNotEmpty()) Text(note, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Checkbox(strength != null, { on -> vm.setLora(f.name, if (on) 1f else null) })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val pinned = f.name in vm.pins
                                IconButton(onClick = { vm.togglePin(f.name) }) {
                                    Icon(
                                        if (pinned) Icons.Filled.PinFilled else Icons.Outlined.PushPin,
                                        if (pinned) tr("取消置顶") else tr("置顶"),
                                        tint = if (pinned) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                    )
                                }
                                IconButton(onClick = { noting = f }) { Icon(Icons.Outlined.Edit, tr("备注")) }
                                var asking by remember { mutableStateOf(false) }
                                ConfirmDelete(f.name.takeIf { asking }, { asking = false }) { vm.deleteLora(f) }
                                if (expanded) IconButton(onClick = { asking = true }) { Icon(Icons.Outlined.Delete, tr("删除")) }
                            }
                            if (strength != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                ThemedSlider(strength, { vm.setLora(f.name, step(it)) }, 0f..2f, Modifier.weight(1f))
                                Text("%.2f".format(strength), Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        AppTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text(tr("导入 LoRA（.safetensors）")) }
    }

    noting?.let { f ->
        var text by remember(f) { mutableStateOf(vm.notes[f.name].orEmpty()) }
        AppAlertDialog(
            onDismissRequest = { noting = null },
            title = { Text(tr("备注")) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr("例如触发词、适用底模、推荐权重")) }) },
            confirmButton = { AppTextButton(onClick = { vm.setNote(f.name, text); noting = null }) { Text(tr("确定")) } },
            dismissButton = { AppTextButton(onClick = { noting = null }) { Text(tr("取消")) } },
        )
    }

    editing?.let { preset -> PresetEditor(vm, preset) { editing = null } }
}

@Composable
private fun PresetEditor(vm: MainViewModel, preset: LoraPreset, close: () -> Unit) {
    var name by remember(preset.id) { mutableStateOf(preset.name) }
    var prompt by remember(preset.id) { mutableStateOf(preset.prompt) }
    val items = remember(preset.id) { mutableStateMapOf<String, Float>().apply { putAll(preset.items) } }
    val exists = vm.presets.any { it.id == preset.id }
    AppAlertDialog(
        onDismissRequest = close,
        title = { Text(if (exists) tr("编辑预设") else tr("新建预设")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(tr("名称")) }, singleLine = true)
                OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(tr("固定提示词")) })
                if (vm.userLoras.isEmpty()) Text(tr("尚未导入 LoRA。LoRA 须与当前模型属于同一家族。"), Modifier.padding(top = 8.dp))
                vm.userLoras.sortedByDescending { it.name in vm.pins }.forEach { f ->
                    val weight = items[f.name]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(weight != null, { on -> if (on) items[f.name] = 1f else items.remove(f.name) })
                        Text(f.name.removeSuffix(".safetensors"), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (weight != null) Text("%.2f".format(weight), style = MaterialTheme.typography.labelMedium)
                    }
                    if (weight != null) ThemedSlider(weight, { items[f.name] = step(it) }, 0f..2f, Modifier.fillMaxWidth())
                }
                if (exists) AppTextButton(onClick = { vm.deletePreset(preset); close() }) {
                    Text(tr("删除预设"), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            AppTextButton(
                enabled = name.isNotBlank(),
                onClick = { vm.savePreset(preset.copy(name = name.trim(), prompt = prompt.trim(), items = items.toMap())); close() },
            ) { Text(tr("确定")) }
        },
        dismissButton = { AppTextButton(onClick = close) { Text(tr("取消")) } },
    )
}
