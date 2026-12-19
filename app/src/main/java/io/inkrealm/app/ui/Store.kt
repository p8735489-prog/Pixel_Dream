package io.inkrealm.app.ui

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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.Family
import io.inkrealm.app.core.StoreEntry
import io.inkrealm.app.core.filterStore
import io.inkrealm.app.core.formatBytes
import io.inkrealm.app.core.storeEntries

/** 模型商店：搜索、按家族筛选、只看本机可用、下载进度，顶部显示 NPU 运行库状态。 */
@Composable
fun StorePanel(vm: MainViewModel) {
    var pendingFamily by remember { mutableStateOf<DitFamily?>(null) }
    var pickingDit by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importModel)
    }
    val ditImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val family = pendingFamily
        if (uri != null && family != null) vm.importDit(uri, family)
        pendingFamily = null
    }
    var query by remember { mutableStateOf("") }
    var family by remember { mutableStateOf<Family?>(null) }
    var onlyRunnable by remember { mutableStateOf(true) }
    val entries = remember(vm.chip, vm.ramBytes) { storeEntries(vm.chip, vm.ramBytes) }
    val installed = vm.models.map { it.id }.toSet()
    val shown = filterStore(entries, query, family, onlyRunnable, installed)

    // 列表行之间只隔 2dp（分段列表）；分组之间的留白由各个 item 自己的 padding 提供
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Box(Modifier.padding(top = 8.dp)) { RuntimeCard(vm) } }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                placeholder = { Text("搜索模型") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            )
        }
        item {
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(family == null, { family = null }, label = { Text("全部") })
                Family.entries.forEach { f ->
                    FilterChip(family == f, { family = if (family == f) null else f }, label = { Text(f.label) })
                }
            }
        }
        item {
            Row(
                Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(onlyRunnable, role = Role.Switch) { onlyRunnable = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("只看本机能跑的", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(onlyRunnable, null)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { importer.launch(arrayOf("application/zip")) },
                    enabled = vm.downloadingId == null,
                ) { Text(if (vm.downloadingId == "import") "正在导入…" else "导入本地 zip") }
                OutlinedButton(
                    onClick = { pickingDit = true },
                    enabled = vm.downloadingId == null,
                ) { Text("导入 DiT") }
            }
        }
        if (vm.models.isNotEmpty() && query.isEmpty() && family == null) {
            item { GroupHeader("已安装（${vm.models.size}）") }
            // 分段列表（Expressive）：行与行只隔 2dp，外侧圆角大、相邻处圆角小
            itemsIndexed(vm.models, key = { _, m -> "i-" + m.id }) { i, m ->
                val current = vm.model?.id == m.id
                ListItem(
                    modifier = Modifier.animateItem().enterRise()
                        .clip(segmentedShape(i, vm.models.size)),
                    colors = if (current) ListItemDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        headlineColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        supportingColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) else ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    headlineContent = { Text(m.label, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = { Text(if (current) "当前使用 · ${m.type.flag}" else m.type.flag) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!current) FilledTonalButton(onClick = { vm.select(m) }, enabled = !vm.busy) { Text("使用") }
                            TextButton(
                                onClick = { vm.delete(m) }, enabled = !vm.busy,
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) { Text("删除") }
                        }
                    },
                )
            }
        }
        item { GroupHeader("可下载（${shown.size}）") }
        itemsIndexed(shown, key = { _, e -> "s-" + e.id }) { i, entry ->
            Box(Modifier.animateItem().softEnter(i)) { StoreRow(vm, entry, segmentedShape(i, shown.size)) }
        }
        if (shown.isEmpty()) item {
            Text(
                "没有符合条件的模型。试试关掉“只看本机能跑的”。", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (pickingDit) {
        AlertDialog(
            onDismissRequest = { pickingDit = false },
            title = { Text("这个 DiT 模型属于哪个家族？") },
            text = {
                Column {
                    Text(
                        "包里要有 dit.gguf（或 dit.safetensors）、llm.gguf、tokenizer.json，多数还要 vae.safetensors。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    DitFamily.entries.forEach { f ->
                        TextButton(
                            onClick = {
                                pickingDit = false
                                pendingFamily = f
                                ditImporter.launch(arrayOf("application/zip"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(f.label, Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickingDit = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StoreRow(vm: MainViewModel, e: StoreEntry, shape: Shape) {
    val active = vm.downloadingId == e.id
    ListItem(
        modifier = Modifier.clip(shape),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        headlineContent = { Text(e.label, style = MaterialTheme.typography.titleMedium) },
        supportingContent = {
            Column {
                val tags = buildList {
                    add(e.family.label)
                    add(formatBytes(e.bytes))
                    if (e.needsNpu) add("需 NPU 运行库")
                    if (!e.runnable) add("本机不支持")
                }
                Text(
                    tags.joinToString(" · "),
                    color = if (e.runnable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                if (active) DownloadProgress(vm)
            }
        },
        trailingContent = {
            if (active) {
                OutlinedButton(onClick = vm::cancelDownload) { Text("暂停") }
            } else {
                FilledTonalButton(
                    onClick = {
                        if (e.family == Family.DIT || e.family == Family.VIDEO) DitCatalog.byId(e.id)?.let(vm::downloadDit)
                        else Catalog.byId(e.id)?.let(vm::download)
                    },
                    enabled = e.runnable && vm.downloadingId == null,
                ) { Text("下载") }
            }
        },
    )
}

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
                    if (vm.downloadFileCount > 1) append(" · 文件 ${vm.downloadFileIndex + 1}/${vm.downloadFileCount}")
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
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("高通 NPU 运行库", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val soc = chip.soc.ifEmpty { "未知" }
            when {
                !chip.qualcomm -> Text(
                    "本机芯片 $soc 不是骁龙，NPU 模型用不了，也不需要这些文件。CPU/GPU（MNN）格式的模型可以直接用。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                vm.runtimeMissing == 0L -> Text(
                    "已就绪 ✅ $soc · Hexagon v${chip.arch}，共 ${formatBytes(vm.runtimeNeeded)}。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> {
                    Text(
                        "NPU 模型必须先有这套文件，还缺 ${formatBytes(vm.runtimeMissing)}（$soc · Hexagon v${chip.arch}，只下本机对应版本）。" +
                            "下载一次后可离线使用。DiT 模型另需约 23 MB 的 DiT 引擎，首次使用时自动下载。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (vm.runtimeBusy) {
                        SmoothLinearWavyProgressIndicator(vm.runtimeProgress, Modifier.fillMaxWidth())
                        OutlinedButton(onClick = vm::cancelRuntime) { Text("暂停") }
                    } else {
                        Button(onClick = vm::downloadRuntime, enabled = !vm.busy) { Text("现在下载") }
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

/** Expressive 分段列表：整组两端用 large(16) 圆角，相邻处用 extraSmall(4) 圆角，行距靠外层 2dp 呈现。 */
@Composable
private fun segmentedShape(index: Int, count: Int): Shape {
    val big = MaterialTheme.shapes.large.topStart   // 取 16dp 的角
    val small = MaterialTheme.shapes.extraSmall.topStart
    return when {
        count <= 1 -> MaterialTheme.shapes.large
        index == 0 -> RoundedCornerShape(topStart = big, topEnd = big, bottomStart = small, bottomEnd = small)
        index == count - 1 -> RoundedCornerShape(topStart = small, topEnd = small, bottomStart = big, bottomEnd = big)
        else -> MaterialTheme.shapes.extraSmall
    }
}
