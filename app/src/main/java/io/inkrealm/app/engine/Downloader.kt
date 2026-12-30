package io.inkrealm.app.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay

import io.inkrealm.app.i18n.tr
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 支持断点续传的多线程下载器。国内网络可以把 mirror 设为 true 走 hf-mirror.com。
 *
 * 进度只认"标记文件"，绝不认 `.part` 的长度：并发模式一开始就把 `.part` 撑到目标大小，
 * 中断后再用长度判断"下完了"，会得到一个**全零的完整文件**（0.4.1 的 bug，模型直接坏掉）。
 * 每一段把已写字节数记在 `<part>.<起始偏移>` 里，单线程模式记在 `<part>.single` 里，
 * 全部对上了才算完成；没对上就保留标记，下次从断点继续。
 */
object Downloader {
    @Volatile var mirror = false

    /** 并发下载线程数。单个连接常被限速，多连接能显著提速。 */
    @Volatile var threads = 16

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pool = Dispatchers.IO.limitedParallelism(512)   // 默认的 IO 池只有 64 个线程

    /** 单线程模式的进度标记；并发模式的标记是 `<part>.<起始偏移>`。 */
    private const val SINGLE = ".single"

    /** 服务端忽略了 Range（返回 200）：这一段不能按偏移写，只能整文件单线程重来。 */
    private val lastReport = AtomicLong(0L)

    private class HttpError(val code: Int) : IOException(tr("下载失败：HTTP {0}", code))

    /** 服务端忽略了 Range。 */
    private class RangeIgnored : IOException(tr("服务端不支持分段下载"))

    suspend fun fetch(
        url: String,
        dest: File,
        bytes: Long,
        sha256: String? = null,
        onProgress: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        // 暂停时立刻掐断连接：阻塞中的读取不会响应协程取消
        val conns: MutableSet<HttpURLConnection> = ConcurrentHashMap.newKeySet()
        val watcher = launch {
            try { awaitCancellation() } finally { conns.forEach { runCatching { it.disconnect() } } }
        }
        try {
            // 服务器临时出错（429/5xx）时等一会儿重试；最后一次换到另一个抱抱脸源
            var attempt = 0
            while (true) {
                val useMirror = mirror != (attempt >= 3)
                DiagLog.add("下载开始 ${dest.name} 大小=$bytes 线程=$threads 镜像=$useMirror ${DiagLog.url(url)}")
                try {
                    fetchFile(url, dest, bytes, sha256, onProgress, conns, useMirror)
                    DiagLog.add("下载完成 ${dest.name}")
                    break
                } catch (e: HttpError) {
                    coroutineContext.ensureActive()
                    DiagLog.add("服务器返回 HTTP ${e.code} ${dest.name} 第${attempt + 1}次")
                    if (!(e.code == 429 || e.code in 500..599) || ++attempt > 3) throw e
                    delay(2000L * attempt)
                }
            }
        } catch (e: IOException) {
            coroutineContext.ensureActive()   // 掐线引发的异常按取消处理，不算下载失败
            val part = File(dest.path + ".part")
            DiagLog.add("下载失败 ${dest.name} 已有=${if (part.isFile) segmentBytesOnDisk(part, bytes) else 0}/$bytes ${DiagLog.url(url)} ${DiagLog.describe(e)}")
            throw e
        } finally {
            watcher.cancel()
        }
    }

