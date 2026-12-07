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
import androidx.compose.ui.draw.clip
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

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Spacer(Modifier.height(4.dp)); RuntimeCard(vm) }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("搜索模型") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            )
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(family == null, { family = null }, label = { Text("全部") })
                Family.entries.forEach { f ->
                    FilterChip(family == f, { family = if (family == f) null else f }, label = { Text(f.label) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("只看本机能跑的", Modifier.weight(1f))
                Switch(onlyRunnable, { onlyRunnable = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { importer.launch(arrayOf("application/zip")) },
                    enabled = vm.downloadingId == null,
                ) { Text(if (vm.downloadingId == "import") "正在导入…" else "导入本地 zip") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { pickingDit = true },
                    enabled = vm.downloadingId == null,
                ) { Text("导入 DiT") }
            }
        }
        if (vm.models.isNotEmpty() && query.isEmpty() && family == null) {
            item { Text("已安装（${vm.models.size}）", style = MaterialTheme.typography.titleSmall) }
            items(vm.models, key = { "i-" + it.id }) { m ->
                ListItem(
                    modifier = Modifier.animateItem().enterRise(),
                    headlineContent = { Text(m.label) },
                    supportingContent = { Text(if (vm.model?.id == m.id) "当前使用 · ${m.type.flag}" else m.type.flag) },
                    trailingContent = {
                        Row {
                            if (vm.model?.id != m.id) TextButton(onClick = { vm.select(m) }, enabled = !vm.busy) { Text("使用") }
                            TextButton(onClick = { vm.delete(m) }, enabled = !vm.busy) { Text("删除") }
                        }
                    },
                )
            }
        }
        item { Text("可下载（${shown.size}）", style = MaterialTheme.typography.titleSmall) }
        itemsIndexed(shown, key = { _, e -> "s-" + e.id }) { i, entry ->
            Box(Modifier.animateItem().softEnter(i)) { StoreRow(vm, entry) }
        }
        if (shown.isEmpty()) item { Text("没有符合条件的模型。试试关掉“只看本机能跑的”。") }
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
private fun StoreRow(vm: MainViewModel, e: StoreEntry) {
    val active = vm.downloadingId == e.id
    ListItem(
        headlineContent = { Text(e.label) },
        supportingContent = {
            Column {
                val tags = buildList {
                    add(e.family.label)
                    add(formatBytes(e.bytes))
                    if (e.needsNpu) add("需 NPU 运行库")
                    if (!e.runnable) add("本机不支持")
                }
                Text(tags.joinToString(" · "))
                if (active) DownloadProgress(vm)
            }
        },
        trailingContent = {
            if (active) {
                TextButton(onClick = vm::cancelDownload) { Text("暂停") }
            } else {
                TextButton(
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
        LinearProgressIndicator(
            progress = { vm.downloadProgress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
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

/** 告诉用户这台手机要不要高通 NPU 文件、缺多少、能不能提前下载。 */
@Composable
fun RuntimeCard(vm: MainViewModel) {
    val chip = vm.chip
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("高通 NPU 运行库", style = MaterialTheme.typography.titleSmall)
            val soc = chip.soc.ifEmpty { "未知" }
            when {
                !chip.qualcomm -> Text(
                    "本机芯片 $soc 不是骁龙，NPU 模型用不了，也不需要这些文件。CPU/GPU（MNN）格式的模型可以直接用。",
                    style = MaterialTheme.typography.bodySmall,
                )
                vm.runtimeMissing == 0L -> Text(
                    "已就绪 ✅ $soc · Hexagon v${chip.arch}，共 ${formatBytes(vm.runtimeNeeded)}。",
                    style = MaterialTheme.typography.bodySmall,
                )
                else -> {
                    Text(
                        "NPU 模型必须先有这套文件，还缺 ${formatBytes(vm.runtimeMissing)}（$soc · Hexagon v${chip.arch}，只下本机对应版本）。" +
                            "下载一次后可离线使用。DiT 模型另需约 23 MB 的 DiT 引擎，首次使用时自动下载。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (vm.runtimeBusy) {
                        LinearProgressIndicator(progress = { vm.runtimeProgress }, Modifier.fillMaxWidth())
                        TextButton(onClick = vm::cancelRuntime) { Text("暂停") }
                    } else {
                        Button(onClick = vm::downloadRuntime, enabled = !vm.busy) { Text("现在下载") }
                    }
                }
            }
        }
    }
}
