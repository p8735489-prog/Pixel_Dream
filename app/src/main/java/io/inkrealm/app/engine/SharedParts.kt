package io.inkrealm.app.engine

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * 配套文件（文本编码器、分词器、VAE）只存一份：放在 pool 里，各模型目录用软链接指过去。
 * 安卓应用不能建硬链接，所以用软链接。同一个下载地址且大小一致才算同一个文件。
 */
class SharedParts(private val root: File, private val pool: File) {
    private fun entry(url: String, bytes: Long): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(pool, "${hash}_$bytes")
    }

    private fun isLink(file: File) = Files.isSymbolicLink(file.toPath())

    /** 已经有这个文件就链接到 target 并返回 true。[sameUrl] 用来认出以前下载在模型目录里的同一个文件。 */
    fun reuse(url: String, bytes: Long, target: File, sameUrl: (dir: String, name: String) -> String?): Boolean {
        if (bytes <= 0) return false
        val shared = entry(url, bytes)
        if (shared.length() != bytes) {
            val owner = root.listFiles().orEmpty().map { File(it, target.name) }.firstOrNull {
                it != target && !isLink(it) && it.length() == bytes && sameUrl(it.parentFile!!.name, it.name) == url
            } ?: return false
            adopt(url, bytes, owner)
            if (shared.length() != bytes) return false
        }
        target.delete()
        Files.createSymbolicLink(target.toPath(), shared.absoluteFile.toPath())
        return true
    }

    /** 把刚下好的文件收进 pool，原处换成链接。 */
    fun adopt(url: String, bytes: Long, file: File) {
        if (bytes <= 0 || isLink(file) || file.length() != bytes) return
        val shared = entry(url, bytes)
        pool.mkdirs()
        if (shared.length() != bytes) {
            shared.delete()
            if (!file.renameTo(shared)) return
        } else file.delete()
        Files.createSymbolicLink(file.toPath(), shared.absoluteFile.toPath())
    }

    /** 删掉已经没有任何模型引用的文件。 */
    fun prune() {
        val used = root.listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }
            .filter(::isLink).map { Files.readSymbolicLink(it.toPath()).toFile().name }.toSet()
        pool.listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
    }

    fun bytes(): Long = pool.listFiles().orEmpty().sumOf { it.length() }
}
