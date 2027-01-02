package io.inkrealm.app.agent

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.inkrealm.app.engine.Downloader
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.MainViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ChatLine(val user: Boolean, val text: String, val image: Bitmap? = null, val key: String = java.util.UUID.randomUUID().toString(), val steps: List<Step> = emptyList())

/** 对话时间线里的一步：思考或工具调用。output 为空表示还在执行。 */
data class Step(val thought: Boolean, val name: String, val input: String, val output: String?, val millis: Long)

data class ApiProfile(val id: String, val base: String, val key: String, val model: String, val vision: Boolean)

/** 对话智能体：本地或 API 模型，通过工具调用控制绘画。 */
class AgentViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("agent", 0)
    private val server = LlmServer(app)

    var active by mutableStateOf(prefs.getBoolean("active", false)); private set
    var useApi by mutableStateOf(prefs.getBoolean("useApi", false)); private set
    var apis by mutableStateOf(readApis()); private set
    var apiId by mutableStateOf(prefs.getString("apiId", "").orEmpty()); private set
    val api get() = apis.firstOrNull { it.id == apiId } ?: apis.firstOrNull()
    var source by mutableStateOf(SearchSource.entries.firstOrNull { it.name == prefs.getString("source", null) } ?: SearchSource.BING)
    var searchKey by mutableStateOf(prefs.getString("searchKey", "").orEmpty())
    var think by mutableStateOf(prefs.getBoolean("think", true))
    private var trace: String? = null
    var compute by mutableStateOf(Compute.entries.firstOrNull { it.name == prefs.getString("compute", null) } ?: if (prefs.getBoolean("npu", false)) Compute.NPU else Compute.CPU)
    var mmap by mutableStateOf(prefs.getBoolean("mmap", true))
    var webSearch by mutableStateOf(prefs.getBoolean("web", false))
    var models by mutableStateOf(LlmModels.installed(app.filesDir)); private set
    var selected by mutableStateOf(prefs.getString("model", "").orEmpty()); private set

    val lines = mutableStateListOf<ChatLine>()
    private val files = ChatFiles(File(app.filesDir, "chats"))
    var chats by mutableStateOf(files.list()); private set
    var chatId by mutableStateOf(System.currentTimeMillis().toString()); private set
    /** 最近一次图片搜索的结果，供模型按序号查看。 */
    private var found = listOf<Bitmap>()
    private val pending = mutableListOf<JSONObject>()
    var attachment by mutableStateOf<Bitmap?>(null)
    var working by mutableStateOf<String?>(null); private set
    var downloading by mutableStateOf<String?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    var error by mutableStateOf<String?>(null)

    private var history = mutableListOf<JSONObject>()
    private var job: Job? = null
    private var download: Job? = null

    val local get() = models.firstOrNull { it.name == selected } ?: models.firstOrNull()
    val vision get() = if (useApi) api?.vision == true else local?.vision == true
    val title get() = (if (useApi) api?.model else local?.name) ?: tr("尚未选择对话模型")

    fun show(on: Boolean) { active = on; save() }
    fun choose(name: String) { selected = name; useApi = false; save(); server.stop() }
    /** 本地对话引擎当前用的计算单元；没在运行时为空。 */
    var engine by mutableStateOf<Compute?>(null); private set
    fun pollEngine() { engine = server.status() }
    fun stopEngine() { stop(); engine = null }

    fun chooseApi(id: String) { apiId = id; useApi = true; server.stop(); save() }

    private fun readApis(): List<ApiProfile> = runCatching {
        val saved = prefs.getString("apis", null)
        if (saved == null) {
            // 兼容旧版本的单个 API 配置
            val model = prefs.getString("apiModel", "").orEmpty()
            if (model.isBlank()) emptyList() else listOf(ApiProfile("0", prefs.getString("apiBase", "").orEmpty(), prefs.getString("apiKey", "").orEmpty(), model, prefs.getBoolean("apiVision", false)))
        } else JSONArray(saved).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { ApiProfile(it.getString("id"), it.getString("base"), it.getString("key"), it.getString("model"), it.getBoolean("vision")) }
        }
    }.getOrDefault(emptyList())

    private fun storeApis(list: List<ApiProfile>) {
        apis = list
        prefs.edit().putString("apis", JSONArray(list.map { JSONObject().put("id", it.id).put("base", it.base).put("key", it.key).put("model", it.model).put("vision", it.vision) }).toString()).apply()
    }

    fun addApi(base: String, key: String, model: String, vision: Boolean) {
        val profile = ApiProfile(System.currentTimeMillis().toString(), base.trim().trimEnd('/'), key.trim(), model.trim(), vision)
        storeApis(apis + profile)
        chooseApi(profile.id)
    }

    fun deleteApi(id: String) { storeApis(apis.filterNot { it.id == id }); if (apis.isEmpty()) useApi = false; save() }

    fun save() {
        prefs.edit().putBoolean("active", active).putBoolean("useApi", useApi).putString("apiId", apiId)
            .putString("source", source.name).putString("searchKey", searchKey.trim()).putString("compute", compute.name).putBoolean("mmap", mmap).putBoolean("think", think).putBoolean("web", webSearch).putString("model", selected).apply()
    }

    private fun refresh() { models = LlmModels.installed(getApplication<Application>().filesDir) }

    fun delete(model: LlmModel) { server.stop(); model.dir.deleteRecursively(); refresh() }

    fun download(file: GgufFile) {
        if (downloading != null) return
        val name = file.path.substringAfterLast('/').removeSuffix(".gguf")
        downloading = name
        progress = 0f
        download = viewModelScope.launch {
            try {
                val dir = File(LlmModels.root(getApplication<Application>().filesDir), name).apply { mkdirs() }
                val total = file.bytes + (file.mmproj?.second ?: 0L)
                if (dir.usableSpace < total + 300_000_000L) throw IOException(tr("存储空间不足"))
                // 主权重最后改名，下载一半的模型不会出现在列表里
                file.mmproj?.let { (path, bytes) ->
                    Downloader.fetch(LlmModels.url(file.repo, path), File(dir, "mmproj.gguf"), bytes) { progress = it.toFloat() / total }
                }
                val done = file.mmproj?.second ?: 0L
                Downloader.fetch(LlmModels.url(file.repo, file.path), File(dir, "model.gguf"), file.bytes) { progress = (done + it).toFloat() / total }
                refresh()
                choose(name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("下载失败")
            } finally {
                downloading = null
            }
        }
    }

    fun cancelDownload() { download?.cancel() }

    /** 导入本地 GGUF；文件名含 mmproj 时作为当前模型的视觉投影。 */
    fun import(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            working = tr("正在导入")
            try {
                withContext(Dispatchers.IO) {
                    val name = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "model.gguf"
                    if (!name.endsWith(".gguf", true)) throw IOException(tr("请选择 GGUF 文件"))
                    val projector = "mmproj" in name.lowercase()
                    val dir = if (projector) local?.dir ?: throw IOException(tr("请先导入主模型"))
                    else File(LlmModels.root(app.filesDir), name.dropLast(5).replace('/', '_')).apply { mkdirs() }
                    val temp = File(dir, "import.tmp")
                    app.contentResolver.openInputStream(uri)!!.use { i -> temp.outputStream().use { i.copyTo(it, 1 shl 20) } }
                    if (!temp.renameTo(File(dir, if (projector) "mmproj.gguf" else "model.gguf"))) throw IOException(tr("导入失败"))
                }
                server.stop()
                refresh()
            } catch (e: Exception) {
                error = e.message
            } finally {
                working = null
            }
        }
    }

    fun attach(uri: Uri) {
        viewModelScope.launch {
            attachment = withContext(Dispatchers.IO) {
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(getApplication<Application>().contentResolver, uri)) { d, info, _ ->
                        val scale = 1024f / maxOf(info.size.width, info.size.height)
                        if (scale < 1f) d.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull()
            }
            if (attachment == null) error = tr("图片读取失败")
        }
    }

    fun newChat() {
        stop()
        persist()
        chatId = System.currentTimeMillis().toString()
        lines.clear(); history.clear(); found = emptyList(); error = null
    }

    fun openChat(id: String) {
        newChat()
        runCatching { files.load(id) }.onSuccess { (saved, past) -> chatId = id; lines.addAll(saved); history.addAll(past) }
            .onFailure { error = it.message }
    }

    fun deleteChat(id: String) {
        if (id == chatId) { stop(); lines.clear(); history.clear() }
        files.delete(id)
        chats = files.list()
    }

    private fun persist() {
        files.save(chatId, lines.toList(), history.toList())
        chats = files.list()
    }

    /** 只停对话模型；绘画有单独的停止键。 */
    fun stop() {
        job?.cancel()
        server.stop()
        working = null
    }

    fun send(text: String, vm: MainViewModel) {
        if (working != null || (text.isBlank() && attachment == null)) return
        if (useApi && api == null) { error = tr("请先填写 API 地址和模型名称"); return }
        if (!useApi && local == null) { error = tr("尚未选择对话模型"); return }
        val image = attachment.takeIf { vision }
        attachment = null
        error = null
        lines += ChatLine(true, text, image)
        val content: Any = if (image == null) text else JSONArray()
            .put(JSONObject().put("type", "text").put("text", text.ifBlank { "请根据这张图片反推绘画提示词，用英文逗号分隔的标签。" }))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl(image))))
        val mark = history.size
        trace = null
        history += JSONObject().put("role", "user").put("content", content)
        working = tr("思考中")
        job = viewModelScope.launch {
            try {
                converse(vm)
                // 起标题单独跑，不占着“思考中”
                viewModelScope.launch { title() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                while (history.size > mark) history.removeAt(history.lastIndex)
                error = e.message ?: tr("生成失败")
            } finally {
                working = null
                persist()
            }
        }
    }

    /** 第一轮答完后让模型起个短标题；起不出来就保留第一句话。 */
    private suspend fun title() {
        val chat = chatId
        if (files.named(chat)) return
        // 本地引擎为了出图已经停掉时，不为起标题再加载一次
        if (!useApi && server.status() == null) return
        val ask = lines.firstOrNull { it.user && it.text.isNotBlank() }?.text ?: return
        val answer = lines.lastOrNull { !it.user && it.text.isNotBlank() }?.text.orEmpty()
        runCatching {
            val endpoint = if (useApi) api!!.let { LlmServer.Endpoint(it.base, it.key) } else withContext(Dispatchers.IO) { server.ensure(local!!, compute, mmap) }
            val prompt = "给下面的对话起一个不超过 12 个字的标题，用用户的语言，只输出标题。\n用户：${ask.take(300)}\n助手：${answer.take(300)}"
            val body = JSONObject().put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt))).put("max_tokens", 64)
            if (useApi) body.put("model", api!!.model) else body.put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            val reply = post(endpoint, body) { _, _ -> }.optString("content")
            val title = split("", reply).second.lineSequence().firstOrNull { it.isNotBlank() }
                ?.trim()?.trim('"', '“', '”', '《', '》', '#', '*', ' ')?.take(30)
            // 期间可能已经切到别的对话，不能把别的内容写进旧记录
            if (chat == chatId && !title.isNullOrBlank() && title != "null") {
                files.save(chat, lines.toList(), history.toList(), title)
                chats = files.list()
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** 丢掉上一轮回复，用同一个问题重新回答。 */
    fun regenerate(vm: MainViewModel) {
        if (working != null) return
        val line = lines.indexOfLast { it.user }
        val turn = history.indexOfLast { m -> m.optString("role") == "user" && (m.opt("content") as? JSONArray)?.optJSONObject(0)?.optString("text") != "这是要查看的图片" }
        if (line < 0 || turn < 0) return
        val text = lines[line].text
        attachment = lines[line].image
        while (lines.size > line) lines.removeAt(lines.lastIndex)
        while (history.size > turn) history.removeAt(history.lastIndex)
        send(text, vm)
    }

    private fun dataUrl(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun converse(vm: MainViewModel) {
        repeat(8) {
            val endpoint = if (useApi) api!!.let { LlmServer.Endpoint(it.base, it.key) } else {
                // 手机内存放不下两套模型：对话前先卸掉绘画引擎
                working = tr("正在加载对话模型")
                // 正在出图时对话模型改用 CPU，避免抢占 NPU
                withContext(Dispatchers.IO) { vm.releaseEngine(); server.ensure(local!!, if (vm.busy) Compute.CPU else compute, mmap) }
            }
            working = tr("思考中")
            pollEngine()
            val started = System.currentTimeMillis()
            var thoughtAt = -1
            var replyKey: String? = null
            var thinking = 0L
            fun show(reasoning: String, text: String) {
                if (reasoning.isNotBlank()) {
                    if (text.isBlank()) thinking = System.currentTimeMillis() - started
                    val step = Step(true, "", "", reasoning.trim(), thinking)
                    if (thoughtAt < 0) thoughtAt = step(step) else update(thoughtAt, step)
                }
                if (text.isNotBlank()) {
                    val at = lines.indexOfFirst { it.key == replyKey }
                    if (at < 0) ChatLine(false, text).let { replyKey = it.key; lines += it }
                    else lines[at] = lines[at].copy(text = text)
                }
            }
            val message = request(endpoint) { reasoning, text -> split(reasoning, text).let { show(it.first, it.second) } }
            history += message
            val content = message.optString("content").takeIf { it != "null" }.orEmpty()
            val reasoning = listOf("reasoning_content", "reasoning").map { message.optString(it) }.firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
            split(reasoning, content).let { show(it.first, it.second) }
            val calls = message.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) return
            var drawing = false
            pending.clear()
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val function = call.getJSONObject("function")
                val name = function.getString("name")
                val input = function.optString("arguments")
                val index = step(Step(false, name, input, null, 0))
                val begin = System.currentTimeMillis()
                val result = runCatching { run(name, JSONObject(input.ifBlank { "{}" }), vm) }
                    .getOrElse { if (it is CancellationException) throw it else "调用失败：${it.message}" }
                finish(index, result, System.currentTimeMillis() - begin)
                history += JSONObject().put("role", "tool").put("tool_call_id", call.optString("id")).put("content", result)
                if (function.getString("name") == "generate_image" && vm.busy) drawing = true
            }
            history.addAll(pending)
            // 本地模型与绘画模型放不下同时工作：开始出图后本轮到此结束
            if (drawing && !useApi) {
                server.stop()
                lines += ChatLine(false, tr("已开始绘画，完成后显示在这里"))
                return
            }
        }
    }

    /** 在本轮的时间线卡片里追加一步，返回序号。 */
    private fun step(step: Step): Int {
        val at = lines.indexOfFirst { it.key == trace }
        if (at < 0) {
            val line = ChatLine(false, "", steps = listOf(step))
            trace = line.key
            lines += line
            return 0
        }
        lines[at] = lines[at].copy(steps = lines[at].steps + step)
        return lines[at].steps.lastIndex
    }

    private fun finish(index: Int, output: String, millis: Long) {
        val at = lines.indexOfFirst { it.key == trace }
        if (at < 0) return
        lines[at] = lines[at].copy(steps = lines[at].steps.mapIndexed { i, s -> if (i == index) s.copy(output = output, millis = millis) else s })
    }

    private fun update(index: Int, step: Step) {
        val at = lines.indexOfFirst { it.key == trace }
        if (at < 0) return
        lines[at] = lines[at].copy(steps = lines[at].steps.mapIndexed { i, s -> if (i == index) step else s })
    }

    /** 把夹在正文里的 think 标签拆成思考和回复两部分；没闭合时整段算思考。 */
    private fun split(reasoning: String, content: String): Pair<String, String> {
        if ("<think>" !in content) return reasoning to content.trim()
        val inside = Regex("(?s)<think>(.*?)(</think>|$)")
        val thought = inside.findAll(content).joinToString("\n") { it.groupValues[1] }
        return reasoning.ifBlank { thought } to content.replace(inside, "").trim()
    }

    private suspend fun request(endpoint: LlmServer.Endpoint, onDelta: (String, String) -> Unit): JSONObject {
        val system = "你是 Pixel Dream 里的绘画助手。用户想画图时，把描述写成合适的英文提示词并调用 generate_image。" +
            "需要换模型或 LoRA 时先列出再选择。回答使用用户的语言，简洁。"
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        // 被中途停止的工具调用要补上回应，否则接口会拒绝整段历史
        val answered = history.filter { it.optString("role") == "tool" }.map { it.optString("tool_call_id") }.toSet()
        history.forEach { message ->
            messages.put(message)
            val calls = message.optJSONArray("tool_calls") ?: return@forEach
            for (i in 0 until calls.length()) {
                val id = calls.getJSONObject(i).optString("id")
                if (id !in answered) messages.put(JSONObject().put("role", "tool").put("tool_call_id", id).put("content", "已取消"))
            }
        }
        val body = JSONObject().put("messages", messages).put("tools", tools()).put("stream", true)
        if (useApi) body.put("model", api!!.model)
        if (!useApi) body.put("chat_template_kwargs", JSONObject().put("enable_thinking", think))
        else if (!think) body.put("thinking", JSONObject().put("type", "disabled"))
        return try {
            post(endpoint, body, onDelta)
        } catch (e: HttpError) {
            // 有的接口不认识思考开关，去掉后重试
            if (e.code != 400 || !body.has("thinking")) throw e
            body.remove("thinking")
            post(endpoint, body, onDelta)
        }
    }

    private class HttpError(val code: Int, message: String) : IOException(message)

    /** 发请求并逐段读取回复；onDelta 在主线程拿到目前累计的思考和正文。 */
    private suspend fun post(endpoint: LlmServer.Endpoint, body: JSONObject, onDelta: (String, String) -> Unit): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(endpoint.base + "/chat/completions").openConnection() as HttpURLConnection
        val watcher = launch { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 20_000
            c.readTimeout = 10 * 60_000
            c.setRequestProperty("Content-Type", "application/json")
            if (endpoint.key.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer ${endpoint.key}")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) throw HttpError(code, tr("服务器返回错误 {0}", code) + " " + c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().take(300))
            c.inputStream.bufferedReader().use { reader ->
                // 有的服务器忽略 stream，直接返回整段 JSON
                if (c.contentType?.contains("event-stream") != true) {
                    return@withContext JSONObject(reader.readText()).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                }
                val content = StringBuilder()
                val reasoning = StringBuilder()
                val calls = sortedMapOf<Int, Triple<StringBuilder, StringBuilder, StringBuilder>>()
                var shown = 0L
                fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
                while (true) {
                    val line = reader.readLine() ?: break
                    ensureActive()
                    if (!line.startsWith("data:")) continue
                    val data = line.substring(5).trim()
                    if (data == "[DONE]") break
                    val json = JSONObject(data)
                    json.optJSONObject("error")?.let { throw IOException(it.optString("message")) }
                    val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                    content.append(delta.text("content"))
                    reasoning.append(delta.text("reasoning_content").ifEmpty { delta.text("reasoning") })
                    delta.optJSONArray("tool_calls")?.let { parts ->
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            val call = calls.getOrPut(part.optInt("index", i)) { Triple(StringBuilder(), StringBuilder(), StringBuilder()) }
                            if (call.first.isEmpty()) call.first.append(part.text("id"))
                            part.optJSONObject("function")?.let { call.second.append(it.text("name")); call.third.append(it.text("arguments")) }
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - shown >= 60) {
                        shown = now
                        val r = reasoning.toString()
                        val t = content.toString()
                        withContext(Dispatchers.Main) { onDelta(r, t) }
                    }
                }
                val message = JSONObject().put("role", "assistant").put("content", content.toString())
                if (reasoning.isNotEmpty()) message.put("reasoning_content", reasoning.toString())
                if (calls.isNotEmpty()) message.put("tool_calls", JSONArray(calls.entries.map { (i, call) ->
                    JSONObject().put("id", call.first.toString().ifEmpty { "call_$i" }).put("type", "function")
                        .put("function", JSONObject().put("name", call.second.toString()).put("arguments", call.third.toString()))
                }))
                message
            }
        } finally {
            watcher.cancel()
        }
    }

    private fun tools(): JSONArray {
        fun tool(name: String, description: String, vararg params: Pair<String, String>, required: List<String> = emptyList()) =
            JSONObject().put("type", "function").put("function", JSONObject().put("name", name).put("description", description)
                .put("parameters", JSONObject().put("type", "object")
                    .put("properties", JSONObject().also { o -> params.forEach { o.put(it.first, JSONObject().put("type", it.second)) } })
                    .put("required", JSONArray(required))))
        val list = JSONArray()
            .put(tool("list_models", "列出已安装的绘画模型"))
            .put(tool("select_model", "切换绘画模型", "id" to "string", required = listOf("id")))
            .put(tool("list_loras", "列出 LoRA 和是否启用"))
            .put(tool("set_lora", "启用或停用 LoRA，strength 为 0 表示停用", "name" to "string", "strength" to "number", required = listOf("name", "strength")))
            .put(tool("generate_image", "用当前模型出图", "prompt" to "string", "negative_prompt" to "string", "steps" to "integer", required = listOf("prompt")))
        if (webSearch) {
            list.put(tool("web_search", "联网搜索网页", "query" to "string", required = listOf("query")))
            list.put(tool("search_images", "搜索图片并展示给用户", "query" to "string", required = listOf("query")))
            if (vision) list.put(tool("view_image", "查看搜索到的第 index 张图片（从 1 开始）", "index" to "integer", required = listOf("index")))
        }
        return list
    }

    private suspend fun run(name: String, args: JSONObject, vm: MainViewModel): String = when (name) {
        "list_models" -> vm.models.joinToString("\n") { "${it.id}（${it.label}）" + if (it.id == vm.model?.id) " 当前" else "" }.ifEmpty { "没有已安装的模型" }
        "select_model" -> vm.models.firstOrNull { it.id == args.getString("id") }?.let { vm.select(it); "已切换到 ${it.label}" } ?: "没有这个模型"
        "list_loras" -> vm.userLoras.joinToString("\n") { "${it.name} ${vm.loraOn[it.name] ?: "未启用"}" }.ifEmpty { "没有 LoRA" }
        "set_lora" -> args.getString("name").let { lora ->
            if (vm.userLoras.none { it.name == lora }) "没有这个 LoRA" else {
                val strength = args.getDouble("strength").toFloat().coerceIn(0f, 2f)
                vm.setLora(lora, strength.takeIf { it > 0f })
                "已设置"
            }
        }
        "generate_image" -> draw(args, vm)
        "web_search" -> if (!webSearch) "联网搜索未开启" else {
            working = tr("正在搜索")
            withContext(Dispatchers.IO) { Web.search(source, searchKey.trim(), args.getString("query")) }
        }
        "search_images" -> if (!webSearch) "联网搜索未开启" else searchImages(args.getString("query"), vm)
        "view_image" -> found.getOrNull(args.optInt("index") - 1)?.let { image ->
            pending += JSONObject().put("role", "user").put("content", JSONArray()
                .put(JSONObject().put("type", "text").put("text", "这是要查看的图片"))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl(image)))))
            "图片已附在下一条消息"
        } ?: "没有这张图片"
        else -> "未知工具"
    }

    private suspend fun searchImages(query: String, vm: MainViewModel): String {
        working = tr("正在搜索")
        found = withContext(Dispatchers.IO) {
            Web.images(query).asSequence().mapNotNull { hit ->
                runCatching { Web.bytes(hit.thumbnail).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
            }.filter { !vm.contentFilter || runCatching { !io.inkrealm.app.engine.ContentFilter.blocks(getApplication(), it) }.getOrDefault(false) }.take(4).toList()
        }
        found.forEachIndexed { i, image -> lines += ChatLine(false, tr("图 {0}", i + 1), image) }
        return if (found.isEmpty()) "没有找到图片" else "已展示 ${found.size} 张图片给用户"
    }

    /** 开始出图后立即返回，画好后由后台协程把图片放进对话。 */
    private suspend fun draw(args: JSONObject, vm: MainViewModel): String {
        if (vm.busy) return "正在生成其它图片，请稍后"
        if (!useApi) withContext(Dispatchers.IO) { server.stop() }
        vm.prompt = args.getString("prompt")
        vm.negative = args.optString("negative_prompt")
        args.optInt("steps").takeIf { it in 1..60 }?.let { vm.steps = it }
        vm.error = null
        val before = vm.image
        vm.generate()
        if (!vm.busy) return "没有生成：${vm.error ?: "原因未知"}"
        val chat = chatId
        lines += ChatLine(false, tr("提示词：{0}", vm.prompt))
        viewModelScope.launch {
            snapshotFlow { vm.busy }.first { !it }
            if (chat != chatId) return@launch
            val result = vm.image
            if (result != null && result !== before) lines += ChatLine(false, "", result)
            else vm.error?.let { error = it }
            persist()
        }
        return "已开始绘画，完成后会自动显示给用户"
    }

    override fun onCleared() { server.stop() }
}
