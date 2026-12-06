package io.inkrealm.app.convert

import java.io.EOFException
import java.io.InputStream

/**
 * 转换流程里共用的小工具：取消标记，以及流上的"读满 / 跳过恰好 N 字节"。
 *
 * ⚠ [ModelInstaller.Cancelled] 故意**不是** `IOException`：下载失败和用户取消要分开报，
 * 取消不能被当成"下载坏了"去重试。
 */
object ModelInstaller {

    /** 用户取消（协程被取消）时抛出，由调用方识别后静默收尾。 */
    class Cancelled : RuntimeException("cancelled")
}

/** 读到 [count] 字节为止，返回实际读到的数量；流提前结束则返回更小的值。 */
internal fun InputStream.readUpTo(buf: ByteArray, off: Int = 0, count: Int = buf.size - off): Int {
    var got = 0
    while (got < count) {
        val n = read(buf, off + got, count - got)
        if (n < 0) break
        got += n
    }
    return got
}

/** 跳过恰好 [count] 字节；流不够长就抛 [EOFException]（不依赖 [InputStream.skip] 的返回值）。 */
internal fun InputStream.skipExactly(count: Long) {
    var left = count
    val scratch = ByteArray(1 shl 16)
    while (left > 0) {
        val want = minOf(scratch.size.toLong(), left).toInt()
        val n = read(scratch, 0, want)
        if (n < 0) throw EOFException("the file ends where $count bytes were to be skipped")
        left -= n
    }
}
