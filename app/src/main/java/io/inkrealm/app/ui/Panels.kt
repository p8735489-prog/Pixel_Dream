package io.inkrealm.app.ui

import io.inkrealm.app.core.ditFit
import io.inkrealm.app.core.ditSnap
import io.inkrealm.app.core.ditMax
import io.inkrealm.app.core.DIT_MIN
import io.inkrealm.app.core.DitImport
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
        Panel.SETTINGS -> CreatePanel(vm)
        Panel.TOOLS -> CreatePanel(vm)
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

/** “出图”页：生成参数在上，重绘、扩图、超分等工具在下，一个列表滚到底。 */
@Composable
private fun CreatePanel(vm: MainViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RunOnSection(vm)
        SettingsPanel(vm)
        ToolsPanel(vm)
    }
}

@Composable
private fun SettingsPanel(vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section(tr("模型")) {
            Picker(vm.model?.label ?: tr("还没有模型"), vm.models.map { m -> m.label to { vm.select(m) } })
            vm.model?.let { m ->
                OutlinedTextField(
                    vm.modelPrompts[m.id].orEmpty(), { vm.setModelPrompt(m.id, it) }, Modifier.fillMaxWidth(),
                    label = { Text(tr("固定提示词（当前模型）")) }, shape = MaterialTheme.shapes.medium,
                )
            }
        }
        if (vm.model?.type?.isDit == true) LoraPage(vm)
        Section(tr("生成参数")) {
            Label(tr("尺寸"))
            val sizes = (vm.model?.let { sizesFor(it.type) } ?: listOf(512 to 512)) +
                // 14B 支持 720p，v79 以下只验证到 832×480
                (if (vm.model?.id?.endsWith("a14b") == true && vm.chip.arch >= 79) listOf(1280 to 720, 720 to 1280) else emptyList())
            Picker("${vm.size.first} × ${vm.size.second}", sizes.map { s -> "${s.first} × ${s.second}" to { vm.size = s } })
            vm.model?.takeIf { it.type.isDit && it.type != EngineType.IRIS && it.type != EngineType.WAN }?.let { m ->
                val max = ditMax(DitCatalog.byId(m.id)?.family ?: DitImport.familyOf(m.dir)?.family)
                Label(tr("宽度 {0}", vm.size.first))
                ThemedSlider(vm.size.first.toFloat(), {
                    val w = ditSnap(it, max)
                    vm.size = w to ditFit(w, vm.size.second)
                }, DIT_MIN.toFloat()..max.toFloat())
                Label(tr("高度 {0}", vm.size.second))
                ThemedSlider(vm.size.second.toFloat(), {
                    val h = ditSnap(it, max)
                    vm.size = ditFit(h, vm.size.first) to h
                }, DIT_MIN.toFloat()..max.toFloat())
                if (vm.size.first.toLong() * vm.size.second > 1024L * 1024L) Text(
                    tr("超过 1024×1024 后耗时与内存占用大幅增加，引擎可能被系统关闭。"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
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