    private suspend fun fetchFile(
        url: String,
        dest: File,
        bytes: Long,
        sha256: String?,
        onProgress: (Long) -> Unit,
        conns: MutableSet<HttpURLConnection>,
        useMirror: Boolean,
    ) {
        // 长度对得上的成品直接用；但全零的壳（老版本留下的坏档）必须重下
        if (dest.isFile && dest.length() == bytes && !looksBlank(dest)) return
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val real = if (useMirror) url.replace("https://huggingface.co/", "https://hf-mirror.com/") else url
        if (part.isFile && part.length() > bytes) reset(part)

        // 续传沿用上次的分段数（中途改了线程数也能接上）；已有分段进度时不再探测，探测失败不能清掉进度
        val saved = markerValue(layoutMarker(part)).toInt()
        val resuming = part.isFile && saved > 1
        val chunks = if (resuming) saved else chunkCount(bytes)
        var bySegments = false
        if (chunks > 1 && (resuming || segmentMarkers(part).isNotEmpty() || supportsRange(real))) {
            try {
                parallel(real, part, bytes, chunks, onProgress, conns)
                bySegments = true
            } catch (e: RangeIgnored) {
                reset(part)   // 服务端这次不认 Range：丢掉分段进度，整文件单线程重来
            }
        }
        coroutineContext.ensureActive()   // 掐线后读取可能正常返回 -1：这是暂停，不是文件不完整
        if (bySegments) {
            // 大小和每段的进度都要对上：截断的下载绝不能当成品
            if (!segmentsDone(part, bytes, chunks)) {
                throw IOException(tr("文件不完整（分段进度 {0}/{1}），请重试继续下载", segmentBytes(part, bytes, chunks), bytes))
            }
        } else {
            if (segmentMarkers(part).isNotEmpty()) reset(part)   // 分段进度和单线程进度不能混用
            singleStream(real, part, bytes, onProgress, conns)
            coroutineContext.ensureActive()
            if (part.length() != bytes || markerValue(singleMarker(part)) != bytes) {
                throw IOException(tr("文件不完整（{0}/{1}），请重试继续下载", part.length(), bytes))
            }
        }
        if (sha256 != null) {
            if (hash(part) != sha256) {
                reset(part)
                throw IOException(tr("{0} 校验失败，请重新下载", dest.name))
            }
        } else if (looksBlank(part)) {
            // 模型文件没有哈希可对，至少别把全零的壳当成品
            reset(part)
            throw IOException(tr("{0} 下载到的是全零文件，已丢弃，请重新下载", dest.name))
        }
        if (!part.renameTo(dest)) {
            if (!(dest.exists() && dest.delete() && part.renameTo(dest))) throw IOException(tr("无法保存 {0}", dest.name))
        }
        clearMarkers(part)
    }

    /** 分块并发下载。每段独立记录进度，中断后只补没下完的段。 */
    private suspend fun parallel(
        url: String,
        part: File,
        bytes: Long,
        chunks: Int,
        onProgress: (Long) -> Unit,
        conns: MutableSet<HttpURLConnection>,
    ) = coroutineScope {
        // 先把文件撑到目标大小，各段按偏移直接写入（从此文件长度不代表进度）
        RandomAccessFile(part, "rw").use { if (it.length() < bytes) it.setLength(bytes) }
        layoutMarker(part).writeText(chunks.toString())
        // 续传时进度条直接从上次的位置开始
        val done = AtomicLong(segmentBytes(part, bytes, chunks))
        onProgress(done.get())

        // 分段数多于线程数：线程下完一段就领下一段，后期不会只剩几条慢连接在拖
        val next = AtomicInteger(0)
        val jobs = List(minOf(threads.coerceIn(1, 512), chunks)) {
            async(pool) {
                while (true) {
                    val i = next.getAndIncrement()
                    if (i >= chunks) break
                    val range = segment(bytes, chunks, i) ?: continue
                    // 连接太多时服务器可能回 429/503 或掐线：等一会儿从断点重试
                    var attempt = 0
                    while (true) {
                        try {
                            downloadSegment(url, part, range.first, range.last, done, onProgress, conns)
                            break
                        } catch (e: RangeIgnored) {
                            throw e
                        } catch (e: IOException) {
                            coroutineContext.ensureActive()
                            DiagLog.add("分段 $i/$chunks 出错 第${attempt + 1}次 ${DiagLog.describe(e)}")
                            if (++attempt > 5) throw e
                            delay(1000L * attempt)
                        }
                    }
                }
            }
        }
        jobs.awaitAll()
        onProgress(done.get())
    }

