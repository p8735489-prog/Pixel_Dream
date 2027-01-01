package io.inkrealm.app.ui

import io.inkrealm.app.core.buildFor
import io.inkrealm.app.core.hiddenForArch
import io.inkrealm.app.core.unusableReason
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.OpenStore
import io.inkrealm.app.core.formatBytes
import io.inkrealm.app.engine.HubApi
import io.inkrealm.app.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 开源商店的界面状态，挂在 ViewModel 上，切换页面后保留。 */
class OpenStoreState {
    var tab by mutableStateOf(0)
    var lora by mutableStateOf(false)
    var query by mutableStateOf("")
    var repos by mutableStateOf<List<HubApi.Repo>?>(null)
    var repo by mutableStateOf<HubApi.Repo?>(null)
    var files by mutableStateOf<List<HubApi.RepoFile>?>(null)
    var image by mutableStateOf<Bitmap?>(null)
    var imageState by mutableStateOf("")
    var loading by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** 正在审核的文件路径。 */
    var reviewing by mutableStateOf<String?>(null)
    var approved by mutableStateOf<Pair<HubApi.RepoFile, OpenStore.Verdict>?>(null)
    var rejected by mutableStateOf<Map<String, String>>(emptyMap())
    private var job: Job? = null

    private fun run(scope: CoroutineScope, block: suspend () -> Unit) {
        job?.cancel()
        reviewing = null
        message = null
        loading = true
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = tr("网络请求失败：{0}", e.message ?: e.javaClass.simpleName)
            }
            loading = false
        }
    }

    fun search(scope: CoroutineScope) {
        close()
        repos = null
        run(scope) {
            val result = HubApi.search(query.trim(), lora)
            repos = result.repos
            result.fallback?.let { message = tr("所选接口搜索失败，以下结果来自 {0}", it) }
        }
    }

    fun open(scope: CoroutineScope, target: HubApi.Repo) {
        close()
        repo = target
        run(scope) {
            val all = HubApi.files(target.id)
            files = all.filter { if (lora) OpenStore.candidateLora(it.path, it.bytes) else OpenStore.candidate(it.path, it.bytes) }
            val url = OpenStore.pageImage(target.id, HubApi.readme(target.id), all.map { it.path })
            if (url == null) {
                imageState = tr("无图片")
            } else {
                imageState = tr("图片加载中")
                image = runCatching { decode(HubApi.bytes(url)) }.getOrNull()
                if (image == null) imageState = tr("图片加载失败")
            }
        }
    }

    fun close() {
        job?.cancel()
        loading = false
        reviewing = null
        repo = null
        files = null
        image = null
        imageState = ""
        approved = null
        rejected = emptyMap()
        message = null
    }

    fun review(scope: CoroutineScope, file: HubApi.RepoFile) {
        val id = repo?.id ?: return
        run(scope) {
            reviewing = file.path
            try {
                approved = file to HubApi.review(id, file)
            } catch (e: OpenStore.Rejected) {
                rejected = rejected + (file.path to tr(e.message ?: ""))
            } finally {
                reviewing = null
            }
        }
    }

    fun reviewLora(scope: CoroutineScope, file: HubApi.RepoFile, passed: () -> Unit) {
        val id = repo?.id ?: return
        run(scope) {
            reviewing = file.path
            try {
                HubApi.reviewLora(id, file)
                passed()
            } catch (e: OpenStore.Rejected) {
                rejected = rejected + (file.path to tr(e.message ?: ""))
            } finally {
                reviewing = null
            }
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

/** 商店顶部的两个大分页。 */
@Composable
fun StoreTabs(state: OpenStoreState) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(tr("官方模型"), tr("开源商店")).forEachIndexed { i, label ->
            val selected = state.tab == i
            val c = MaterialTheme.colorScheme
            Surface(
                Modifier.weight(1f).height(52.dp).pressScale(0.96f).clip(RoundedCornerShape(50)).clickable { state.tab = i },
                shape = RoundedCornerShape(50),
                color = if (selected) c.primary else c.surfaceContainerHigh,
                contentColor = if (selected) c.onPrimary else c.onSurfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
fun OpenStorePanel(vm: MainViewModel) {
    val state = vm.openStore
    val repo = state.repo
    BackHandler(repo != null) { state.close() }
    val search = { state.search(vm.scope) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = LocalBarPadding.current, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { StoreTabs(state) }
        if (repo == null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to tr("DiT 模型"), true to "LoRA").forEach { (value, label) ->
                        AppFilterChip(state.lora == value, {
                            if (state.lora != value) {
                                state.lora = value
                                if (state.repos != null || state.loading) search()
                            }
                        }, label = { Text(label) })
                    }
                }
            }
            item {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppFilterChip(vm.mirror, { vm.updateMirror(true); state.repos = null }, label = { Text(tr("抱抱脸镜像 API")) })
                        AppFilterChip(!vm.mirror, { vm.updateMirror(false); state.repos = null }, label = { Text(tr("抱抱脸源站 API")) })
                    }
                    Text(tr("中国大陆用户推荐使用镜像。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                OutlinedTextField(
                    state.query, { state.query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    placeholder = { Text(tr("搜索抱抱脸模型仓库")) },
                    trailingIcon = { IconButton(onClick = search) { Icon(Icons.Outlined.Search, tr("搜索")) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                )
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpenStore.searchTerms().forEach { q ->
                        AppFilterChip(state.query == q, { state.query = q; search() }, label = { Text(q) })
                    }
                }
            }
            item {
                Text(
                    if (state.lora) tr("LoRA 仅用于 DiT 模型，下载前检查文件头。请按仓库说明选择与底模匹配的 LoRA。")
                    else tr("审核机制：下载前读取文件头，仅放行可识别且本机能运行或转换的 DiT 模型。社区模型未经内容审查，请自行留意许可协议。"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { state.close() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr("返回")) }
                    Text(repo.id, style = MaterialTheme.typography.titleMedium)
                }
            }
            if (state.imageState.isNotEmpty()) item {
                val picture = state.image
                GlassCard(Modifier.fillMaxWidth()) {
                    if (picture != null) {
                        Image(picture.asImageBitmap(), repo.id, Modifier.fillMaxWidth().heightIn(max = 360.dp), contentScale = ContentScale.Fit)
                    } else {
                        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                            Text(state.imageState, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (state.loading) item { IndeterminateWavyProgressIndicator(Modifier.fillMaxWidth()) }
        state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (repo == null) {
            val official = if (state.lora) emptyList() else OpenStore.officialMatches(state.query).mapNotNull(DitCatalog::byId)
                .filterNot { hiddenForArch(it.id, vm.chip.arch) }
            items(official, key = { "official-" + it.id }) { spec ->
                GlassCard(Modifier.fillMaxWidth()) {
                    ListItem(
                        modifier = Modifier.clickable { state.tab = 0 },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(spec.label) },
                        supportingContent = {
                            Text(if (spec.buildFor(vm.chip, vm.ramBytes) != null) tr("官方模型，点击前往下载") else tr("官方模型，本机不支持"))
                        },
                    )
                }
            }
            val repos = state.repos
            if (repos == null && !state.loading) {
                item { Text(tr("推荐模型"), style = MaterialTheme.typography.titleMedium) }
                items(OpenStore.RECOMMENDED.filter { it.first == state.lora }, key = { "rec-" + it.second }) { (_, id) ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        ListItem(
                            modifier = Modifier.clickable { state.open(vm.scope, HubApi.Repo(id, 0, 0)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(id.substringAfter('/')) },
                            supportingContent = { Text(id) },
                        )
                    }
                }
            }
            if (repos != null) {
                if (repos.isEmpty()) item { Text(tr("没有搜索到仓库")) }
                items(repos, key = { it.id }) { r ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        ListItem(
                            modifier = Modifier.clickable { state.open(vm.scope, r) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(r.id) },
                            supportingContent = { Text(tr("下载 {0} 次 · 喜欢 {1}", r.downloads, r.likes)) },
                        )
                    }
                }
            }
        } else {
            val files = state.files
            if (files != null && files.isEmpty()) item { Text(if (state.lora) tr("此仓库没有可用的 LoRA 文件") else tr("此仓库没有可用的 DiT 主模型文件")) }
            items(files.orEmpty(), key = { it.path }) { f ->
                val id = if (state.lora) vm.openLoraName(repo.id, f.path) else vm.openModelId(repo.id, f.path)
                val installed = if (state.lora) vm.userLoras.any { it.name == id } else vm.models.any { it.id == id }
                val active = vm.downloadingId == id
                val reason = state.rejected[f.path]
                GlassCard(Modifier.fillMaxWidth()) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(f.path, style = MaterialTheme.typography.titleSmall) },
                        supportingContent = {
                            Column {
                                Text(formatBytes(f.bytes))
                                reason?.let { Text(tr("未通过审核：{0}", it), color = MaterialTheme.colorScheme.error) }
                                if (active) {
                                    SmoothLinearWavyProgressIndicator(vm.downloadProgress, Modifier.fillMaxWidth().padding(top = 6.dp))
                                    Text(
                                        if (vm.downloadProgress >= 1f) tr("正在转换…")
                                        else "${formatBytes(vm.downloadBytes)} / ${formatBytes(vm.downloadTotal)}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            when {
                                active -> AppOutlinedButton(onClick = vm::cancelDownload) { Text(tr("暂停")) }
                                installed -> Text(tr("已安装"))
                                else -> AppTonalButton(
                                    onClick = {
                                        if (state.lora) state.reviewLora(vm.scope, f) { vm.downloadOpenLora(repo.id, f) }
                                        else state.review(vm.scope, f)
                                    },
                                    enabled = !state.loading && vm.downloadingId == null && reason == null,
                                ) { Text(if (state.reviewing == f.path) tr("审核中") else if (state.lora) tr("下载") else tr("审核")) }
                            }
                        },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    val approved = state.approved
    if (approved != null && repo != null) {
        val (file, verdict) = approved
        val companion = DitCatalog.byId(verdict.companion)
        // 不经转换的 fp8 权重只有 v79 及以上能直接跑
        val problem = companion?.unusableReason(vm.chip, vm.ramBytes)
            ?: if (verdict.convert == null && vm.chip.arch < 79) "需要 Hexagon v{0} 或更新" to "79" else null
        val usable = companion != null && problem == null
        AppAlertDialog(
            onDismissRequest = { state.approved = null },
            title = { Text(if (usable) tr("审核通过") else tr("本机不支持")) },
            text = {
                Text(
                    tr("家族：{0}", verdict.family.label) + "\n" +
                        (problem?.let { tr(it.first, it.second) + "\n" } ?: "") +
                        tr("主模型 {0}，另需下载配套文件 {1}。", formatBytes(file.bytes), formatBytes(vm.companionBytes(verdict))) + "\n" +
                        (if (verdict.convert != null) tr("下载后将在本机转换为 GGUF。") else tr("无需转换，下载后直接安装。")),
                )
            },
            confirmButton = {
                if (usable) AppTextButton(onClick = { state.approved = null; vm.downloadOpen(repo.id, file, verdict) }) { Text(tr("下载")) }
            },
            dismissButton = { AppTextButton(onClick = { state.approved = null }) { Text(tr("取消")) } },
        )
    }
}
