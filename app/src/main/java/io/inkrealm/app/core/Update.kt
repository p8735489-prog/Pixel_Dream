package io.inkrealm.app.core

/** 版本号比较：只看主版本号，忽略 v 前缀和 -buildN 后缀。 */
fun isNewerVersion(tag: String, current: String): Boolean {
    fun parts(s: String) = s.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(tag)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (diff != 0) return diff > 0
    }
    return false
}
