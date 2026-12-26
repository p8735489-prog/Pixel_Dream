package io.inkrealm.app.ui

import io.inkrealm.app.engine.DownloadTier

import io.inkrealm.app.i18n.tr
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

const val APP_VERSION = "0.18.0"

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
        RuntimeCard(vm)

        AdvSection(tr("内存模式")) {
            Text(tr("手机内存吃紧时，SDXL 可以分段加载，更稳但更慢。Anima 始终分段。"), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to tr("自动"), "on" to tr("强制省内存"), "off" to tr("不省内存")).forEach { (value, label) ->
                    AppFilterChip(vm.lowRamMode == value, { vm.updateLowRam(value) }, label = { Text(label) }, enabled = !vm.busy)
                }
            }
        }
        RunOnSection(vm)
        AdvSection(tr("生成")) {
            SwitchRow(tr("实时预览"), tr("边画边看中间图，会略慢"), vm.livePreview) { vm.livePreview = it }
            if (vm.livePreview) {
                Text(tr("每 {0} 步刷新一次预览", vm.previewStride), style = MaterialTheme.typography.bodySmall)
                ThemedSlider(vm.previewStride.toFloat(), { vm.updateStride(it.roundToInt()) }, 1f..5f)
            }
            SwitchRow(tr("自动保存到相册"), tr("每张生成完立即存入 Pictures/Pixel Dream"), vm.autoSave, vm::updateAutoSave)
            SwitchRow(tr("生成后释放引擎内存"), tr("省内存，但下次生成要重新加载模型"), vm.unloadAfter, vm::updateUnload)
        }
        AdvSection(tr("网络")) {
            SwitchRow(tr("使用 hf-mirror.com 镜像"), tr("国内下载模型更快"), vm.mirror, vm::updateMirror)
            Text(tr("下载线程（所有下载统一使用，下次下载生效）"), style = MaterialTheme.typography.bodyMedium)
            DownloadTier.entries.forEach { tier ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(tier.label), Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
                    tier.options.forEach { n ->
                        AppFilterChip(vm.downloadThreads == n, { vm.updateThreads(n) }, label = { Text(tr("{0}线程", n)) }, enabled = tier <= vm.downloadTier)
                    }
                }
            }
            Text(tr("灰色档位本机不开放。线程越多不一定越快，服务器可能限流。"), style = MaterialTheme.typography.bodySmall)
        }
        AdvSection(tr("存储")) {
            val s = vm.storage
            Text(
                if (s == null) tr("统计中…") else tr("模型 {0} · 历史作品 {1}", formatBytes(s.first), formatBytes(s.second)),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppOutlinedButton(onClick = { confirmClear = true }, enabled = !vm.busy && vm.history.isNotEmpty()) { Text(tr("清空历史")) }
                AppOutlinedButton(onClick = vm::deleteRuntime, enabled = !vm.busy && !vm.runtimeBusy && vm.runtimeMissing == 0L && vm.chip.qualcomm) {
                    Text(tr("删除 NPU 运行库"))
                }
            }
        }
        AdvSection(tr("诊断")) {
            Text(tr("生成失败时，把引擎日志发给开发者能最快定位问题。"), style = MaterialTheme.typography.bodySmall)
            AppOutlinedButton(onClick = { showLog = true }) { Text(tr("查看引擎日志")) }
            val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
                if (uri != null) vm.exportLog(uri)
            }
            AppOutlinedButton(onClick = { exporter.launch("pixeldream-log.txt") }) { Text(tr("导出日志")) }
            AppOutlinedButton(onClick = vm::shareLog) { Text(tr("分享日志")) }
            AppOutlinedButton(onClick = vm::resetParams, enabled = vm.model != null) { Text(tr("恢复当前模型的默认参数")) }
        }
        AdvSection(tr("关于")) {
            Text(
                tr("Pixel Dream {0}\n芯片 {1} · Hexagon v{2} · 内存 {3}\n", APP_VERSION, vm.chip.soc.ifEmpty { tr("未知") }, vm.chip.arch, formatBytes(vm.ramBytes)) +
                    tr("引擎来自 Nightmare Mobile / Local Dream，许可证 CC BY-NC 4.0（禁止商用）"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (showLog) {
        AppAlertDialog(
            onDismissRequest = { showLog = false },
            confirmButton = { AppTextButton(onClick = { showLog = false }) { Text(tr("关闭")) } },
            title = { Text(tr("引擎日志")) },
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
        AppAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("清空历史作品？")) },
            text = { Text(tr("删除后无法恢复。已保存到相册的图片不受影响。")) },
            confirmButton = { AppTextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text(tr("清空")) } },
            dismissButton = { AppTextButton(onClick = { confirmClear = false }) { Text(tr("取消")) } },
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
        ThemedSwitch(value, onChange = onChange)
    }
}

/** DiT 模型的运行方式：自动 / NPU 16 位 / NPU INT8 / CPU；8s Gen 3 / 4 另有 INT8 矩阵单元开关。改动在下次生成时重启引擎生效。 */
@Composable
private fun RunOnSection(vm: MainViewModel) {
    val context = LocalContext.current
    var runOn by remember { mutableStateOf(RunPrefs.runOn(context)) }
    var int8Hmx by remember { mutableStateOf(RunPrefs.int8Hmx(context)) }
    AdvSection(tr("运行方式")) {
        Text(tr("只影响 DiT 类模型（FLUX.2、Z-Image、Krea 2、MOSS、Anima 等）；改动会在下次生成时重新加载引擎。"), style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RunOn.entries.forEach { mode ->
                AppFilterChip(
                    selected = runOn == mode,
                    onClick = { runOn = mode; RunPrefs.setRunOn(context, mode) },
                    label = { Text(tr(mode.label)) },
                    enabled = !vm.busy,
                )
            }
        }
        Text(tr(runOn.hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (Chips.noFp16(vm.chip)) {
            SwitchRow(tr("INT8 矩阵单元"), tr("8s Gen 3 / 8s Gen 4 的 NPU 没有 fp16；关掉会退回更慢的关闭矩阵单元路线"), int8Hmx) {
                int8Hmx = it
                RunPrefs.setInt8Hmx(context, it)
            }
        }
    }
}
