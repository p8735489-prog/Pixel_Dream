package io.inkrealm.app.agent

import io.inkrealm.app.engine.Downloader
import io.inkrealm.app.i18n.tr
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 本地对话模型：一个目录里放 model.gguf，视觉模型另有 mmproj.gguf。 */
data class LlmModel(val name: String, val dir: File) {
    val file = File(dir, "model.gguf")
    val mmproj = File(dir, "mmproj.gguf")
    val vision get() = mmproj.isFile
}

data class GgufFile(val repo: String, val path: String, val bytes: Long, val mmproj: Pair<String, Long>?)

object LlmModels {
    /** 官方推荐：含两个视觉模型。文件与大小在打开时从仓库实时读取。 */
    val RECOMMENDED = listOf(
        "bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF",
        "ggml-org/Qwen2.5-VL-3B-Instruct-GGUF",
        "bartowski/Qwen_Qwen3-4B-GGUF",
    )

    fun root(filesDir: File) = File(filesDir, "llm").apply { mkdirs() }

    fun installed(filesDir: File): List<LlmModel> =
        root(filesDir).listFiles().orEmpty().map { LlmModel(it.name, it) }.filter { it.file.isFile }.sortedBy { it.name }

    private val QUANT = Regex("""(?i)(IQ\d_[A-Z0-9_]+|Q\d(?:_K)?(?:_[SML01])?(?:_\d)?|BF16|F16|F32)(?=[-.]|$)""")
    private val SIZE = Regex("""(?i)(?<![A-Za-z0-9.])(\d+(?:\.\d+)?[BM])(?=[-_.]|$)""")

    fun quant(name: String): String? = QUANT.findAll(name.removeSuffix(".gguf")).lastOrNull()?.value?.uppercase()
    fun params(name: String): String? = SIZE.find(name)?.value?.uppercase()

    /** Hexagon 后端能直接运行的量化类型，其它类型会回到 CPU。 */
    fun npuFriendly(quant: String?) = quant in setOf("Q4_0", "Q8_0", "F16")

    private val host get() = if (Downloader.mirror) "https://hf-mirror.com" else "https://huggingface.co"

    private fun json(url: String): JSONArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        try {
            if (c.responseCode !in 200..299) throw IOException(tr("服务器返回错误 {0}", c.responseCode))
            return JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** 第三方社区：按下载量搜索带 GGUF 的仓库。 */
    fun search(query: String): List<String> {
        val a = json("$host/api/models?search=${URLEncoder.encode(query, "UTF-8")}&filter=gguf&sort=downloads&direction=-1&limit=30")
        return (0 until a.length()).map { a.getJSONObject(it).getString("id") }
    }

    fun files(repo: String): List<GgufFile> {
        val a = json("$host/api/models/$repo/tree/main?recursive=true")
        val all = (0 until a.length()).map { a.getJSONObject(it) }
            .map { it.getString("path") to it.optLong("size") }
            .filter { it.first.endsWith(".gguf", true) }
        // 视觉投影文件优先选 F16，其次第一个
        val projectors = all.filter { "mmproj" in it.first.lowercase() }
        val mmproj = projectors.firstOrNull { "f16" in it.first.lowercase() } ?: projectors.firstOrNull()
        return all.filter { "mmproj" !in it.first.lowercase() && !Regex("""-\d{5}-of-\d{5}""").containsMatchIn(it.first) }
            .sortedBy { it.second }.map { GgufFile(repo, it.first, it.second, mmproj) }
    }

    fun url(repo: String, path: String) =
        "https://huggingface.co/$repo/resolve/main/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
}
