package io.inkrealm.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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

/** 参考图里的设置卡片：实心深色、圆角 18、无描边。 */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun Picker(current: String, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            Modifier.fillMaxWidth().clickable { open = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(current, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Section("模型") {
            Picker(vm.model?.label ?: "还没有模型", vm.models.map { m -> m.label to { vm.select(m) } })
        }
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
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        val type = vm.model?.type
        if (type == EngineType.SD15_CPU || type == EngineType.SDXL_MNN) {
            Section("运行设备") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("使用 GPU（OpenCL）", Modifier.weight(1f))
                    Switch(vm.useGpu, { vm.useGpu = it })
                }
            }
        }
    }
}

@Composable
private fun HistoryPanel(vm: MainViewModel) {
    if (vm.history.isEmpty()) {
        Text("还没有作品，去生成第一张吧 🎨", Modifier.padding(16.dp))
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(100.dp), Modifier.fillMaxSize().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(vm.history, key = { it.name }) { file -> Thumbnail(file) { vm.openHistory(file) } }
    }
}

/** 缩略图在后台解码并缩小，避免列表卡顿。 */
@Composable
private fun Thumbnail(file: File, onClick: () -> Unit) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
        }
    }
    Box(Modifier.aspectRatio(1f).clickable(onClick = onClick)) {
        bitmap?.let { Image(it.asImageBitmap(), "历史作品", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