    /** 下载 [start, end] 这一段。已有数据从本地续上，不重复请求。 */
    private suspend fun downloadSegment(
        url: String,
        part: File,
        start: Long,
        end: Long,
        done: AtomicLong,
        onProgress: (Long) -> Unit,
        conns: MutableSet<HttpURLConnection>,
    ) {
        val need = end - start + 1
        // 每段一个进度标记文件，记录这一段已下多少字节
        val marker = File(part.path + ".$start")
        var have = markerValue(marker)
        if (have > need) {
            marker.delete()
            have = 0L
        }
        if (have == need) return
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 20_000   // 卡死的连接尽快换掉，重试从断点接上
            setRequestProperty("Range", "bytes=${start + have}-$end")
        }
        var written = 0L
        var saved = 0L
        conns.add(conn)
        try {
            coroutineContext.ensureActive()
            val code = conn.responseCode
            // 206 才是分段响应；200 说明服务端忽略了 Range，整段从头写会盖掉别人的数据
            if (code == 200) throw RangeIgnored()
            if (code != 206) throw HttpError(code)
            conn.inputStream.use { input ->
                RandomAccessFile(part, "rw").use { raf ->
                    raf.seek(start + have)
                    val buf = ByteArray(1 shl 16)
                    try {
                        // 绝不多写：越过 end 会踩到下一段的地盘
                        while (written < need - have) {
                            coroutineContext.ensureActive()   // 支持取消
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), need - have - written).toInt())
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            written += n
                            done.addAndGet(n.toLong())
                            // 边下边记：App 被系统杀掉也只丢最后 1MB
                            if (written - saved >= 1L shl 20) {
                                saved = written
                                marker.writeText((have + written).toString())
                            }
                            // 几百个线程一起回调会卡界面：100ms 报一次
                            val now = System.currentTimeMillis()
                            val last = lastReport.get()
                            if (now - last >= 100 && lastReport.compareAndSet(last, now)) onProgress(done.get())
                        }
                    } finally {
                        runCatching { raf.fd.sync() }   // 标记不能比磁盘上的数据多
                    }
                }
            }
        } finally {
            conns.remove(conn)
            // 正常下完的连接留给下一段复用，只有中途退出才断开
            if (have + written < need) conn.disconnect()
            // 落盘这一段已完成长度，下次从这里续；流提前结束也记下来，不丢已下的部分
            if (have + written > 0) runCatching { marker.writeText((have + written).toString()) }
        }
    }

    /** 单线程兜底：小文件，或服务端不支持 Range。 */
    private suspend fun singleStream(
        url: String,
        part: File,
        bytes: Long,
        onProgress: (Long) -> Unit,
        conns: MutableSet<HttpURLConnection>,
    ) {
        val marker = singleMarker(part)
        var have = markerValue(marker)
        // 标记和文件必须一致，否则宁可从头来
        when {
            !part.isFile -> { marker.delete(); have = 0L }
            part.length() < have -> { part.delete(); marker.delete(); have = 0L }
            part.length() > have -> RandomAccessFile(part, "rw").use { it.setLength(have) }
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        var written = 0L
        var saved = 0L
        conns.add(conn)
        try {
            coroutineContext.ensureActive()
            val code = conn.responseCode
            if (code != 200 && code != 206) throw HttpError(code)
            if (code == 200 && have > 0) {   // 服务端忽略了 Range：整文件重下
                RandomAccessFile(part, "rw").use { it.setLength(0) }
                have = 0L
            }
            conn.inputStream.use { input ->
                RandomAccessFile(part, "rw").use { raf ->
                    raf.seek(have)
                    val buf = ByteArray(1 shl 16)
                    try {
                        while (written < bytes - have) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), bytes - have - written).toInt())
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            written += n
                            if (written - saved >= 1L shl 20) {
                                saved = written
                                marker.writeText((have + written).toString())
                            }
                            onProgress(have + written)
                        }
                    } finally {
                        runCatching { raf.fd.sync() }
                    }
                }
            }
        } finally {
            conns.remove(conn)
            conn.disconnect()
            if (have + written > 0) runCatching { marker.writeText((have + written).toString()) }
        }
    }

    /**
     * 采样判断整文件是不是全零：并发模式会把 `.part` 撑到目标大小，中断后它就是一个全零的完整文件。
     * 真实的模型文件不可能 64 个采样块全是 0，所以这个判断不会误伤好文件。
     */
    fun looksBlank(file: File): Boolean {
        val len = file.length()
        if (len <= 0L) return true
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val buf = ByteArray(1 shl 12)
                for (i in 0 until 64) {
                    raf.seek((len - buf.size).coerceAtLeast(0L) * i / 63)
                    val n = raf.read(buf)
                    for (j in 0 until n) if (buf[j] != 0.toByte()) return false
                }
                true
            }
        }.getOrDefault(false)
    }

    /** 小于 4MB 的文件没必要分块。 */
    private fun chunkCount(bytes: Long): Int {
        if (bytes < 4L shl 20) return 1
        val workers = threads.coerceIn(1, 512).toLong()
        if (workers == 1L) return 1
        // 大文件约 4MB 一段（最多 4096 段），且每段至少 1MB
        return minOf(maxOf(workers, bytes shr 22), bytes shr 20, 4096L).toInt()
    }

    /** 第 i 段的 [起始, 结束] 闭区间；越界返回 null。 */
    private fun segment(bytes: Long, chunks: Int, i: Int): LongRange? {
        val seg = (bytes + chunks - 1) / chunks
        val start = i * seg
        val end = minOf(start + seg, bytes) - 1
        return if (start > end) null else start..end
    }

    /** 每一段都记满了、文件大小也对得上，才算下完。 */
    private fun segmentsDone(part: File, bytes: Long, chunks: Int): Boolean {
        if (!part.isFile || part.length() != bytes) return false
        for (i in 0 until chunks) {
            val range = segment(bytes, chunks, i) ?: continue
            if (markerValue(File(part.path + ".${range.first}")) != range.last - range.first + 1) return false
        }
        return true
    }

    /** 各段已下字节数之和（给报错信息用）。 */
    private fun segmentBytes(part: File, bytes: Long, chunks: Int): Long =
        (0 until chunks).sumOf { i ->
            segment(bytes, chunks, i)?.let { r ->
                minOf(markerValue(File(part.path + ".${r.first}")), r.last - r.first + 1)
            } ?: 0L
        }

    /** 日志用：按进度标记算出已下字节数。 */
    private fun segmentBytesOnDisk(part: File, bytes: Long): Long {
        val chunks = markerValue(layoutMarker(part)).toInt()
        return if (chunks > 1) segmentBytes(part, bytes, chunks) else markerValue(singleMarker(part))
    }

    private fun layoutMarker(part: File): File = File(part.path + ".layout")

    private fun singleMarker(part: File): File = File(part.path + SINGLE)

    private fun segmentMarkers(part: File): List<File> =
        part.parentFile?.listFiles { f -> f.name.startsWith(part.name + ".") && f.name != part.name + SINGLE }
            ?.toList().orEmpty()

    private fun clearMarkers(part: File) {
        (segmentMarkers(part) + singleMarker(part)).forEach { it.delete() }
    }

    /** 丢掉半成品和它的进度标记：标记留着而文件没了，下次会往一个空洞文件里续传。 */
    private fun reset(part: File) {
        part.delete()
        clearMarkers(part)
    }

    /** 标记文件里记的字节数；读不出来就当 0（宁可重下，也不能按错的偏移续）。 */
    private fun markerValue(marker: File): Long =
        if (!marker.isFile) 0L else marker.readText().trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L

    /** 探测服务端是否支持 Range 请求。 */
    private fun supportsRange(url: String): Boolean = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "HEAD"
        }
        try {
            conn.responseCode in 200..299 &&
                conn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    private fun hash(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
