package io.inkrealm.app.i18n

import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** 语言选项：每种语言用它自己的文字命名。空代码 = 跟随系统。 */
enum class Lang(val code: String, val selfName: String) {
    SYSTEM("", ""), ZH_CN("zh-CN", "简体中文"), ZH_TW("zh-TW", "繁體中文"),
    EN("en", "English"), JA("ja", "日本語"), KO("ko", "한국어"), RU("ru", "Русский"),
}

/**
 * 轻量翻译：中文原文就是键，assets/i18n.json 里按 [繁中, 英, 日, 韩, 俄] 给译文，缺了就显示中文。
 * lang 是 Compose 状态，切换后界面立刻重组，不用重启。
 */
object I18n {
    var lang by mutableStateOf(Lang.SYSTEM)
        private set
    private var table: Map<String, Array<String>> = emptyMap()

    fun load(context: Context) {
        val saved = context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("lang", "")
        lang = Lang.entries.firstOrNull { it.code == saved } ?: Lang.SYSTEM
        if (table.isNotEmpty()) return
        table = runCatching {
            val json = JSONObject(context.assets.open("i18n.json").bufferedReader().use { it.readText() })
            json.keys().asSequence().associateWith { k -> json.getJSONArray(k).let { a -> Array(a.length()) { a.getString(it) } } }
        }.getOrDefault(emptyMap())
    }

    fun choose(context: Context, value: Lang) {
        lang = value
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("lang", value.code).apply()
    }

    /** 当前实际使用的语言在译文数组里的下标；-1 = 简体中文（原文）。 */
    private fun column(): Int = when (lang) {
        Lang.ZH_CN -> -1
        Lang.ZH_TW -> 0
        Lang.EN -> 1
        Lang.JA -> 2
        Lang.KO -> 3
        Lang.RU -> 4
        Lang.SYSTEM -> {
            val l = Resources.getSystem().configuration.locales[0]
            when (l.language) {
                "zh" -> if (l.script == "Hant" || (l.script.isEmpty() && l.country in setOf("TW", "HK", "MO"))) 0 else -1
                "ja" -> 2
                "ko" -> 3
                "ru" -> 4
                else -> 1
            }
        }
    }

    fun translate(key: String): String {
        val c = column()
        return if (c < 0) key else table[key]?.getOrNull(c) ?: key
    }
}

fun tr(key: String, vararg args: Any?): String {
    var out = I18n.translate(key)
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a.toString()) }
    return out
}
