package io.inkrealm.app.agent

import android.text.Html
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 免密钥联网搜索：解析必应网页结果。 */
object Web {
    private val ITEM = Regex("""<li class="b_algo".*?<h2[^>]*><a[^>]+href="(http[^"]+)"[^>]*>(.*?)</a>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
    private val SNIPPET = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)

    private fun text(html: String) = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    fun search(query: String): String {
        val c = URL("https://cn.bing.com/search?q=" + URLEncoder.encode(query.take(300), "UTF-8")).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile Safari/537.36")
        val page = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
        return ITEM.findAll(page).take(5).mapIndexed { i, m ->
            val (url, title, rest) = m.destructured
            "[${i + 1}] ${text(title)}\n$url\n${SNIPPET.find(rest)?.let { text(it.groupValues[1]) }.orEmpty().take(300)}"
        }.joinToString("\n").ifEmpty { "没有搜索结果" }
    }
}
