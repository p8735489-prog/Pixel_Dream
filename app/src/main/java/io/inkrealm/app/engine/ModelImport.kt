package io.inkrealm.app.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.inkrealm.app.convert.AnimaGguf
import io.inkrealm.app.convert.Fp8Widen
import io.inkrealm.app.convert.GgufWiden
import io.inkrealm.app.convert.Int8Gguf
import io.inkrealm.app.convert.IrisGguf
import io.inkrealm.app.convert.MossGguf
import io.inkrealm.app.convert.MxFp8Gguf
import io.inkrealm.app.convert.SafetensorsGguf
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.Inspect
import io.inkrealm.app.core.OpenStore
import io.inkrealm.app.i18n.tr
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** 已拷进临时目录、等待安装的导入。family 为 null 表示 DiT 但认不出家族。 */
data class StagedImport(
    val id: String, val dir: File, val dit: Boolean,
    val family: DitFamily?, val companion: String?,
    /** 可在本机量化的权重精度（F16 / BF16 / F32）；其它情况为 null。 */
    val precision: String?,
    /** 用户给的就是 GGUF（不是本机转换出来的）。 */
    val gguf: Boolean = false,
)

/** 统一的模型导入：zip、safetensors、gguf 都走这里，先暂存识别，再安装。 */
class ModelImport(private val context: Context) {
    private val root = File(context.filesDir, "models").apply { mkdirs() }

    private fun nameOf(uri: Uri): String = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "model.zip"

