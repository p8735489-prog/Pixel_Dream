package io.inkrealm.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.core.UpscalerCatalog
import io.inkrealm.app.core.aspectRatiosFor
import io.inkrealm.app.core.aspectSize
import io.inkrealm.app.core.formatBytes
import kotlin.math.roundToInt

/** 工具页：局部重绘、扩图、超分、高清修复、变体种子、宽高比。 */
@Composable
fun ToolsPanel(vm: MainViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InpaintCard(vm)
        OutpaintCard(vm)
        UpscaleCard(vm)
        ToolCard("高清修复") {
            Text(
                "把大图切成引擎支持的块分别重画再拼回去，能在不换模型的情况下放大并补细节。" +
                    "需要先有一张图，且不能和局部重绘同时用。",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("启用", Modifier.weight(1f))
                Switch(vm.ultrafix, { vm.ultrafix = it }, enabled = vm.image != null && !vm.busy)
            }
        }
        ToolCard("变体种子") {
            Text("同一个提示词换一批“像但不一样”的图：主种子定基调，变体种子按强度混入。", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                vm.subseedText,
                { text -> vm.subseedText = text.filter(Char::isDigit).take(10) },
                Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("变体种子，留空不用") },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Text("强度 ${(vm.subseedStrength * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(vm.subseedStrength, { vm.subseedStrength = it }, valueRange = 0f..1f)
        }
        val type = vm.model?.type
        val ratios = type?.let { aspectRatiosFor(it) }.orEmpty()
        if (ratios.isNotEmpty()) {
            ToolCard("宽高比") {
                Text("SDXL / Anima 的图固定在 1024 画布上渲染，非 1:1 时引擎会重绘中间一块再裁掉。", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ratios.forEach { (label, value) ->
                        FilterChip(vm.aspectRatio == value, { vm.aspectRatio = value }, label = { Text(label) })
                    }
                }
                val (w, h) = aspectSize(vm.aspectRatio)
                Text("实际输出 $w × $h", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InpaintCard(vm: MainViewModel) {
    ToolCard("局部重绘") {
        Text(
            "打开后在画布上拖动就是涂遮罩，白色区域会被重画。" +
                "必须同时打开“图生图”；Inpaint 专用模型能看到洞里的内容，效果最好。",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("在画布上涂遮罩", Modifier.weight(1f))
            Switch(vm.maskMode, { vm.maskMode = it }, enabled = vm.image != null && !vm.busy)
        }
        if (vm.maskMode) {
            Text("笔刷 ${vm.brushSize.roundToInt()}", style = MaterialTheme.typography.bodySmall)
            Slider(vm.brushSize, { vm.brushSize = it }, valueRange = 6f..96f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("橡皮擦", Modifier.weight(1f))
                Switch(vm.eraser, { vm.eraser = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::invertMask) { Text("反选") }
                OutlinedButton(onClick = vm::clearMask) { Text("清空遮罩") }
            }
        }
    }
}

@Composable
private fun OutpaintCard(vm: MainViewModel) {
    var left by remember { mutableStateOf(64) }
    var top by remember { mutableStateOf(0) }
    var right by remember { mutableStateOf(64) }
    var bottom by remember { mutableStateOf(0) }
    ToolCard("扩图") {
        Text("给画布四周加边，新加出来的部分整片进遮罩，生成时由模型补全。", style = MaterialTheme.typography.bodySmall)
        EdgeSlider("左", left) { left = it }
        EdgeSlider("右", right) { right = it }
        EdgeSlider("上", top) { top = it }
        EdgeSlider("下", bottom) { bottom = it }
        Button(
            onClick = { vm.outpaint(left, top, right, bottom) },
            enabled = vm.image != null && !vm.busy && left + top + right + bottom > 0,
        ) { Text("应用扩图") }
    }
}

@Composable
private fun EdgeSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label $value", Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
        Slider(
            value.toFloat(), { onChange((it / 8).roundToInt() * 8) },
            valueRange = 0f..512f, modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UpscaleCard(vm: MainViewModel) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importUpscaler(it, vm.displayNameOf(it)) }
    }
    ToolCard("超分") {
        Text("把当前图片放大 4 倍并补细节。超分模型是一个小文件，用完即释放，不占生成用的内存。", style = MaterialTheme.typography.bodySmall)
        if (vm.upscalers.isEmpty()) {
            Text("还没有超分模型，先下载一个。", style = MaterialTheme.typography.bodySmall)
        } else {
            vm.upscalers.forEach { id ->
                val spec = UpscalerCatalog.byId(id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spec?.label ?: id, Modifier.weight(1f))
                    RadioButton(vm.upscalerId == id, { vm.upscalerId = id })
                    TextButton(onClick = { vm.deleteUpscaler(id) }, enabled = !vm.busy) { Text("删除") }
                }
                spec?.about?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        UpscalerCatalog.all.forEach { spec ->
            val build = spec.buildFor(vm.chip)
            val installed = spec.id in vm.upscalers
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(spec.label)
                    Text(
                        if (installed) "已安装" else if (build == null) "本机芯片不支持" else formatBytes(build.bytes),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!installed) {
                    TextButton(
                        onClick = { vm.downloadUpscaler(spec) },
                        enabled = build != null && vm.downloadingId == null,
                    ) { Text(if (vm.downloadingId == spec.id) "下载中…" else "下载") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { importer.launch(arrayOf("*/*")) },
                enabled = vm.downloadingId == null,
            ) { Text("导入 .bin / .pth") }
            Button(
                onClick = { if (vm.upscaling) vm.stopUpscaling() else vm.upscale() },
                enabled = vm.image != null && vm.upscalerId != null && (!vm.busy || vm.upscaling),
            ) { Text(if (vm.upscaling) "停止" else "开始超分") }
        }
    }
}

@Composable
private fun ToolCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}
