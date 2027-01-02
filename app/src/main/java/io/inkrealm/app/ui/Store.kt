package io.inkrealm.app.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import io.inkrealm.app.i18n.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.Family
import io.inkrealm.app.core.StoreEntry
import io.inkrealm.app.core.filterStore
import io.inkrealm.app.core.unusableReason
import io.inkrealm.app.core.formatBytes
import io.inkrealm.app.core.storeEntries

/** 模型商店：搜索、按家族筛选、只看本机可用、下载进度，顶部显示 NPU 运行库状态。 */
@Composable
fun StorePanel(vm: MainViewModel) {
    if (vm.openStore.tab == 1) { OpenStorePanel(vm); return }
    if (vm.openStore.tab == 2) {
        io.inkrealm.app.agent.ChatStore(androidx.lifecycle.viewmodel.compose.viewModel(), vm) { StoreTabs(vm.openStore) }
        return
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importModel)
    }
    var query by remember { mutableStateOf("") }
    var family by remember { mutableStateOf<Family?>(null) }
    var onlyRunnable by remember { mutableStateOf(true) }
    val entries = remember(vm.chip, vm.ramBytes) { storeEntries(vm.chip, vm.ramBytes) }
    val installed = vm.models.map { it.id }.toSet()
    val shown = filterStore(entries, query, family, onlyRunnable, installed)

    // 行间距由各个 item 自己的 padding 提供
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = LocalBarPadding.current, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { StoreTabs(vm.openStore) }
        item { Box(Modifier.padding(top = 8.dp)) { RuntimeCard(vm) } }
        if (family == null && (query.isBlank() || "trellis 3d".contains(query.trim(), ignoreCase = true))) {
            item { Box(Modifier.padding(top = 8.dp)) { ObjectStoreCard(vm) } }
        }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                placeholder = { Text(tr("搜索模型")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            )
        }
        item {
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppFilterChip(family == null, { family = null }, label = { Text(tr("全部")) })
                Family.entries.forEach { f ->
                    AppFilterChip(family == f, { family = if (family == f) null else f }, label = { Text(tr(f.label)) })
                }
            }
        }
        item {
            Row(
                Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(onlyRunnable, role = Role.Switch) { onlyRunnable = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("仅显示兼容模型"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                ThemedSwitch(onlyRunnable) { onlyRunnable = it }
            }
            var fromApps by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppTonalButton(
                    onClick = { importer.launch(arrayOf("*/*")) },
                    enabled = vm.downloadingId == null && vm.pendingImport == null,
                ) { Text(vm.importNote ?: tr("导入模型")) }
                AppOutlinedButton(onClick = { fromApps = true }, enabled = vm.downloadingId == null) { Text(tr("从其他应用导入")) }
            }
            if (fromApps) ImportFromApps(vm) { fromApps = false }
            Text(
                tr("支持 safetensors、GGUF 和 zip，自动识别模型类型"), Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (vm.models.isNotEmpty() && query.isEmpty() && family == null) {
            item { GroupHeader(tr("已安装（{0}）", vm.models.size)) }
            // 每个模型一张 ElevatedCard；当前使用的用 secondaryContainer（Local Dream 的"选中"配色）
            items(vm.models, key = { "i-" + it.id }) { m ->
                val current = vm.model?.id == m.id
                ModelCard(Modifier.animateItem().padding(bottom = 10.dp), selected = current) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Text(m.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (current) tr("当前使用 · {0}", m.type.flag) else m.type.flag,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            var asking by remember { mutableStateOf(false) }
                            ConfirmDelete(m.label.takeIf { asking }, { asking = false }) { vm.delete(m) }
                            AppTextButton(onClick = { asking = true }, enabled = !vm.busy) { Text(tr("删除"), color = MaterialTheme.colorScheme.error) }
                            if (!current) AppTonalButton(onClick = { vm.select(m) }, enabled = !vm.busy) { Text(tr("使用")) }
                        }
                    }
                }
            }
        }
        item { GroupHeader(tr("可下载（{0}）", shown.size)) }
        itemsIndexed(shown, key = { _, e -> "s-" + e.id }) { i, entry ->
            Box(Modifier.animateItem().padding(bottom = 10.dp)) { StoreRow(vm, entry) }
        }
        if (shown.isEmpty()) item {
            Text(
                tr("没有符合条件的模型，可关闭“仅显示兼容模型”后重试。"), Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    vm.pendingImport?.let { ImportDialog(vm, it) }
}

@Composable
private fun ImportDialog(vm: MainViewModel, staged: io.inkrealm.app.engine.StagedImport) {
    val family = staged.family
    AppAlertDialog(
        onDismissRequest = vm::cancelImport,
        title = { Text(if (family == null) tr("未能识别家族，请选择") else tr("识别为 {0}", family.label)) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                if (family == null) DitFamily.entries.forEach { f ->
                    AppTextButton(onClick = { vm.chooseImportFamily(f) }, modifier = Modifier.fillMaxWidth()) { Text(tr(f.label), Modifier.fillMaxWidth()) }
                } else Text(tr("权重精度为 {0}。转换为 Q8 体积约减半、占用内存更少；保持原精度画质更接近原模型。", staged.precision.orEmpty()))
            }
        },
        confirmButton = {
            if (family != null) AppTextButton(onClick = { vm.confirmImport(true) }) { Text(tr("转换为 Q8")) }
        },
        dismissButton = {
            Row {
                AppTextButton(onClick = vm::cancelImport) { Text(tr("取消")) }
                if (family != null) AppTextButton(onClick = { vm.confirmImport(false) }) { Text(tr("保持 {0}", staged.precision.orEmpty())) }
            }
        },
    )
}

@Composable
private fun StoreRow(vm: MainViewModel, e: StoreEntry) {
    val active = vm.downloadingId == e.id
    ModelCard(Modifier, selected = false) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.label, style = MaterialTheme.typography.titleMedium)
                    val tags = buildList {
                        add(e.family.label)
                        add(formatBytes(e.bytes))
                        if (e.needsNpu) add(tr("需 NPU 运行库"))
                        if (!e.runnable) add(
                            DitCatalog.byId(e.id)?.unusableReason(vm.chip, vm.ramBytes)?.let { tr(it.first, it.second) } ?: tr("本机不支持"),
                        )
                    }
                    Text(
                        tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        color = if (e.runnable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.width(12.dp))
                if (active) {
                    AppOutlinedButton(onClick = vm::cancelDownload) { Text(tr("暂停")) }
                } else {
                    AppTonalButton(
                        onClick = {
                            if (e.family == Family.DIT || e.family == Family.VIDEO) DitCatalog.byId(e.id)?.let(vm::downloadDit)
                            else Catalog.byId(e.id)?.let(vm::download)
                        },
                        enabled = e.runnable && vm.downloadingId == null,
                    ) { Text(if (vm.downloadingId == null && vm.hasPartial(e.id)) tr("继续下载") else tr("下载")) }
                }
            }
            if (active) DownloadProgress(vm)
        }
    }
}

