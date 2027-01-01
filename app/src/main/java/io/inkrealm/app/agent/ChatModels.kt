package io.inkrealm.app.agent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun describe(name: String, bytes: Long, vision: Boolean): String {
    val quant = LlmModels.quant(name)
    return listOfNotNull(
        LlmModels.params(name), quant, "%.1f GB".format(bytes / 1e9), if (vision) tr("视觉") else null,
        if (LlmModels.npuFriendly(quant)) tr("适合 NPU") else null,
    ).joinToString(" · ")
}

/** 模型列表里的“对话模型”一层。 */
@Composable
fun ChatModelSection(agent: AgentViewModel, onPicked: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(agent::import) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("对话模型"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        FilledTonalIconButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, tr("添加")) }
    }
    @Composable
    fun Item(name: String, detail: String, current: Boolean, pick: () -> Unit, delete: () -> Unit) {
        Surface(
            onClick = { pick(); agent.show(true); onPicked() }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            shape = MaterialTheme.shapes.large,
            color = (if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                .copy(alpha = if (uiStyle() == UiStyle.GLASS) 0.45f else 1f),
        ) {
            Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Text(detail, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { removing = name to delete }) { Icon(Icons.Outlined.Delete, tr("删除")) }
            }
        }
    }
    agent.models.forEach { m ->
        Item(m.name, describe(m.name, m.file.length(), m.vision), !agent.useApi && agent.local?.name == m.name, { agent.choose(m.name) }) { agent.delete(m) }
    }
    agent.apis.forEach { a ->
        Item(a.model, "API · " + a.base + if (a.vision) " · " + tr("视觉") else "", agent.useApi && agent.api?.id == a.id, { agent.chooseApi(a.id) }) { agent.deleteApi(a.id) }
    }
    if (agent.models.isEmpty() && agent.apis.isEmpty()) Text(tr("点加号添加 API 或 GGUF 模型，也可在商店下载"), style = MaterialTheme.typography.bodySmall)
    ConfirmDelete(removing?.first, { removing = null }) { removing?.second?.invoke(); removing = null }

    if (adding) {
        var base by remember { mutableStateOf("") }
        var key by remember { mutableStateOf("") }
        var model by remember { mutableStateOf("") }
        var vision by remember { mutableStateOf(false) }
        AppAlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(tr("添加对话模型")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTonalButton(onClick = { importer.launch(arrayOf("*/*")); adding = false }) { Text(tr("导入 GGUF 文件")) }
                    HorizontalDivider()
                    OutlinedTextField(base, { base = it }, Modifier.fillMaxWidth(), label = { Text(tr("API 地址")) }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true)
                    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text(tr("模型名称")) }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("支持图片"), Modifier.weight(1f))
                        ThemedSwitch(vision) { vision = it }
                    }
                }
            },
            confirmButton = {
                AppTextButton(enabled = base.isNotBlank() && model.isNotBlank(), onClick = { agent.addApi(base, key, model, vision); adding = false }) { Text(tr("添加")) }
            },
            dismissButton = { AppTextButton(onClick = { adding = false }) { Text(tr("取消")) } },
        )
    }
}

/** 商店里的对话模型页：推荐、社区搜索、标注与镜像选择。 */
@Composable
fun ChatStore(agent: AgentViewModel, vm: MainViewModel, header: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf(LlmModels.RECOMMENDED) }
    var open by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<GgufFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun load(block: () -> Unit) {
        loading = true
        problem = null
        scope.launch {
            try { withContext(Dispatchers.IO) { block() } } catch (e: Exception) { problem = e.message } finally { loading = false }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        header()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppFilterChip(!vm.mirror, { vm.updateMirror(false) }, label = { Text("huggingface.co") })
            AppFilterChip(vm.mirror, { vm.updateMirror(true) }, label = { Text("hf-mirror.com") })
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            placeholder = { Text(tr("搜索社区模型")) },
            trailingIcon = {
                IconButton(onClick = { open = null; load { repos = if (query.isBlank()) LlmModels.RECOMMENDED else LlmModels.search(query) } }) { Icon(Icons.Outlined.Search, tr("搜索")) }
            },
        )
        agent.downloading?.let {
            Text(it, style = MaterialTheme.typography.labelLarge)
            SmoothLinearWavyProgressIndicator(agent.progress, Modifier.fillMaxWidth())
            AppTextButton(onClick = agent::cancelDownload) { Text(tr("暂停")) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        (problem ?: agent.error)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        repos.forEach { repo ->
            ThemedCard(Modifier.fillMaxWidth()) {
                Column {
                    Column(
                        Modifier.fillMaxWidth().clickable {
                            if (open == repo) open = null else { open = repo; files = emptyList(); load { files = LlmModels.files(repo) } }
                        },
                    ) {
                        Text(repo.substringAfter('/').removeSuffix("-GGUF"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOfNotNull(
                                repo.substringBefore('/'), if (repo in LlmModels.RECOMMENDED) tr("推荐") else null,
                                if (Regex("(?i)(vl|vision|gemma-3|llava)").containsMatchIn(repo)) tr("视觉") else null,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (open == repo) files.forEach { f ->
                        val name = f.path.substringAfterLast('/')
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                Text(describe(name, f.bytes, f.mmproj != null), style = MaterialTheme.typography.labelSmall)
                            }
                            if (agent.models.any { it.name == name.removeSuffix(".gguf") }) Text(tr("已安装"))
                            else AppTonalButton(onClick = { agent.download(f) }, enabled = agent.downloading == null) { Text(tr("下载")) }
                        }
                    }
                }
            }
        }
    }
}
