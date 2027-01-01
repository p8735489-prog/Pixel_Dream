package io.inkrealm.app.engine

import io.inkrealm.app.i18n.tr
import android.content.Context
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** DiT 引擎（libdit_engine.so）首次使用时下载；DSP 端的 skel 文件随 APK 打包。 */
object DitEngine {
    private const val TAG_DIR = "dit-engine-abi114-next16"
    private const val URL = "https://github.com/AbrahamPaulJ/nightmare-mobile/releases/download/$TAG_DIR/$TAG_DIR.zip"
    /** GitHub 连不上时的备用源：同一个压缩包。版本必须和 upstream.lock 的引擎核心一起换，否则报 ABI mismatch。 */
    private const val HF_URL = "https://huggingface.co/AbrahamPJ/nightmare-dit-engine/resolve/main/$TAG_DIR.zip"
    private const val ZIP_BYTES = 23_619_209L
    private const val SO_BYTES = 56_814_576L
    private const val SHA = "cb70b1868bda32b90e68d66075646241d4963596fffca3d43dcc5a24f5d416bd"
    private const val FILE = "libdit_engine.so"

    /** 当前版本的引擎是否已经下载好。 */
    fun ready(dir: File): Boolean = File(dir, FILE).length() == SO_BYTES

    suspend fun prepare(context: Context, dir: File, onStatus: (String) -> Unit) {
        // skel 必须和引擎配套，每次覆盖，避免升级后残留旧版本
        val skels = context.assets.list("ditlibs").orEmpty()
        if (skels.isEmpty()) throw IOException(tr("APK 里缺少 DiT 的 DSP 文件，请用 GitHub Actions 构建"))
        for (name in skels) {
            val out = File(dir, name)
            context.assets.open("ditlibs/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
            out.setReadable(true, false)
        }
        val engine = File(dir, FILE)
        // 长度对得上还不够：老版本中断后续传会留下一个全零的完整文件
        if (engine.length() == SO_BYTES && !Downloader.looksBlank(engine)) return
        val zip = File(dir, "$TAG_DIR.zip")
        // 清掉旧版本引擎留下的压缩包和半成品
        dir.listFiles { f -> f.name.startsWith("dit-engine-") && !f.name.startsWith(TAG_DIR) }?.forEach { it.delete() }
        val report: (Long) -> Unit = { onStatus(tr("下载 DiT 引擎 {0}%", it * 100 / ZIP_BYTES)) }
        try {
            Downloader.fetch(URL, zip, ZIP_BYTES, SHA, report)
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            Downloader.fetch(HF_URL, zip, ZIP_BYTES, SHA, report)
        }
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (File(entry.name).name == FILE) {
                    val part = File(dir, "$FILE.part")
                    part.outputStream().use { input.copyTo(it) }
                    if (part.length() != SO_BYTES || !part.renameTo(engine)) throw IOException(tr("DiT 引擎解压失败"))
                }
            }
        }
        zip.delete()
        if (engine.length() != SO_BYTES) throw IOException(tr("压缩包里没有 DiT 引擎"))
        engine.setExecutable(true, false)
    }
}