/** 官方模型主文件所在的仓库，用来取模型页图片。 */
internal fun repoOf(id: String): String? = DitCatalog.byId(id)?.builds?.firstOrNull()?.files?.firstOrNull()?.url
    ?.removePrefix("https://huggingface.co/")?.substringBefore("/resolve/")

/** 下载进度条：百分比、已下载/总大小、实时速度，多文件时显示第几个。 */
@Composable
private fun DownloadProgress(vm: MainViewModel) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        SmoothLinearWavyProgressIndicator(vm.downloadProgress, Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${(vm.downloadProgress * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                buildString {
                    append(formatBytes(vm.downloadBytes))
                    if (vm.downloadTotal > 0) append(" / ${formatBytes(vm.downloadTotal)}")
                    if (vm.downloadSpeed > 0) append(" · ${formatBytes(vm.downloadSpeed)}/s")
                    if (vm.downloadFileCount > 1) append(tr(" · 文件 {0}/{1}", vm.downloadFileIndex + 1, vm.downloadFileCount))
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 告诉用户这台手机要不要高通 NPU 文件、缺多少、能不能提前下载。需要用户动手时用 primaryContainer 强调。 */
@Composable
fun RuntimeCard(vm: MainViewModel) {
    val chip = vm.chip
    val needsAction = chip.qualcomm && vm.runtimeMissing != 0L
    val container = if (needsAction) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val onContainer = if (needsAction) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    GlassCard(Modifier.fillMaxWidth(), color = container, contentColor = onContainer    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("高通 NPU 运行库"), style = MaterialTheme.typography.titleMedium)
            val soc = chip.soc.ifEmpty { tr("未知") }
            when {
                !chip.qualcomm -> Text(
                    tr("本机芯片 {0} 非骁龙平台，不支持 NPU 模型，无需下载此运行库。CPU/GPU（MNN）格式模型可直接使用。", soc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                vm.runtimeMissing == 0L -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("已就绪：{0} · Hexagon v{1}，共 {2}。", soc, chip.arch, formatBytes(vm.runtimeNeeded)), style = MaterialTheme.typography.bodyMedium)
                }
                else -> {
                    Text(
                        tr("NPU 模型依赖此运行库，尚缺 {0}（{1} · Hexagon v{2}，仅下载本机对应版本）。", formatBytes(vm.runtimeMissing), soc, chip.arch) +
                            tr("下载一次后可离线使用。DiT 模型另需约 23 MB 的 DiT 引擎，首次使用时自动下载。"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (vm.runtimeBusy) {
                        SmoothLinearWavyProgressIndicator(vm.runtimeProgress, Modifier.fillMaxWidth())
                        ThemedButton(tr("暂停"), vm::cancelRuntime, primary = false)
                    } else {
                        ThemedButton(tr("现在下载"), vm::downloadRuntime, enabled = !vm.busy)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(text: String) {
    Text(
        text, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
}

/** 模型卡片：ElevatedCard + large 圆角（Local Dream 模型列表同款）；选中时用 secondaryContainer。 */
@Composable
private fun ModelCard(modifier: Modifier, selected: Boolean, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    GlassCard(
        modifier.fillMaxWidth(),
        color = if (selected) c.secondaryContainer else c.surfaceContainer,
        contentColor = if (selected) c.onSecondaryContainer else c.onSurface,
    ) { content() }
}
