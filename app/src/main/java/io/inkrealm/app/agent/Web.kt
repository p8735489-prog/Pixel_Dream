package io.inkrealm.app.agent

import android.text.Html
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class SearchSource(val label: String, val needsKey: Boolean = false) {
    BING("Bing"), DUCKDUCKGO("DuckDuckGo"), TAVILY("Tavily", true)
}

data class ImageHit(val thumbnail: String, val url: String)

/** 联网搜索：网页与图片。 */
object Web {
    private val BING = Regex("""<li class="b_algo".*?<h2[^>]*><a[^>]+href="(http[^"]+)"[^>]*>(.*?)</a>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
    private val DDG = Regex("""<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>(.*?)(?=<a[^>]+class="result__a"|\z)""", RegexOption.DOT_MATCHES_ALL)
    private val SNIPPET = Regex("""<(?:p|a class="result__snippet")[^>]*>(.*?)</(?:p|a)>""", RegexOption.DOT_MATCHES_ALL)

    private fun text(html: String) = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile Safari/537.36")
    }

    private fun read(c: HttpURLConnection): String = try {
        if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
        c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }

    private fun encode(query: String) = URLEncoder.encode(query.take(300), "UTF-8")

    fun search(source: SearchSource, key: String, query: String): String {
        val results: List<Triple<String, String, String>> = when (source) {
            SearchSource.BING, SearchSource.DUCKDUCKGO -> {
                val bing = source == SearchSource.BING
                val page = read(open((if (bing) "https://cn.bing.com/search?q=" else "https://html.duckduckgo.com/html/?q=") + encode(query)))
                (if (bing) BING else DDG).findAll(page).take(5).map { m ->
                    val (url, title, rest) = m.destructured
                    Triple(text(title), url, SNIPPET.find(rest)?.let { text(it.groupValues[1]) }.orEmpty())
                }.toList()
            }
            SearchSource.TAVILY -> {
                if (key.isBlank()) throw IOException("Tavily 需要 API Key")
                val c = open("https://api.tavily.com/search")
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(JSONObject().put("api_key", key).put("query", query).put("max_results", 5).toString().toByteArray()) }
                val a = JSONObject(read(c)).optJSONArray("results") ?: JSONArray()
                (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.optString("title"), it.optString("url"), it.optString("content")) }
            }
        }
        return results.mapIndexed { i, (title, url, snippet) -> "[${i + 1}] $title\n$url\n${snippet.take(300)}" }
            .joinToString("\n").ifEmpty { "没有搜索结果" }
    }

    /** 图片搜索固定用必应，并开启严格安全搜索。 */
    fun images(query: String): List<ImageHit> {
        val page = read(open("https://cn.bing.com/images/search?adlt=strict&q=" + encode(query)))
        val murl = Regex("""&quot;murl&quot;:&quot;(https://.*?)&quot;.*?&quot;turl&quot;:&quot;(https://.*?)&quot;""")
        return murl.findAll(page).map { ImageHit(text(it.groupValues[2]), text(it.groupValues[1])) }.take(8).toList()
    }

    fun bytes(url: String): ByteArray {
        val c = open(url)
        return try {
            c.inputStream.use { it.readBytes() }.also { if (it.size > 8 shl 20) throw IOException("图片过大") }
        } finally {
            c.disconnect()
        }
    }
}