    suspend fun stage(uri: Uri): StagedImport = withContext(Dispatchers.IO) {
        val name = nameOf(uri)
        val id = name.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_')
        if (id.isEmpty()) throw IOException(tr("文件名无法使用"))
        if (File(root, "$id/type.txt").isFile) throw IOException(tr("已经有同名模型：{0}", id))
        if (DitCatalog.byId(id) != null || Catalog.byId(id) != null) throw IOException(tr("这个名字和商店里的模型冲突了"))
        fun open() = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("无法打开该文件"))
        val magic = ByteArray(4).also { b -> open().use { java.io.DataInputStream(it).readFully(b) } }.decodeToString()
        val tmp = File(root, "$id.tmp").apply { deleteRecursively(); mkdirs() }
        var done = false
        try {
            if (magic.startsWith("PK")) open().use { unzip(it, tmp) }
            else {
                val target = File(tmp, if (magic == "GGUF") "dit.gguf" else "dit.safetensors")
                open().use { input -> target.outputStream().use { copy(input, it) } }
            }
            inspect(id, tmp).also { done = true }
        } finally {
            if (!done) tmp.deleteRecursively()
        }
    }

    private suspend fun copy(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(1 shl 20)
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            if (root.usableSpace < 300_000_000L) throw IOException(tr("存储空间不足"))
            output.write(buffer, 0, n)
        }
    }

    private suspend fun unzip(input: java.io.InputStream, dir: File) {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                // 只取文件名，丢掉路径，防止恶意压缩包写到目录外面
                val base = File(entry.name).name
                if (base == "." || base == ".." || base == "type.txt") continue
                File(dir, base).outputStream().use { copy(zip, it) }
            }
        }
    }

    private fun inspect(id: String, dir: File): StagedImport {
        val gguf = File(dir, "dit.gguf")
        val st = File(dir, "dit.safetensors")
        if (!gguf.isFile && !st.isFile) {
            if (Catalog.detectType(dir.list().orEmpty().toSet()) == null) {
                throw IOException(tr("认不出的模型：支持 DiT（safetensors、GGUF 或 zip）和 Local Dream 格式 zip"))
            }
            return StagedImport(id, dir, false, null, null, null)
        }
        val tensors = if (gguf.isFile) {
            Inspect.ggufTensors(gguf)?.toMap() ?: throw IOException(tr("无法读取模型文件头"))
        } else {
            val header = DitImport.safetensorsHeader(st) ?: throw IOException(tr("无法读取模型文件头"))
            DitImport.chromaProblem(header)?.let { throw IOException(it) }
            OpenStore.safetensors(header)
        }
        if (tensors.keys.any { "lora_" in it }) throw IOException(tr("这是 LoRA，请在 LoRA 页面导入"))
        val marked = DitImport.familyOf(dir)
        val found = try {
            OpenStore.detect(tensors)
        } catch (e: OpenStore.Rejected) {
            throw IOException(tr(e.message.orEmpty()))
        }
        val family = marked ?: found?.first
        val companion = found?.takeIf { it.first == family }?.second ?: family?.let(::companionOf)
        val wide = setOf("F16", "BF16", "F32")
        // 和噩梦一致：只有 MOSS、Iris、Anima 有经过验证的量化规则，其它家族保持原精度（乱量化会出重影、糊图）
        val quantizable = family == DitFamily.MOSS || family == DitFamily.IRIS ||
            (family == DitFamily.ANIMA_DIT && AnimaGguf.converts(DitImport.safetensorsHeader(st).orEmpty()))
        val precision = if (!gguf.isFile && quantizable && tensors.values.all { it.dtype in wide || it.dtype == "U8" }) {
            Inspect.precision(dir)?.takeIf { it in wide }
        } else null
        return StagedImport(id, dir, true, family, companion, precision, gguf.isFile)
    }

    fun companionOf(family: DitFamily): String? = DitCatalog.all.firstOrNull { it.family == family.family }?.id

    /** 按需转换权重，并把暂存目录装到正式位置。DiT 缺的配套文件由调用方随后下载。 */
    suspend fun install(staged: StagedImport, toQ8: Boolean, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = staged.dir
        val ctx = coroutineContext
        val st = File(dir, "dit.safetensors")
        if (staged.dit && st.isFile) {
            val header = DitImport.safetensorsHeader(st).orEmpty()
            if (MxFp8Gguf.converts(header)) {
                // 引擎读不了 mxfp8 的分块缩放，必须先转成 Q8
                if (root.usableSpace < st.length() * 3 / 2) throw IOException(tr("存储空间不足"))
                MxFp8Gguf.convertStream({ st.inputStream() }, File(dir, "dit.gguf"), staged.family, { _, a, b -> onProgress(a.toFloat() / b.coerceAtLeast(1)) }, { !ctx.isActive })
                st.delete()
            } else if (Int8Gguf.converts(header)) {
                // int8 本身就是量化权重，直接转成 Q8，不询问
                if (root.usableSpace < st.length() * 3 / 2) throw IOException(tr("存储空间不足"))
                Int8Gguf.convert(st, File(dir, "dit.gguf"), staged.family, { a, b -> onProgress(a.toFloat() / b) }, { !ctx.isActive })
                st.delete()
            } else if (toQ8 && staged.precision != null) {
                if (root.usableSpace < st.length()) throw IOException(tr("存储空间不足"))
                val rule = when {
                    staged.family == DitFamily.MOSS -> MossGguf.rule
                    staged.family == DitFamily.IRIS -> IrisGguf.rule
                    else -> AnimaGguf.rule
                }
                SafetensorsGguf.convert(st, File(dir, "dit.gguf"), rule, { a, b -> onProgress(a.toFloat() / b) }, { !ctx.isActive })
                st.delete()
            } else if ("\"F8_" in header) {
                // fp8：非矩阵乘的张量要提升精度，否则引擎启动时崩
                val out = File(dir, "dit.safetensors.part")
                st.inputStream().buffered().use { input ->
                    out.outputStream().buffered().use { output ->
                        Fp8Widen.copy(input, output, { onProgress(it.toFloat() / st.length()) }, { !ctx.isActive })
                    }
                }
                if (!out.renameTo(st)) throw IOException(tr("无法安装模型"))
            }
        }
        val gguf = File(dir, "dit.gguf")
        if (staged.dit && !st.isFile && gguf.isFile && staged.gguf) {
            // 量化 GGUF 里不走矩阵乘的张量要还原成 BF16，否则引擎读错
            if (root.usableSpace < gguf.length() * 3) throw IOException(tr("存储空间不足"))
            val out = File(dir, "dit.gguf.part")
            val length = gguf.length().coerceAtLeast(1)
            gguf.inputStream().buffered().use { input ->
                out.outputStream().buffered().use { output ->
                    GgufWiden.copy(input, output, staged.family, { onProgress(it.toFloat() / length) }, { !ctx.isActive })
                }
            }
            if (!out.renameTo(gguf)) throw IOException(tr("无法安装模型"))
        }
        if (!staged.dit) {
            val type = Catalog.detectType(dir.list().orEmpty().toSet()) ?: throw IOException(tr("无法安装模型"))
            File(dir, "type.txt").writeText(type.flag)
        }
        val dst = File(root, staged.id)
        // 上次配套文件没下完时目录已经在了，保留已下好的部分
        if (dst.isDirectory) {
            val stale = if (File(dir, "dit.gguf").isFile) "dit.safetensors" else if (File(dir, "dit.safetensors").isFile) "dit.gguf" else null
            stale?.let { File(dst, it).delete() }
            dir.listFiles().orEmpty().forEach { f ->
                val target = File(dst, f.name)
                target.delete()
                if (!f.renameTo(target)) throw IOException(tr("无法安装模型"))
            }
            dir.deleteRecursively()
        } else if (!dir.renameTo(dst)) throw IOException(tr("无法安装模型"))
        dst
    }
}
