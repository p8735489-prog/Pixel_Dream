package io.inkrealm.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.inkrealm.app.i18n.tr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Tag(val en: String, val zh: String, val count: Long)

/**
 * 翻译词表：内置少量常用词，可导入 CSV（首列英文词条，其后任意列含中文翻译、热度数字）。
 * 与 Local Dream 的词表文件通用：主词表和翻译表分两次导入即可合并。
 */
object Tags {
    private val BUILT_IN = ("masterpiece:杰作,best quality:最佳质量,highly detailed:高细节,1girl:一个女孩,1boy:一个男孩," +
        "solo:单人,long hair:长发,short hair:短发,twintails:双马尾,ponytail:马尾,blue eyes:蓝眼睛,red eyes:红眼睛," +
        "smile:微笑,looking at viewer:看向观众,full body:全身,upper body:上半身,portrait:肖像,close-up:特写," +
        "from above:俯视,from below:仰视,from side:侧面,outdoors:户外,indoors:室内,sky:天空,cloud:云,night:夜晚," +
        "sunset:日落,cherry blossoms:樱花,snow:雪,rain:雨,forest:森林,ocean:海洋,city:城市,school uniform:校服," +
        "dress:连衣裙,kimono:和服,glasses:眼镜,cat ears:猫耳,depth of field:景深,soft lighting:柔光," +
        "cinematic lighting:电影光效,watercolor:水彩,sketch:素描,anime style:动漫风格,photorealistic:写实照片")
        .split(',').map { Tag(it.substringBefore(':'), it.substringAfter(':'), 0) }

    var all by mutableStateOf(BUILT_IN); private set
    var imported by mutableStateOf(0); private set
    private var loaded = false

    private fun dir(context: Context) = File(context.filesDir, "tags").apply { mkdirs() }

    suspend fun load(context: Context, force: Boolean = false) {
        if (loaded && !force) return
        loaded = true
        val merged = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, Tag>()
            dir(context).listFiles().orEmpty().sortedBy { it.name }.forEach { file ->
                file.useLines { lines ->
                    lines.take(300_000).forEach line@{ line ->
                        val cells = line.split(',', '\t').map { it.trim().trim('"', '\uFEFF') }
                        val en = cells.firstOrNull()?.replace('_', ' ')?.lowercase().orEmpty()
                        if (en.isEmpty()) return@line
                        val zh = cells.drop(1).firstOrNull { c -> c.any { it in '\u4e00'..'\u9fff' } }.orEmpty()
                        val count = cells.drop(1).firstNotNullOfOrNull { it.toLongOrNull()?.takeIf { n -> n > 10 } } ?: 0
                        val old = map[en]
                        map[en] = Tag(en, zh.ifEmpty { old?.zh.orEmpty() }, maxOf(count, old?.count ?: 0))
                    }
                }
            }
            map.values.sortedByDescending { it.count }
        }
        imported = merged.size
        val known = merged.associateBy { it.en }
        all = merged + BUILT_IN.filter { it.en !in known }
    }

    suspend fun import(context: Context, uri: Uri): Boolean {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val target = File(dir(context), "${System.currentTimeMillis()}.csv")
                context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            }.isSuccess
        }
        load(context, force = true)
        return ok
    }

    suspend fun clear(context: Context) {
        withContext(Dispatchers.IO) { dir(context).listFiles()?.forEach { it.delete() } }
        load(context, force = true)
    }

    fun suggest(query: String): List<Tag> {
        val q = query.lowercase()
        if (q.any { it in '\u4e00'..'\u9fff' }) return all.asSequence().filter { q in it.zh }.take(12).toList()
        if (q.length < 2) return emptyList()
        val head = all.asSequence().filter { it.en.startsWith(q) }.take(12).toList()
        return if (head.size >= 12) head
        else head + all.asSequence().filter { q in it.en && !it.en.startsWith(q) }.take(12 - head.size).toList()
    }
}

/** 正在输入的词条（最后一个逗号之后）匹配到的翻译卡片，点击即填入。 */
@Composable
fun TagSuggestions(text: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Tags.load(context) }
    val cut = text.indexOfLast { it == ',' || it == '，' || it == '\n' }
    val query = text.substring(cut + 1).trim()
    val matches = remember(query, Tags.all) {
        if (query.isEmpty() || query.length > 40) emptyList() else Tags.suggest(query).filter { it.en != query.lowercase() }
    }
    if (matches.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        matches.forEach { tag ->
            Surface(
                shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.clickable {
                    val head = text.substring(0, cut + 1).trimEnd()
                    onPick((if (head.isEmpty()) "" else "$head ") + tag.en + ", ")
                },
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(tag.zh.ifEmpty { tag.en }, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    if (tag.zh.isNotEmpty()) Text(tag.en, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** 设置页里的词表管理卡片。 */
@Composable
fun TagDictionarySection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Tags.load(context) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { scope.launch { Tags.import(context, it) } }
    }
    Section(tr("翻译词表")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Translate, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                if (Tags.imported == 0) tr("内置常用词 {0} 条", Tags.all.size) else tr("已导入 {0} 条", Tags.imported),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            tr("输入提示词时显示中英对照建议，支持用中文查找。可导入与 Local Dream 通用的 CSV 词表。"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text(tr("导入 CSV")) }
            if (Tags.imported > 0) AppOutlinedButton(onClick = { scope.launch { Tags.clear(context) } }) { Text(tr("清除")) }
        }
    }
}
