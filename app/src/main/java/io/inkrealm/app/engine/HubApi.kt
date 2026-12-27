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

    private fun <T> request(url: String, range: Long? = null, read: (InputStream) -> T): T {
        val real = if (Downloader.mirror) url.replace("https://huggingface.co/", "https://hf-mirror.com/") else url
        val c = URL(real).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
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

    suspend fun search(query: String): List<Repo> = withContext(Dispatchers.IO) {
        val url = "$host/api/models?search=${URLEncoder.encode(query, "UTF-8")}&sort=downloads&direction=-1&limit=40"
        val a = request(url) { JSONArray(it.take(4 shl 20).decodeToString()) }
        (0 until a.length()).map { a.getJSONObject(it) }.map { Repo(it.getString("id"), it.optLong("downloads"), it.optLong("likes")) }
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

    /** 只下载文件头做审核，不下载权重。 */
    suspend fun review(repo: String, file: RepoFile): OpenStore.Verdict = withContext(Dispatchers.IO) {
        val url = fileUrl(repo, file.path)
        try {
            if (file.path.endsWith(".gguf", true)) {
                val head = request(url, 4L shl 20) { it.take(4 shl 20) }
                OpenStore.review(OpenStore.gguf(head), gguf = true)
            } else {
                val first = request(url, 8) { it.take(8) }
                if (first.size < 8) throw OpenStore.Rejected(tr("无法读取文件头"))
                var n = 0L
                for (i in 7 downTo 0) n = (n shl 8) or (first[i].toLong() and 0xFF)
                if (n !in 2..(16L shl 20)) throw OpenStore.Rejected(tr("无法读取文件头"))
                val head = request(url, 8 + n) { it.take(8 + n.toInt()) }
                val json = head.copyOfRange(8, head.size).decodeToString()
                OpenStore.review(OpenStore.safetensors(json), gguf = false, int8 = "comfy_quant" in json)
            }
        } catch (e: OpenStore.Rejected) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw OpenStore.Rejected(tr("无法读取文件头"))
        }
    }
}
