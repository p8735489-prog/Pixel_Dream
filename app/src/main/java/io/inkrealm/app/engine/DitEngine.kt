package io.inkrealm.app.engine

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** DiT 引擎（libdit_engine.so）首次使用时下载；DSP 端的 skel 文件随 APK 打包。 */
object DitEngine {
    private const val TAG_DIR = "dit-engine-abi111-npufail105"
    private const val URL = "https://github.com/AbrahamPaulJ/nightmare-mobile/releases/download/$TAG_DIR/$TAG_DIR.zip"
    private const val ZIP_BYTES = 23_341_563L
    private const val SO_BYTES = 56_273_488L
    private const val SHA = "5dc7794c7c5f68b7fd7f04a5f632ed353091c8f6fbcb76bc5f222357c87c94cd"
    private const val FILE = "libdit_engine.so"

    suspend fun prepare(context: Context, dir: File, onStatus: (String) -> Unit) {
        // skel 必须和引擎配套，每次覆盖，避免升级后残留旧版本
        val skels = context.assets.list("ditlibs").orEmpty()
        if (skels.isEmpty()) throw IOException("APK 里缺少 DiT 的 DSP 文件，请用 GitHub Actions 构建")
        for (name in skels) {
            val out = File(dir, name)
            context.assets.open("ditlibs/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
            out.setReadable(true, false)
        }
        val engine = File(dir, FILE)
        // 长度对得上还不够：老版本中断后续传会留下一个全零的完整文件
        if (engine.length() == SO_BYTES && !Downloader.looksBlank(engine)) return
        val zip = File(dir, "$TAG_DIR.zip")
        Downloader.fetch(URL, zip, ZIP_BYTES, SHA) { onStatus("下载 DiT 引擎 ${it * 100 / ZIP_BYTES}%") }
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (File(entry.name).name == FILE) {
                    val part = File(dir, "$FILE.part")
                    part.outputStream().use { input.copyTo(it) }
                    if (part.length() != SO_BYTES || !part.renameTo(engine)) throw IOException("DiT 引擎解压失败")
                }
            }
        }
        zip.delete()
        if (engine.length() != SO_BYTES) throw IOException("压缩包里没有 DiT 引擎")
        engine.setExecutable(true, false)
    }
}
