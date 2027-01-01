package io.inkrealm.app.agent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AgentScreen(agent: AgentViewModel, vm: MainViewModel, modifier: Modifier = Modifier) {
    var settings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(agent::attach) }
    val c = MaterialTheme.colorScheme
    LaunchedEffect(agent.lines.size) { if (agent.lines.isNotEmpty()) list.animateScrollToItem(agent.lines.lastIndex) }

    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainer.copy(alpha = 0.85f)) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { agent.show(false) }) { Icon(Icons.Outlined.Brush, tr("返回绘画")) }
                Text(agent.title, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = agent::clear) { Icon(Icons.Outlined.DeleteSweep, tr("清空对话")) }
                IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Tune, tr("对话模型")) }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(agent.lines) { line ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (line.user) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(
                        Modifier.widthIn(max = 320.dp).animateContentSize(), shape = MaterialTheme.shapes.large,
                        color = if (line.user) c.primaryContainer else c.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            line.image?.let {
                                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Fit)
                            }
                            if (line.text.isNotEmpty()) SelectionContainer { Text(line.text) }
                        }
                    }
                }
            }
        }
        agent.working?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(Modifier.weight(1f))
                Text(vm.status ?: it, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        (agent.error)?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall, maxLines = 5) }
        agent.attachment?.let {
            Image(it.asImageBitmap(), tr("当前图片"), Modifier.size(64.dp).clip(MaterialTheme.shapes.medium).clickable { agent.attachment = null }, contentScale = ContentScale.Crop)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (agent.vision) IconButton(onClick = { pick.launch("image/*") }) { Icon(Icons.Outlined.Image, tr("添加图片")) }
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(tr("描述画面")) }, maxLines = 4, shape = MaterialTheme.shapes.extraLarge)
            if (agent.working != null) IconButton(onClick = { agent.stop(vm) }) { Icon(Icons.Outlined.Stop, tr("停止")) }
            else IconButton(onClick = { agent.send(input, vm); input = "" }) { Icon(Icons.AutoMirrored.Outlined.Send, tr("发送")) }
        }
    }
    if (settings) AgentSettings(agent) { agent.save(); settings = false }
}

@Composable
private fun Toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, set)
    }
}

@Composable
private fun AgentSettings(agent: AgentViewModel, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf(LlmModels.RECOMMENDED) }
    var files by remember { mutableStateOf<List<GgufFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(agent::import) }

    fun load(block: () -> Unit) {
        loading = true
        scope.launch {
            try { withContext(Dispatchers.IO) { block() } } catch (e: Exception) { agent.error = e.message } finally { loading = false }
        }
    }

    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text(tr("确定")) } },
        title = { Text(tr("对话模型")) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!agent.useApi, { agent.chooseApi(false) }, { Text(tr("本地模型")) })
                    FilterChip(agent.useApi, { agent.chooseApi(true) }, { Text(tr("API 模型")) })
                }
                Toggle(tr("联网搜索"), agent.webSearch) { agent.webSearch = it }
                if (agent.useApi) {
                    OutlinedTextField(agent.apiBase, { agent.apiBase = it }, Modifier.fillMaxWidth(), label = { Text(tr("API 地址")) }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true)
                    OutlinedTextField(agent.apiKey, { agent.apiKey = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(agent.apiModel, { agent.apiModel = it }, Modifier.fillMaxWidth(), label = { Text(tr("模型名称")) }, singleLine = true)
                    Toggle(tr("支持图片"), agent.apiVision) { agent.apiVision = it }
                } else {
                    Toggle(tr("使用 NPU"), agent.npu) { agent.npu = it }
                    agent.models.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(agent.local?.name == m.name, { agent.choose(m.name) })
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.bodyMedium)
                                Text(describe(m.name, m.file.length(), m.vision), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { agent.delete(m) }) { Icon(Icons.Outlined.Delete, tr("删除")) }
                        }
                    }
                    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text(tr("导入 GGUF 文件")) }
                    agent.downloading?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator({ agent.progress }, Modifier.fillMaxWidth())
                        TextButton(onClick = agent::cancelDownload) { Text(tr("暂停")) }
                    }
                    HorizontalDivider()
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(tr("搜索社区模型")) }, singleLine = true,
                        trailingIcon = { IconButton(onClick = { files = emptyList(); load { repos = if (query.isBlank()) LlmModels.RECOMMENDED else LlmModels.search(query) } }) { Icon(Icons.Outlined.Search, tr("搜索")) } })
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (files.isEmpty()) repos.forEach { repo ->
                        Text(repo, Modifier.fillMaxWidth().clickable { load { files = LlmModels.files(repo) } }.padding(vertical = 8.dp))
                    } else {
                        TextButton(onClick = { files = emptyList() }) { Text(tr("返回")) }
                        files.forEach { f ->
                            val name = f.path.substringAfterLast('/')
                            Column(Modifier.fillMaxWidth().clickable(enabled = agent.downloading == null) { agent.download(f) }.padding(vertical = 6.dp)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                Text(describe(name, f.bytes, f.mmproj != null), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                agent.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
    )
}

private fun describe(name: String, bytes: Long, vision: Boolean): String {
    val quant = LlmModels.quant(name)
    return listOfNotNull(
        LlmModels.params(name), quant, "%.1f GB".format(bytes / 1e9), if (vision) tr("视觉") else null,
        if (LlmModels.npuFriendly(quant)) tr("适合 NPU") else null,
    ).joinToString(" · ")
}
