package io.inkrealm.app.engine

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 下载等后台任务的诊断记录，写进文件，重启后仍能导出。 */
object DiagLog {
    private const val KEEP = 300
    private val lines = ArrayDeque<String>()
    private var file: File? = null

    @Synchronized
    fun attach(target: File) {
        if (file != null) return
        file = target
        runCatching { if (target.isFile) target.readLines().takeLast(KEEP).asReversed().forEach(lines::addFirst) }
        runCatching { target.writeText(lines.joinToString("") { it + "\n" }) }
    }

    @Synchronized
    fun add(text: String) {
        val line = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date()) + " " + text.replace('\n', ' ')
        lines.addLast(line)
        while (lines.size > KEEP) lines.removeFirst()
        runCatching { file?.appendText(line + "\n") }
    }

    /** 异常类型、信息、原因和出错位置（只留本应用的代码行）。 */
    fun describe(e: Throwable): String = buildString {
        append(e.javaClass.simpleName).append(": ").append(e.message)
        e.cause?.let { append(" <- ").append(it.javaClass.simpleName).append(": ").append(it.message) }
        e.stackTrace.filter { it.className.startsWith("io.inkrealm") }.take(4).forEach {
            append(" @ ").append(it.fileName).append(':').append(it.lineNumber)
        }
    }

    /** 去掉查询参数，避免把下载签名写进日志。 */
    fun url(u: String): String = u.substringBefore('?')

    @Synchronized
    fun text(): String = lines.joinToString("\n").ifEmpty { "-" }
}
