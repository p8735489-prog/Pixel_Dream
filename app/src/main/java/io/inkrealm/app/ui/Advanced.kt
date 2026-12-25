package io.inkrealm.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import io.inkrealm.app.core.Chips
import io.inkrealm.app.core.RunOn
import io.inkrealm.app.core.formatBytes
import io.inkrealm.app.engine.RunPrefs
import kotlin.math.roundToInt

const val APP_VERSION = "0.9.0"

/** 高级设置：内存、预览、保存、运行库、存储、日志。 */
@Composable
fun AdvancedPanel(vm: MainViewModel) {
    var showLog by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshStorage() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppearanceSection()
        RuntimeCard(vm)

        AdvSection("内存模式") {
            Text("手机内存吃紧时，SDXL 可以分段加载，更稳但更慢。Anima 始终分段。", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to "自动", "on" to "强制省内存", "off" to "不省内存").forEach { (value, label) ->
                    FilterChip(vm.lowRamMode == value, { vm.updateLowRam(value) }, label = { Text(label) }, enabled = !vm.busy)
                }
            }
        }
        RunOnSection(vm)
        AdvSection("生成") {
            SwitchRow("实时预览", "边画边看中间图，会略慢", vm.livePreview) { vm.livePreview = it }
            if (vm.livePreview) {
                Text("每 ${vm.previewStride} 步刷新一次预览", style = MaterialTheme.typography.bodySmall)
                Slider(vm.previewStride.toFloat(), { vm.updateStride(it.roundToInt()) }, valueRange = 1f..5f, steps = 3)
            }
            SwitchRow("自动保存到相册", "每张生成完立即存入 Pictures/Pixel Dream", vm.autoSave, vm::updateAutoSave)
            SwitchRow("生成后释放引擎内存", "省内存，但下次生成要重新加载模型", vm.unloadAfter, vm::updateUnload)
        }
        AdvSection("网络") {
            SwitchRow("使用 hf-mirror.com 镜像", "国内下载模型更快", vm.mirror, vm::updateMirror)
        }
        AdvSection("存储") {
            val s = vm.storage
            Text(
                if (s == null) "统计中…" else "模型 ${formatBytes(s.first)} · 历史作品 ${formatBytes(s.second)}",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirmClear = true }, enabled = !vm.busy && vm.history.isNotEmpty()) { Text("清空历史") }
                OutlinedButton(onClick = vm::deleteRuntime, enabled = !vm.busy && !vm.runtimeBusy && vm.runtimeMissing == 0L && vm.chip.qualcomm) {
                    Text("删除 NPU 运行库")
                }
            }
        }
        AdvSection("诊断") {
            Text("生成失败时，把引擎日志发给开发者能最快定位问题。", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { showLog = true }) { Text("查看引擎日志") }
            OutlinedButton(onClick = vm::resetParams, enabled = vm.model != null) { Text("恢复当前模型的默认参数") }
        }
        AdvSection("关于") {
            Text(
                "Pixel Dream $APP_VERSION\n芯片 ${vm.chip.soc.ifEmpty { "未知" }} · Hexagon v${vm.chip.arch} · 内存 ${formatBytes(vm.ramBytes)}\n" +
                    "引擎来自 Nightmare Mobile / Local Dream，许可证 CC BY-NC 4.0（禁止商用）",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (showLog) {
        AlertDialog(
            onDismissRequest = { showLog = false },
            confirmButton = { TextButton(onClick = { showLog = false }) { Text("关闭") } },
            title = { Text("引擎日志") },
            text = {
                SelectionContainer {
                    Text(
                        vm.engineLog(), Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                    )
                }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空历史作品？") },
            text = { Text("删除后无法恢复。已保存到相册的图片不受影响。") },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun AdvSection(title: String, content: @Composable ColumnScope.() -> Unit) = Section(title, content)

@Composable
private fun SwitchRow(title: String, hint: String, value: Boolean, onChange: (Boolean) -> Unit) {
    // 整行可点、读屏作为一个开关朗读；至少 48dp 高
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(value, null)
    }
}

/** 外观：动态取色开关 + 深色模式三选一（跟随系统 / 浅色 / 深色）。 */
@Composable
private fun AppearanceSection() {
    val controller = LocalThemeController.current ?: return
    val state = controller.state
    AdvSection("外观") {
        SwitchRow("动态取色", "跟随壁纸生成配色（Android 12+）", state.dynamicColor) { on ->
            controller.update { it.copy(dynamicColor = on) }
        }
        Text("深色模式", style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.darkMode == mode,
                    onClick = { controller.update { it.copy(darkMode = mode) } },
                    label = { Text(mode.label) },
                )
            }
        }
        Text("字体", style = MaterialTheme.typography.bodyLarge)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var fontError by remember { mutableStateOf(false) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val ok = withContext(Dispatchers.IO) { importFont(context, uri) }
                fontError = !ok
                if (ok) controller.update { it.copy(font = FontChoice.CUSTOM, fontStamp = System.currentTimeMillis()) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FontChoice.entries.filter { it != FontChoice.CUSTOM || hasCustomFont(context) }.forEach { f ->
                FilterChip(
                    selected = state.font == f,
                    onClick = { controller.update { it.copy(font = f) } },
                    label = { Text(f.label) },
                )
            }
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入字体文件（TTF / OTF）") }
        if (fontError) Text("这个文件不是可用的字体", color = MaterialTheme.colorScheme.error)
        Text("图标样式", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconPack.entries.forEach { pack ->
                FilterChip(
                    selected = state.iconPack == pack,
                    onClick = { controller.update { it.copy(iconPack = pack) } },
                    label = { Text(pack.label) },
                    leadingIcon = { pack.Draw(IconKey.DRAW, null, Modifier.size(18.dp)) },
                )
            }
        }
        Text("图标来自 icons-d2：Pixelarticons（MIT）、Solar © 480 Design（CC BY 4.0）、withicons（MIT）", style = MaterialTheme.typography.bodySmall)
    }
}

/** DiT 模型的运行方式：自动 / NPU 16 位 / NPU INT8 / CPU；8s Gen 3 / 4 另有 INT8 矩阵单元开关。改动在下次生成时重启引擎生效。 */
@Composable
private fun RunOnSection(vm: MainViewModel) {
    val context = LocalContext.current
    var runOn by remember { mutableStateOf(RunPrefs.runOn(context)) }
    var int8Hmx by remember { mutableStateOf(RunPrefs.int8Hmx(context)) }
    AdvSection("运行方式") {
        Text("只影响 DiT 类模型（FLUX.2、Z-Image、Krea 2、MOSS、Anima 等）；改动会在下次生成时重新加载引擎。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RunOn.entries.forEach { mode ->
                FilterChip(
                    selected = runOn == mode,
                    onClick = { runOn = mode; RunPrefs.setRunOn(context, mode) },
                    label = { Text(mode.label) },
                    enabled = !vm.busy,
                )
            }
        }
        Text(runOn.hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (Chips.noFp16(vm.chip)) {
            SwitchRow("INT8 矩阵单元", "8s Gen 3 / 8s Gen 4 的 NPU 没有 fp16；关掉会退回更慢的关闭矩阵单元路线", int8Hmx) {
                int8Hmx = it
                RunPrefs.setInt8Hmx(context, it)
            }
        }
    }
}
