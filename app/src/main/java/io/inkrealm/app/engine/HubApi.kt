package io.inkrealm.app.engine

import io.inkrealm.app.core.OpenStore
import io.inkrealm.app.i18n.tr
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Hugging Face 的公开接口。源站与镜像跟随 [Downloader.mirror]。 */
object HubApi {
    data class Repo(val id: String, val downloads: Long, val likes: Long)
    data class RepoFile(val path: String, val bytes: Long)

    private val host get() = if (Downloader.mirror) "https://hf-mirror.com" else "https://huggingface.co"

    fun fileUrl(repo: String, path: String) =
        "https://huggingface.co/$repo/resolve/main/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun <T> request(url: String, range: Long? = null, direct: Boolean = false, read: (InputStream) -> T): T {
        val real = if (Downloader.mirror && !direct) url.replace("https://huggingface.co/", "https://hf-mirror.com/") else url
        val c = URL(real).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "PixelDream/0.27 (Android)")
        c.setRequestProperty("Accept", "*/*")
        if (range != null) c.setRequestProperty("Range", "bytes=0-${range - 1}")
        try {
            val code = c.responseCode
            if (code == 401 || code == 403) throw IOException(tr("该仓库需要登录授权，无法下载"))
            if (code !in 200..299) throw IOException(tr("服务器返回错误 {0}", code))
            return c.inputStream.use(read)
        } finally {
            c.disconnect()
        }
    }

    /** 最多读 limit 个字节。 */
    private fun InputStream.take(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1 shl 16)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** fallback 非空表示所选接口失败，结果来自另一个接口。 */
    data class Search(val repos: List<Repo>, val fallback: String?)

    suspend fun search(query: String, lora: Boolean, arch: Int): Search = withContext(Dispatchers.IO) {
        // 留空时按本机支持的家族逐个搜索再合并
        val terms = if (query.isEmpty()) OpenStore.searchTerms(arch) else listOf(query)
        fun from(base: String): List<Repo> = terms.flatMap { term ->
            val path = "/api/models?search=${URLEncoder.encode(term, "UTF-8")}&sort=downloads&direction=-1&limit=100" +
                "&filter=safetensors" + if (lora) "&filter=lora" else ""
            val a = request(base + path, direct = true) { JSONArray(it.take(4 shl 20).decodeToString()) }
            (0 until a.length()).map { a.getJSONObject(it) }.filter { o ->
                val tags = o.optJSONArray("tags")
                OpenStore.supportedRepo(o.getString("id"), (0 until (tags?.length() ?: 0)).map { tags!!.getString(it) }, arch)
            }.map { Repo(it.getString("id"), it.optLong("downloads"), it.optLong("likes")) }
        }.distinctBy { it.id }.sortedByDescending { it.downloads }
        val other = if (Downloader.mirror) "https://huggingface.co" else "https://hf-mirror.com"
        try {
            Search(from(host), null)
        } catch (first: Exception) {
            try {
                Search(from(other), other.removePrefix("https://"))
            } catch (second: Exception) {
                throw IOException("${host.removePrefix("https://")}: ${first.message}\n${other.removePrefix("https://")}: ${second.message}")
            }
        }
    }

    suspend fun files(repo: String): List<RepoFile> = withContext(Dispatchers.IO) {
        val a = request("$host/api/models/$repo/tree/main?recursive=true") { JSONArray(it.take(8 shl 20).decodeToString()) }
        (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("type") == "file" }
            .map { RepoFile(it.getString("path"), it.optLong("size")) }
    }

    suspend fun readme(repo: String): String = withContext(Dispatchers.IO) {
        runCatching { request("$host/$repo/resolve/main/README.md") { it.take(512 shl 10).decodeToString() } }.getOrDefault("")
    }

    suspend fun bytes(url: String, limit: Int = 8 shl 20): ByteArray = withContext(Dispatchers.IO) {
        request(url) { it.take(limit) }
    }

    /** 读 safetensors 文件头的 JSON。 */
    private fun header(url: String): String {
        val first = request(url, 8) { it.take(8) }
        if (first.size < 8) throw OpenStore.Rejected("无法读取文件头")
        var n = 0L
        for (i in 7 downTo 0) n = (n shl 8) or (first[i].toLong() and 0xFF)
        if (n !in 2..(16L shl 20)) throw OpenStore.Rejected("无法读取文件头")
        val head = request(url, 8 + n) { it.take(8 + n.toInt()) }
        return head.copyOfRange(8, head.size).decodeToString()
    }

    suspend fun reviewLora(repo: String, file: RepoFile) = withContext(Dispatchers.IO) {
        val json = header(fileUrl(repo, file.path))
        val names = runCatching { OpenStore.safetensors(json).keys }.getOrElse { throw OpenStore.Rejected("无法读取文件头") }
        OpenStore.reviewLora(names)
    }

    /** 只下载文件头做审核，不下载权重。 */
    suspend fun review(repo: String, file: RepoFile): OpenStore.Verdict = withContext(Dispatchers.IO) {
        val url = fileUrl(repo, file.path)
        try {
            val json = header(url)
            OpenStore.review(OpenStore.safetensors(json), int8 = "comfy_quant" in json)
        } catch (e: OpenStore.Rejected) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw OpenStore.Rejected("无法读取文件头")
        }
    }
}
