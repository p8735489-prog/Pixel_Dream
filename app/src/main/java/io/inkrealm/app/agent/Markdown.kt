package io.inkrealm.app.agent

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em

private val INLINE = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)]\((https?://[^)\s]+)\)|(https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'*+,;=%]+)""")

private fun AnnotatedString.Builder.inline(text: String, link: Color) {
    var last = 0
    for (m in INLINE.findAll(text)) {
        append(text.substring(last, m.range.first))
        val (bold, code, label, url, bare) = m.destructured
        val style = TextLinkStyles(SpanStyle(color = link))
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(bold, link) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            url.isNotEmpty() -> withLink(LinkAnnotation.Url(url, style)) { append(label) }
            else -> withLink(LinkAnnotation.Url(bare, style)) { append(bare) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

/** 回复里常见的 Markdown：标题、加粗、列表、代码和链接。 */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    val link = MaterialTheme.colorScheme.primary
    val styled = buildAnnotatedString {
        var code = false
        text.lines().forEachIndexed { i, line ->
            if (line.trimStart().startsWith("```")) {
                code = !code
                return@forEachIndexed
            }
            if (i > 0) append('\n')
            val heading = line.takeWhile { it == '#' }.length
            when {
                code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(line) }
                heading in 1..6 -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = if (heading <= 2) 1.2.em else 1.1.em)) { inline(line.drop(heading).trim(), link) }
                line.startsWith("- ") || line.startsWith("* ") -> { append("•  "); inline(line.drop(2), link) }
                else -> inline(line, link)
            }
        }
    }
    Text(styled, modifier, style = MaterialTheme.typography.bodyLarge)
}
