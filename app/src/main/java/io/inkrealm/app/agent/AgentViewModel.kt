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

data class ChatLine(val user: Boolean, val text: String, val image: Bitmap? = null)

/** 对话智能体：本地或 API 模型，通过工具调用控制绘画。 */
class AgentViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("agent", 0)
    private val server = LlmServer(app)

    var active by mutableStateOf(prefs.getBoolean("active", false)); private set
    var useApi by mutableStateOf(prefs.getBoolean("useApi", false)); private set
    var apiBase by mutableStateOf(prefs.getString("apiBase", "").orEmpty())
    var apiKey by mutableStateOf(prefs.getString("apiKey", "").orEmpty())
    var apiModel by mutableStateOf(prefs.getString("apiModel", "").orEmpty())
    var apiVision by mutableStateOf(prefs.getBoolean("apiVision", false))
    var npu by mutableStateOf(prefs.getBoolean("npu", true))
    var webSearch by mutableStateOf(prefs.getBoolean("web", false))
    var models by mutableStateOf(LlmModels.installed(app.filesDir)); private set
    var selected by mutableStateOf(prefs.getString("model", "").orEmpty()); private set

    val lines = mutableStateListOf<ChatLine>()
    var attachment by mutableStateOf<Bitmap?>(null)
    var working by mutableStateOf<String?>(null); private set
    var downloading by mutableStateOf<String?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    var error by mutableStateOf<String?>(null)

    private var history = mutableListOf<JSONObject>()
    private var job: Job? = null
    private var download: Job? = null

    val local get() = models.firstOrNull { it.name == selected } ?: models.firstOrNull()
    val vision get() = if (useApi) apiVision else local?.vision == true
    val title get() = if (useApi) apiModel.ifBlank { "API" } else local?.name ?: tr("尚未选择对话模型")

    fun show(on: Boolean) { active = on; save() }
    fun choose(name: String) { selected = name; useApi = false; save(); server.stop() }
    fun chooseApi(on: Boolean) { useApi = on; if (on) server.stop(); save() }

    fun save() {
        prefs.edit().putBoolean("active", active).putBoolean("useApi", useApi).putString("apiBase", apiBase.trim())
            .putString("apiKey", apiKey.trim()).putString("apiModel", apiModel.trim()).putBoolean("apiVision", apiVision)
            .putBoolean("npu", npu).putBoolean("web", webSearch).putString("model", selected).apply()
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

    fun clear() { stop(null); lines.clear(); history.clear() }

    fun stop(vm: MainViewModel?) {
        job?.cancel()
        vm?.stopGenerating()
        server.stop()
        working = null
    }

    fun send(text: String, vm: MainViewModel) {
        if (working != null || (text.isBlank() && attachment == null)) return
        if (useApi && (apiBase.isBlank() || apiModel.isBlank())) { error = tr("请先填写 API 地址和模型名称"); return }
        if (!useApi && local == null) { error = tr("尚未选择对话模型"); return }
        val image = attachment.takeIf { vision }
        attachment = null
        error = null
        lines += ChatLine(true, text, image)
        val content: Any = if (image == null) text else JSONArray()
            .put(JSONObject().put("type", "text").put("text", text.ifBlank { "请根据这张图片反推绘画提示词，用英文逗号分隔的标签。" }))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl(image))))
        val mark = history.size
        history += JSONObject().put("role", "user").put("content", content)
        working = tr("思考中")
        job = viewModelScope.launch {
            try {
                converse(vm)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                while (history.size > mark) history.removeAt(history.lastIndex)
                error = e.message ?: tr("生成失败")
            } finally {
                working = null
            }
        }
    }

    private fun dataUrl(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun converse(vm: MainViewModel) {
        repeat(8) {
            val endpoint = if (useApi) LlmServer.Endpoint(apiBase.trim().trimEnd('/'), apiKey.trim()) else {
                // 手机内存放不下两套模型：对话前先卸掉绘画引擎
                working = tr("正在加载对话模型")
                withContext(Dispatchers.IO) { vm.releaseEngine(); server.ensure(local!!, npu) }
            }
            working = tr("思考中")
            val message = request(endpoint)
            history += message
            val reply = message.optString("content").takeIf { it != "null" }.orEmpty()
                .replace(Regex("(?s)<think>.*?</think>"), "").trim()
            if (reply.isNotEmpty()) lines += ChatLine(false, reply)
            val calls = message.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) return
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val function = call.getJSONObject("function")
                val result = runCatching {
                    run(function.getString("name"), JSONObject(function.optString("arguments").ifBlank { "{}" }), vm)
                }.getOrElse { if (it is CancellationException) throw it else "调用失败：${it.message}" }
                history += JSONObject().put("role", "tool").put("tool_call_id", call.optString("id")).put("content", result)
            }
        }
    }

    private suspend fun request(endpoint: LlmServer.Endpoint): JSONObject = withContext(Dispatchers.IO) {
        val system = "你是 Pixel Dream 里的绘画助手。用户想画图时，把描述写成合适的英文提示词并调用 generate_image。" +
            "需要换模型或 LoRA 时先列出再选择。回答使用用户的语言，简洁。"
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        history.forEach(messages::put)
        val body = JSONObject().put("messages", messages).put("tools", tools()).put("stream", false)
        if (useApi) body.put("model", apiModel.trim())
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
            if (c.responseCode !in 200..299) {
                throw IOException(tr("服务器返回错误 {0}", c.responseCode) + " " + c.errorStream?.bufferedReader()?.readText().orEmpty().take(300))
            }
            JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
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
        if (webSearch) list.put(tool("web_search", "联网搜索", "query" to "string", required = listOf("query")))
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
            withContext(Dispatchers.IO) { Web.search(args.getString("query")) }
        }
        else -> "未知工具"
    }

    private suspend fun draw(args: JSONObject, vm: MainViewModel): String {
        if (vm.busy) return "正在生成其它图片，请稍后"
        if (!useApi) withContext(Dispatchers.IO) { server.stop() }
        working = tr("生成中")
        vm.prompt = args.getString("prompt")
        vm.negative = args.optString("negative_prompt")
        args.optInt("steps").takeIf { it in 1..60 }?.let { vm.steps = it }
        vm.error = null
        val before = vm.image
        vm.generate()
        snapshotFlow { vm.busy }.first { !it }
        val result = vm.image
        return if (result != null && result !== before) {
            lines += ChatLine(false, "", result)
            "已生成并展示给用户"
        } else "没有生成：${vm.error ?: "原因未知"}"
    }

    override fun onCleared() { server.stop() }
}
