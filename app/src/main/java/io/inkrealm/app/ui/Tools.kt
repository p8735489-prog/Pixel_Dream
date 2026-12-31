package io.inkrealm.app.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import io.inkrealm.app.i18n.tr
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InpaintCard(vm)
        OutpaintCard(vm)
        UpscaleCard(vm)
        ToolCard(tr("高清修复")) {
            Text(
                tr("将大图分块重绘后拼接，可在不更换模型的情况下放大并补充细节。") +
                    tr("需要先有一张图，且不能和局部重绘同时用。"),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("启用"), Modifier.weight(1f))
                ThemedSwitch(vm.ultrafix, vm.image != null && !vm.busy) { vm.ultrafix = it }
            }
        }
        ToolCard(tr("变体种子")) {
            Text(tr("在相同提示词下生成相近变体：主种子决定基调，变体种子按强度混合。"), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                vm.subseedText,
                { text -> vm.subseedText = text.filter(Char::isDigit).take(10) },
                Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(tr("变体种子，留空不用")) },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Text(tr("强度 {0}%", (vm.subseedStrength * 100).roundToInt()), style = MaterialTheme.typography.bodySmall)
            ThemedSlider(vm.subseedStrength, { vm.subseedStrength = it }, 0f..1f)
        }
        val type = vm.model?.type
        val ratios = type?.let { aspectRatiosFor(it) }.orEmpty()
        if (ratios.isNotEmpty()) {
            ToolCard(tr("宽高比")) {
                Text(tr("SDXL / Anima 的图固定在 1024 画布上渲染，非 1:1 时引擎会重绘中间一块再裁掉。"), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ratios.forEach { (label, value) ->
                        AppFilterChip(vm.aspectRatio == value, { vm.aspectRatio = value }, label = { Text(label) })
                    }
                }
                val (w, h) = aspectSize(vm.aspectRatio)
                Text(tr("实际输出 {0} × {1}", w, h), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InpaintCard(vm: MainViewModel) {
    ToolCard(tr("局部重绘")) {
        Text(tr("在图片上涂抹需要重绘的区域。需支持图生图的模型。"), style = MaterialTheme.typography.bodySmall)
        AppButton(onClick = vm::openMaskEditor, enabled = vm.image != null && !vm.busy) { Text(tr("开始涂抹")) }
    }
}

@Composable
private fun OutpaintCard(vm: MainViewModel) {
    var left by remember { mutableStateOf(64) }
    var top by remember { mutableStateOf(0) }
    var right by remember { mutableStateOf(64) }
    var bottom by remember { mutableStateOf(0) }
    ToolCard(tr("扩图")) {
        Text(tr("扩展画布边缘，新增区域计入遮罩，由模型补全。"), style = MaterialTheme.typography.bodySmall)
        EdgeSlider(tr("左"), left) { left = it }
        EdgeSlider(tr("右"), right) { right = it }
        EdgeSlider(tr("上"), top) { top = it }
        EdgeSlider(tr("下"), bottom) { bottom = it }
        AppButton(
            onClick = { vm.outpaint(left, top, right, bottom) },
            enabled = vm.image != null && !vm.busy && left + top + right + bottom > 0,
        ) { Text(tr("应用扩图")) }
    }
}

@Composable
private fun EdgeSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label $value", Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
        ThemedSlider(
            value.toFloat(), { onChange((it / 8).roundToInt() * 8) },
            range = 0f..512f, modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UpscaleCard(vm: MainViewModel) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importUpscaler(it, vm.displayNameOf(it)) }
    }
    ToolCard(tr("超分")) {
        Text(tr("将当前图片放大 4 倍并增强细节。超分模型体积较小，使用后立即释放。"), style = MaterialTheme.typography.bodySmall)
        if (vm.upscalers.isEmpty()) {
            Text(tr("暂无超分模型，请先下载。"), style = MaterialTheme.typography.bodySmall)
        } else {
            vm.upscalers.forEach { id ->
                val spec = UpscalerCatalog.byId(id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spec?.label ?: id, Modifier.weight(1f))
                    RadioButton(vm.upscalerId == id, { vm.upscalerId = id })
                    var asking by remember { mutableStateOf(false) }
                    ConfirmDelete((spec?.label ?: id).takeIf { asking }, { asking = false }) { vm.deleteUpscaler(id) }
                    AppTextButton(onClick = { asking = true }, enabled = !vm.busy) { Text(tr("删除")) }
                }
                spec?.about?.let { Text(tr(it), style = MaterialTheme.typography.bodySmall) }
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
                        if (installed) tr("已安装") else if (build == null) tr("本机芯片不支持") else formatBytes(build.bytes),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!installed) {
                    AppTextButton(
                        onClick = { vm.downloadUpscaler(spec) },
                        enabled = build != null && vm.downloadingId == null,
                    ) { Text(if (vm.downloadingId == spec.id) tr("下载中…") else tr("下载")) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(
                onClick = { importer.launch(arrayOf("*/*")) },
                enabled = vm.downloadingId == null,
            ) { Text(tr("导入 .bin / .pth")) }
            AppButton(
                onClick = { if (vm.upscaling) vm.stopUpscaling() else vm.upscale() },
                enabled = vm.image != null && vm.upscalerId != null && (!vm.busy || vm.upscaling),
            ) { Text(if (vm.upscaling) tr("停止") else tr("开始超分")) }
        }
    }
}

/** 与设置页共用同一种卡片（surfaceContainer、large 圆角、titleMedium 标题），整个应用的卡片层级保持一致。 */
@Composable
private fun ToolCard(title: String, content: @Composable ColumnScope.() -> Unit) = Section(title, content)
