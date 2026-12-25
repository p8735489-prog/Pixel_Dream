package io.inkrealm.app.ui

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
    ElevatedCard(
        Modifier.fillMaxWidth().enterRise()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
        }
    }
}

@Composable
private fun SettingsPanel(vm: MainViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("模型") {
            Picker(vm.model?.label ?: "还没有模型", vm.models.map { m -> m.label to { vm.select(m) } })
        }
        if (vm.model?.type?.isDit == true) LoraSection(vm)
        Section("尺寸") {
            val sizes = vm.model?.let { sizesFor(it.type) } ?: listOf(512 to 512)
            Picker("${vm.size.first} × ${vm.size.second}", sizes.map { s -> "${s.first} × ${s.second}" to { vm.size = s } })
        }
        Section("步数 ${vm.steps}") {
            Slider(vm.steps.toFloat(), { vm.steps = it.roundToInt() }, valueRange = 1f..50f)
        }
        Section("引导强度 CFG ${"%.1f".format(vm.cfg)}") {
            Slider(vm.cfg, { vm.cfg = (it * 2).roundToInt() / 2f }, valueRange = 1f..20f)
        }
        Section("采样器") {
            Picker(
                samplersFor(vm.model?.type ?: EngineType.SD15_NPU).firstOrNull { it.second == vm.sampler }?.first ?: vm.sampler,
                samplersFor(vm.model?.type ?: EngineType.SD15_NPU).map { (label, value) -> label to { vm.sampler = value } },
            )
        }
        Section("种子") {
            OutlinedTextField(
                vm.seedText, { text -> vm.seedText = text.filter(Char::isDigit).take(10) },
                Modifier.fillMaxWidth(), placeholder = { Text("留空为随机") }, singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        val type = vm.model?.type
        if (type == EngineType.SD15_CPU || type == EngineType.SDXL_MNN) {
            Section("运行设备") {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(vm.useGpu, role = Role.Switch) { vm.useGpu = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("使用 GPU（OpenCL）", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(vm.useGpu, null)
                }
            }
        }
    }
}

@Composable
private fun HistoryPanel(vm: MainViewModel) {
    if (vm.history.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(LocalBarPadding.current).padding(16.dp), contentAlignment = Alignment.TopCenter) {
            ElevatedCard(shape = MaterialTheme.shapes.large) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Collections, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("还没有作品", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "回到「绘画」页写好提示词，点生成，作品会出现在这里 🎨",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }
    // 点缩略图进入全屏查看（捏合缩放、拖动、上一张/下一张），和 Local Dream 的相册一致
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    LazyVerticalGrid(
        GridCells.Adaptive(104.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = LocalBarPadding.current.calculateTopPadding() + 8.dp,
            bottom = LocalBarPadding.current.calculateBottomPadding() + 8.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(vm.history, key = { _, f -> f.name }) { index, file -> Thumbnail(file, index) { viewing = index } }
    }
    val index = viewing
    if (index != null) {
        // 删除后列表变短：越界就收起或回退一张
        if (index >= vm.history.size) { viewing = if (vm.history.isEmpty()) null else vm.history.size - 1; return }
        val file = vm.history[index]
        val full by produceState<android.graphics.Bitmap?>(null, file) {
            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { viewing = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            ZoomableImageOverlay(
                bitmap = full,
                onDismiss = { viewing = null },
                showScaleIndicator = true,
                indexLabel = "${index + 1} / ${vm.history.size}",
                canGoPrevious = index > 0,
                canGoNext = index < vm.history.size - 1,
                onGoPrevious = { viewing = index - 1 },
                onGoNext = { viewing = index + 1 },
            ) {
                OverlayIconButton(Icons.Outlined.Brush, "用这张继续画（套回参数）") { vm.openHistory(file); viewing = null }
                OverlayIconButton(Icons.Outlined.Share, "分享") { vm.openHistory(file); vm.share() }
                OverlayIconButton(Icons.Outlined.Delete, "删除") { vm.deleteHistory(file) }
                OverlayIconButton(Icons.Outlined.Close, "关闭") { viewing = null }
            }
        }
    }
}

/** 缩略图在后台解码并缩小，避免列表卡顿。 */
@Composable
private fun Thumbnail(file: File, index: Int, onClick: () -> Unit) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
        }
    }
    Box(Modifier.aspectRatio(1f).pressScale(0.94f).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        bitmap?.let { Image(it.asImageBitmap(), "历史作品", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** LoRA：导入 .safetensors，勾选启用，滑块调强度。只对 DiT 模型显示。 */
@Composable
private fun LoraSection(vm: MainViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importLora)
    }
    Section("LoRA") {
        if (vm.userLoras.isEmpty()) {
            Text(
                "还没有导入 LoRA。需与当前模型同一家族训练，否则效果不对。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        vm.userLoras.forEach { f ->
            val strength = vm.loraOn[f.name]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(strength != null, { on -> if (on) vm.loraOn[f.name] = 1f else vm.loraOn.remove(f.name) })
                Text(f.name.removeSuffix(".safetensors"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { vm.deleteLora(f) }) { Icon(Icons.Outlined.Delete, "删除") }
            }
            if (strength != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(strength, { vm.loraOn[f.name] = (it * 20).roundToInt() / 20f }, Modifier.weight(1f), valueRange = 0f..2f)
                    Text("%.2f".format(strength), Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        FilledTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("导入 LoRA（.safetensors）") }
    }
}
