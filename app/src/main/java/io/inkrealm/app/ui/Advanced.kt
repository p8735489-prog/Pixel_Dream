package io.inkrealm.app.ui

import io.inkrealm.app.core.INT8_FAMILIES
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.DitCatalog
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Extension
import io.inkrealm.app.engine.ShizukuAccess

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
import io.inkrealm.app.core.KEEP_RUNNERS_RAM
import io.inkrealm.app.core.RunOn
import io.inkrealm.app.core.formatBytes
import io.inkrealm.app.engine.RunPrefs
import io.inkrealm.app.engine.SpeedMode
import kotlin.math.roundToInt

const val APP_VERSION = "0.66.0"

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
            Text(tr("内存不足时，SDXL 可分段加载，稳定性更高但速度较慢。Anima 固定分段加载。"), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to tr("自动"), "on" to tr("分段加载"), "off" to tr("常规加载")).forEach { (value, label) ->
                    AppFilterChip(vm.lowRamMode == value, { vm.updateLowRam(value) }, label = { Text(label) }, enabled = !vm.busy)
                }
            }
        }
        AdvSection(tr("生成")) {
            SwitchRow(tr("实时预览"), tr("生成过程中显示中间结果，速度略有下降"), vm.livePreview) { vm.livePreview = it }
            if (vm.livePreview) {
                Text(tr("每 {0} 步刷新一次预览", vm.previewStride), style = MaterialTheme.typography.bodySmall)
                ThemedSlider(vm.previewStride.toFloat(), { vm.updateStride(it.roundToInt()) }, 1f..5f)
            }
            SwitchRow(tr("自动保存到相册"), tr("每张生成完立即存入 Pictures/Pixel Dream"), vm.autoSave, vm::updateAutoSave)
            SwitchRow(tr("生成后释放引擎内存"), tr("节省内存，下次生成时需重新加载模型"), vm.unloadAfter, vm::updateUnload)
        }
        AdvSection(tr("启动")) {
            SwitchRow(tr("模型预热"), tr("打开应用或切换模型时提前加载，第一张图更快；会多占内存。需 12 GB 级手机。"), vm.warmStart, vm::updateWarmStart)
        }
        AdvSection(tr("内容过滤")) {
            SwitchRow(tr("过滤成人内容"), tr("在本机检测生成结果，命中时不显示、不保存。开启时不显示实时预览。"), vm.contentFilter, vm::updateContentFilter)
        }
        AdvSection(tr("列表")) {
            SwitchRow(tr("显示模型与 LoRA 图片"), tr("关闭后列表恢复为纯文字样式"), vm.showCovers, vm::updateCovers)
        }
        AdvSection(tr("网络")) {
            SwitchRow(tr("使用 hf-mirror.com 镜像"), tr("提升中国大陆地区下载速度"), vm.mirror, vm::updateMirror)
            Text(tr("下载线程（所有下载统一使用，下次下载生效）"), style = MaterialTheme.typography.bodyMedium)
            DownloadTier.entries.forEach { tier ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(tier.label), Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
                    tier.options.forEach { n ->
                        AppFilterChip(vm.downloadThreads == n, { vm.updateThreads(n) }, label = { Text(tr("{0}线程", n)) }, enabled = tier <= vm.downloadTier)
                    }
                }
            }
            Text(tr("灰色档位在本机不可用。线程数过高可能触发服务器限流。"), style = MaterialTheme.typography.bodySmall)
        }
        ShizukuSection()
        ApiSection(vm)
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
            Text(tr("生成失败时，提供引擎日志有助于定位问题。"), style = MaterialTheme.typography.bodySmall)
            AppOutlinedButton(onClick = { showLog = true }) { Text(tr("查看引擎日志")) }
            val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
                if (uri != null) vm.exportLog(uri)
            }
            AppOutlinedButton(onClick = { exporter.launch("pixeldream-log.txt") }) { Text(tr("导出日志")) }
            AppOutlinedButton(onClick = vm::shareLog) { Text(tr("分享日志")) }
            AppOutlinedButton(onClick = vm::resetParams, enabled = vm.model != null) { Text(tr("恢复当前模型的默认参数")) }
        }
        AdvSection(tr("关于")) {
            AboutRow(Icons.Outlined.Info, "Pixel Dream $APP_VERSION")
            vm.update?.let { u -> AppTonalButton(onClick = vm::showUpdate) { Text(tr("待更新 {0}", u.version)) } }
            AboutRow(Icons.Outlined.Person, tr("作者 Shirakawa · 个人开发者"))
            AboutRow(Icons.Outlined.Memory, tr("芯片 {0} · Hexagon v{1} · 内存 {2}", vm.chip.soc.ifEmpty { tr("未知") }, vm.chip.arch, formatBytes(vm.ramBytes)))
            AboutRow(Icons.Outlined.Bolt, tr("引擎基于 Local Dream 推理引擎"))
            AboutRow(Icons.Outlined.Extension, tr("DiT 支持基于 Nightmare"))
            Text(tr("许可证 CC BY-NC 4.0（禁止商用）"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun ShizukuSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ShizukuAccess.granted()) }
    var output by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        val listener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, _ -> granted = ShizukuAccess.granted() }
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(listener)
        onDispose { rikka.shizuku.Shizuku.removeRequestPermissionResultListener(listener) }
    }
    fun run(vararg commands: List<String>) {
        scope.launch {
            val shell = ShizukuAccess.connect(context)
            output = if (shell == null) tr("Shizuku 未连接") else withContext(Dispatchers.IO) {
                commands.joinToString("\n") { shell.run(it.toTypedArray()) }
            }
        }
    }
    val pkg = context.packageName
    AdvSection(tr("Shizuku（ADB 权限）")) {
        Text(tr("用途：读取其他应用私有目录中的模型与 LoRA；将本应用加入后台白名单；开启系统游戏模式。仅在点击对应功能时使用。"), style = MaterialTheme.typography.bodySmall)
        Text(if (granted) tr("已授权") else tr("未授权"), style = MaterialTheme.typography.labelLarge)
        if (!granted) AppTonalButton(onClick = { if (ShizukuAccess.running()) ShizukuAccess.request() else output = tr("请先安装并启动 Shizuku") }) { Text(tr("申请授权")) }
        AppOutlinedButton(
            onClick = { run(listOf("cmd", "deviceidle", "whitelist", "+$pkg"), listOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow")) },
            enabled = granted,
        ) { Text(tr("允许后台常驻")) }
        AppOutlinedButton(onClick = { run(listOf("cmd", "game", "mode", "performance", pkg)) }, enabled = granted) { Text(tr("开启性能模式")) }
        AppTextButton(onClick = { run(listOf("cmd", "game", "mode", "standard", pkg)) }, enabled = granted) { Text(tr("恢复标准模式")) }
        Text(tr("性能模式的实际效果取决于系统厂商的实现。"), style = MaterialTheme.typography.bodySmall)
        if (output.isNotEmpty()) Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

@Composable
private fun ApiSection(vm: MainViewModel) {
    AdvSection(tr("后端接口")) {
        SwitchRow(tr("在局域网上监听"), tr("端口 3737，默认关闭；监听时显示通知"), vm.apiAddress != null, vm::setApi)
        vm.apiAddress?.let { address ->
            SelectionContainer {
                Text("$address\nAuthorization: Bearer ${vm.apiToken}\nGET /v1/status\nGET /v1/models\nPOST /v1/generate", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            Text(tr("请求须携带上述令牌。仅在可信网络中开启。"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AboutRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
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
internal fun RunOnSection(vm: MainViewModel) {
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
        var mode by remember { mutableStateOf(RunPrefs.mode(context)) }
        Text(tr("速度模式"), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedMode.entries.forEach { m ->
                AppFilterChip(mode == m, { mode = m; RunPrefs.setMode(context, m) }, label = { Text(tr(m.label)) }, enabled = !vm.busy)
            }
        }
        Text(
            tr(
                when (mode) {
                    SpeedMode.BALANCED -> "按下面各项设置运行。"
                    SpeedMode.FAST -> "做法：INT8 运算、跳步加速（仅 Anima 与 MOSS）、8 个 CPU 线程。副作用：画面略软、和 16 位略有不同，发热更高。"
                    SpeedMode.TURBO -> "做法：在极速基础上再少跑三成步数。副作用：细节明显减少，适合快速试构图。"
                    SpeedMode.QUALITY -> "做法：用 16 位运算代替 INT8，并停用跳步加速。副作用：出图变慢、发热和耗电增加。模型文件本身的 Q4 / Q8 量化无法补回；8s Gen 3 / 8s Gen 4 没有 fp16，仍会用 INT8。"
                },
            ),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val family = vm.model?.let { DitCatalog.byId(it.id)?.family ?: DitImport.familyOf(it.dir)?.family }
        val affected = family in INT8_FAMILIES && vm.chip.arch in 75..81 && !Chips.noFp16(vm.chip)
        if (mode == SpeedMode.QUALITY && !affected) {
            Text(tr("当前模型或芯片上，画质优先与均衡的运算精度相同。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        var threads by remember { mutableStateOf(RunPrefs.threads(context)) }
        Text(tr("CPU 线程数（文本编码与解码）"), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 4, 6, 8).forEach { n ->
                AppFilterChip(threads == n, { threads = n; RunPrefs.setThreads(context, n) }, label = { Text(if (n == 0) tr("自动") else "$n") }, enabled = !vm.busy)
            }
        }
        var mmap by remember { mutableStateOf(RunPrefs.mmap(context)) }
        SwitchRow(tr("内存映射加载"), tr("实验功能，仅 DiT 模型：权重按需从闪存读取，少占内存，可能变慢。出错请关闭。"), mmap) {
            mmap = it
            RunPrefs.setMmap(context, it)
        }
        var spectrum by remember { mutableStateOf(RunPrefs.spectrum(context)) }
        var keep by remember { mutableStateOf(RunPrefs.keepRunners(context, vm.chip.arch)) }
        SwitchRow(tr("跳步加速"), tr("仅 Anima 与 MOSS，8 步以上生效；出图约快两成，画面略软"), spectrum) {
            spectrum = it
            RunPrefs.setSpectrum(context, it)
        }
        if (vm.ramBytes >= KEEP_RUNNERS_RAM) {
            SwitchRow(tr("模型常驻内存"), tr("仅 Anima：第二张起省去重新加载，多占约 3 GB；出现闪退请关闭"), keep) {
                keep = it
                RunPrefs.setKeepRunners(context, it)
            }
        }
    }
}
