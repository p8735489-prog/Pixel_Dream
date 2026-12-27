package io.inkrealm.app.ui

import io.inkrealm.app.i18n.tr
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.buildFor
import io.inkrealm.app.core.samplersFor
import io.inkrealm.app.core.schedulesFor
import io.inkrealm.app.core.splitSampler
import io.inkrealm.app.core.withSampler
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.core.sizesFor
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 顶栏和浮动底栏占的高度：滚动页面把它加在内容内边距里，内容就能从它们下面滑过。 */
internal val LocalBarPadding = compositionLocalOf { PaddingValues(0.dp) }

@Composable
fun PanelContent(panel: Panel, vm: MainViewModel) {
    when (panel) {
        Panel.PROJECTS -> HistoryPanel(vm)
        Panel.SETTINGS -> SettingsPanel(vm)
        Panel.TOOLS -> ToolsPanel(vm)
        Panel.STORE -> StorePanel(vm)
        Panel.ADVANCED -> AdvancedPanel(vm)
    }
}

/** 设置卡片：ElevatedCard（surfaceContainer 底、large 圆角），标题 titleMedium，和 Local Dream 的卡片一致。 */
@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    ThemedCard(
        Modifier.fillMaxWidth().enterRise()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun Picker(current: String, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = true },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    current, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Icon(
                    Icons.Outlined.KeyboardArrowDown, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

@Composable
private fun SettingsPanel(vm: MainViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section(tr("模型")) {
            Picker(vm.model?.label ?: tr("还没有模型"), vm.models.map { m -> m.label to { vm.select(m) } })
        }
        if (vm.model?.type?.isDit == true) LoraSection(vm)
        Section(tr("生成参数")) {
            Label(tr("尺寸"))
            val sizes = vm.model?.let { sizesFor(it.type) } ?: listOf(512 to 512)
            Picker("${vm.size.first} × ${vm.size.second}", sizes.map { s -> "${s.first} × ${s.second}" to { vm.size = s } })
            Label(tr("步数 {0}", vm.steps))
            ThemedSlider(vm.steps.toFloat(), { vm.steps = it.roundToInt() }, 1f..50f)
            Label(tr("引导强度 CFG {0}", "%.1f".format(vm.cfg)))
            ThemedSlider(vm.cfg, { vm.cfg = (it * 2).roundToInt() / 2f }, 1f..20f)
            Label(tr("采样器"))
            val engine = vm.model?.type ?: EngineType.SD15_NPU
            val (base, suffix) = splitSampler(vm.sampler)
            Picker(
                samplersFor(engine).firstOrNull { it.second == base }?.first ?: base,
                samplersFor(engine).map { (label, value) -> label to { vm.sampler = withSampler(engine, vm.sampler, value) } },
            )
            val schedules = schedulesFor(engine, vm.sampler)
            if (schedules.isNotEmpty()) {
                Label(tr("调度器"))
                Picker(
                    schedules.firstOrNull { it.second == suffix }?.first ?: "Normal",
                    schedules.map { (label, value) -> label to { vm.sampler = base + value } },
                )
            }
            Label(tr("种子"))
            OutlinedTextField(
                vm.seedText, { text -> vm.seedText = text.filter(Char::isDigit).take(10) },
                Modifier.fillMaxWidth(), placeholder = { Text(tr("留空为随机")) }, singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        TagDictionarySection()
        val type = vm.model?.type
        if (type == EngineType.SD15_CPU || type == EngineType.SDXL_MNN) {
            Section(tr("运行设备")) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(vm.useGpu, role = Role.Switch) { vm.useGpu = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("使用 GPU（OpenCL）"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    ThemedSwitch(vm.useGpu) { vm.useGpu = it }
                }
            }
        }
    }
}

/** LoRA：导入 .safetensors，勾选启用，滑块调强度。只对 DiT 模型显示。 */
@Composable
private fun LoraSection(vm: MainViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importLora)
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Section("LoRA") {
        if (vm.userLoras.isEmpty()) {
            Text(
                tr("尚未导入 LoRA。LoRA 须与当前模型属于同一家族。"),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // 默认只列出已启用的，其余收起，避免设置页过长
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
        vm.userLoras.filter { expanded || vm.loraOn[it.name] != null }.forEach { f ->
            val strength = vm.loraOn[f.name]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(strength != null, { on -> if (on) vm.loraOn[f.name] = 1f else vm.loraOn.remove(f.name) })
                Text(f.name.removeSuffix(".safetensors"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (expanded) IconButton(onClick = { vm.deleteLora(f) }) { Icon(Icons.Outlined.Delete, tr("删除")) }
            }
            if (strength != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemedSlider(strength, { vm.loraOn[f.name] = (it * 20).roundToInt() / 20f }, 0f..2f, Modifier.weight(1f))
                    Text("%.2f".format(strength), Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        AppTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text(tr("导入 LoRA（.safetensors）")) }
    }
}
