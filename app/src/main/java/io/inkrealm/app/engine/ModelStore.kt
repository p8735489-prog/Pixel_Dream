package io.inkrealm.app.engine

import kotlinx.coroutines.ensureActive

import io.inkrealm.app.i18n.tr
import android.content.Context
import android.net.Uri
import io.inkrealm.app.convert.MossGguf
import io.inkrealm.app.convert.converterFor
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import io.inkrealm.app.core.RemoteFile
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.Chip
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.DitSpec
import io.inkrealm.app.core.buildFor
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.core.ModelSpec
import io.inkrealm.app.core.UpscalerCatalog
import io.inkrealm.app.core.UpscalerSpec
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledModel(
    val id: String,
    val label: String,
    val type: EngineType,
    val dir: File,
    val prompt: String,
    val negative: String,
    val steps: Int,
    val cfg: Float,
    val sampler: String,
) {
    val canImg2Img: Boolean
        get() = !type.isDit && (File(dir, "vae_encoder.bin").isFile || File(dir, "vae_encoder.mnn").isFile)
}

/** 扫描结果。type 为空表示不能导入，problem 说明原因。files 为“目标文件名 → 源文件路径”。 */
data class FoundModel(
    val name: String, val files: Map<String, String>,
    val type: EngineType?, val family: DitFamily?, val extra: DitImport.Extra,
    val installed: Boolean, val problem: String?,
)

/** models 为可识别情况，loras 为独立的 .safetensors 文件路径。 */
data class ScanResult(val models: List<FoundModel>, val loras: List<String>)

/** 模型目录管理。每个模型一个文件夹，里面的 type.txt 记录引擎类型（有它才算安装完成）。 */
class ModelStore(private val context: Context) {
    private val root = File(context.filesDir, "models").apply { mkdirs() }

    fun dirOf(id: String) = File(root, id)

    /** 有没有上次没下完的进度（按钮显示“继续下载”）。 */
    fun hasPartial(id: String, chip: Chip): Boolean {
        val dir = dirOf(id)
        if (dir.isDirectory && !File(dir, MARKER).isFile && !dir.list().isNullOrEmpty()) return true
        val zip = Catalog.byId(id)?.buildFor(chip)?.file ?: return false
        return File(cache, "$zip.part").isFile
    }
    private val cache = File(context.filesDir, "downloads").apply { mkdirs() }

    fun installed(): List<InstalledModel> = root.listFiles().orEmpty().mapNotNull { dir ->
        val marker = File(dir, MARKER)
        if (!marker.isFile) return@mapNotNull null
        val type = EngineType.fromFlag(marker.readText().trim()) ?: return@mapNotNull null
        val spec = Catalog.byId(dir.name)
        val dit = DitCatalog.byId(dir.name)
        // 导入的 DiT 没有清单，靠导入时写下的家族标记给默认参数
        val imported = if (dit == null && type.isDit) DitImport.familyOf(dir) else null
        val extra = if (imported != null) DitImport.extraOf(dir) else DitImport.Extra()
        // 导入的模型没有元数据，按类型给默认参数
        val turbo = type == EngineType.ANIMA
        InstalledModel(
            dir.name, spec?.label ?: dit?.label ?: dir.name, type, dir,
            spec?.prompt ?: "", spec?.negative ?: "",
            spec?.steps ?: dit?.steps ?: extra.steps ?: imported?.steps ?: if (turbo) 10 else 20,
            spec?.cfg ?: dit?.cfg ?: extra.cfg ?: imported?.cfg ?: if (turbo) 1f else 7f,
            spec?.sampler ?: imported?.sampler ?: if (type.isDit || turbo) "euler" else "dpm",
        )
    }.sortedBy { it.label }

    /**
     * 下载进度回调：已下载字节、文件总字节、当前文件序号（共几个）。
     * 单文件模型 fileIndex 恒为 0，DiT 多文件会递增。
     */
    suspend fun download(spec: ModelSpec, chip: Chip, onProgress: (Float) -> Unit) =
        download(spec, chip) { done, total, _, _ -> onProgress(done.toFloat() / total) }

    suspend fun download(
        spec: ModelSpec,
        chip: Chip,
        onProgress: (done: Long, total: Long, fileIndex: Int, fileCount: Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val build = spec.buildFor(chip) ?: throw IOException(tr("本机芯片不支持 {0}", spec.label))
        // 解压时压缩包和解压结果同时存在，需要约两倍多的空间
        if (root.usableSpace < build.bytes * 5 / 2) throw IOException(tr("存储空间不足"))
        val zip = File(cache, build.file)
        Downloader.fetch(spec.baseUrl + build.file, zip, build.bytes) { onProgress(it, build.bytes, 0, 1) }
        zip.inputStream().use { unpack(it, spec.id, spec.type) }
        zip.delete()
    }

    /** DiT 模型是一组独立文件，逐个下载；中断后已完成的文件会跳过。 */
    suspend fun downloadDit(spec: DitSpec, chip: Chip, ramBytes: Long, onProgress: (Float) -> Unit) =
        downloadDit(spec, chip, ramBytes) { done, total, _, _ -> onProgress(done.toFloat() / total) }

    suspend fun downloadDit(
        spec: DitSpec,
        chip: Chip,
        ramBytes: Long,
        onProgress: (done: Long, total: Long, fileIndex: Int, fileCount: Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val build = spec.buildFor(chip, ramBytes) ?: throw IOException(tr("本机不支持 {0}", spec.label))
        // 同一个包里两个文件同名会互相覆盖（FLUX.1 dev 曾带了两份 llm.gguf，T5 编码器被后下的那份删掉）
        val dup = build.files.groupBy { it.name }.filterValues { it.size > 1 }.keys
        if (dup.isNotEmpty()) throw IOException(tr("{0} 的文件清单有重名：{1}", spec.label, dup.joinToString("、")))
        val dir = File(root, spec.id).apply { mkdirs() }
        // 需要转换的文件先下源文件，转完删源文件，所以峰值空间 = 源文件 + 成品
        val size = { f: RemoteFile -> if (f.convert != null) f.sourceBytes else f.bytes }
        val total = build.files.sumOf(size)
        val have = build.files.sumOf { File(dir, it.name).length() }
        val peak = build.files.maxOf { if (it.convert != null) it.sourceBytes + (if (it.bytes > 0) it.bytes else it.sourceBytes) else it.bytes }
        if (root.usableSpace < total - have + peak + 500_000_000L) throw IOException(tr("存储空间不足"))
        var before = 0L
        val ctx = coroutineContext
        build.files.forEachIndexed { index, file ->
            val target = File(dir, file.name)
            // 同名同大小的文件（如 umT5 文本编码器）已在别的模型里时直接硬链接，不重复下载
            if (!target.exists() && file.convert == null && file.bytes > 1_000_000_000L) {
                root.listFiles().orEmpty().map { File(it, file.name) }.firstOrNull { it != target && it.length() == file.bytes }
                    ?.let { runCatching { java.nio.file.Files.createLink(target.toPath(), it.toPath()) } }
            }
            if (file.convert == null) {
                fetchWithFallback(file, target, file.bytes) { onProgress(before + it, total, index, build.files.size) }
            } else if (!target.isFile || (file.bytes > 0 && target.length() != file.bytes) || Downloader.looksBlank(target)) {
                val src = File(dir, file.name + ".src")
                fetchWithFallback(file, src, file.sourceBytes) { onProgress(before + it, total, index, build.files.size) }
                val conv = converterFor(file.convert) ?: throw IOException(tr("不认识的转换器 {0}", file.convert))
                val tmp = File(dir, file.name + ".tmp")
                try {
                    conv.run(src, tmp, { _, _ -> }, { !ctx.isActive })
                    if (file.bytes > 0 && tmp.length() != file.bytes) throw IOException(tr("转换结果大小不对（{0}/{1}）", tmp.length(), file.bytes))
                    if (!tmp.renameTo(target)) throw IOException(tr("无法保存 {0}", file.name))
                } finally {
                    tmp.delete()
                }
                src.delete()
            }
            before += size(file)
            onProgress(before, total, index, build.files.size)
        }
        File(dir, MARKER).writeText(spec.type.flag)
    }

    /** 主地址失败就换备用地址（TAEHV：先 Hugging Face，国内能走镜像，再回退 GitHub）；取消不算失败，不重试。 */
    private suspend fun fetchWithFallback(file: RemoteFile, dest: File, bytes: Long, onProgress: (Long) -> Unit) {
        try {
            Downloader.fetch(file.url, dest, bytes, null, onProgress)
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            val alt = file.fallbackUrl ?: throw e
            if (!coroutineContext.isActive) throw e
            Downloader.fetch(alt, dest, bytes, null, onProgress)
        }
    }

    /** 导入本地 zip（Local Dream / Nightmare 通用的模型打包格式）。 */
    suspend fun import(uri: Uri, name: String) = withContext(Dispatchers.IO) {
        val id = name.removeSuffix(".zip").replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_')
        if (id.isEmpty()) throw IOException(tr("文件名无法使用"))
        if (File(root, id).exists()) throw IOException(tr("已经有同名模型：{0}", id))
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("无法打开该文件"))
        input.use { unpack(it, id, null) }
    }

    /** 导入自定义 DiT 模型：文件布局和商店里的一样，但家族要用户自己选。 */
    suspend fun importDit(uri: Uri, name: String, family: DitFamily) = withContext(Dispatchers.IO) {
        val id = name.removeSuffix(".zip").replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_')
        if (id.isEmpty()) throw IOException(tr("文件名无法使用"))
        if (File(root, id).exists()) throw IOException(tr("已经有同名模型：{0}", id))
        if (DitCatalog.byId(id) != null) throw IOException(tr("这个名字和商店里的模型冲突了"))
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("无法打开该文件"))
        val tmp = File(root, "$id.tmp").apply { deleteRecursively(); mkdirs() }
        try {
            input.use { stream ->
                ZipInputStream(stream.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val base = File(entry.name).name
                        if (base == "." || base == ".." || base == MARKER || base == DitImport.MARKER) continue
                        File(tmp, base).outputStream().use { zip.copyTo(it, 1 shl 16) }
                    }
                }
            }
            val missing = DitImport.missing(tmp.list().orEmpty().toSet(), family)
            if (missing.isNotEmpty()) throw IOException(tr("这个包里缺少：{0}", missing.joinToString("、")))
            // Chroma 长得像 FLUX.2，不拦的话会拷完才在启动时崩
            File(tmp, "dit.safetensors").takeIf { it.isFile }?.let { f ->
                DitImport.safetensorsHeader(f)?.let { h -> DitImport.chromaProblem(h)?.let { throw IOException(it) } }
            }
            // 16/32 位 MOSS 在导入时转成 Q8_0：体积约减半，12 GB 机型也放得下
            val weights = File(tmp, "dit.safetensors")
            if (family == DitFamily.MOSS && weights.isFile && !File(tmp, "dit.gguf").isFile &&
                DitImport.safetensorsHeader(weights)?.let(MossGguf::converts) == true
            ) {
                if (tmp.usableSpace < weights.length() * 3 / 4) throw IOException(tr("存储空间不足"))
                val ctx = coroutineContext
                MossGguf.converter.run(weights, File(tmp, "dit.gguf"), { _, _ -> }, { !ctx.isActive })
                weights.delete()
            }
            File(tmp, MARKER).writeText(family.type.flag)
            DitImport.writeMarker(tmp, family)
            val dst = File(root, id).apply { deleteRecursively() }
            if (!tmp.renameTo(dst)) throw IOException(tr("无法安装模型"))
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** 扫描目录（目录本身就是模型也行）。读不到返回 null。 */
    fun scan(folder: String, source: FileSource): ScanResult? {
        val base = folder.trim().trimEnd('/')
        val children = source.list(base) ?: return null
        val isModel = children.any { it == MARKER || it == "tokenizer.json" || it.startsWith("unet") || it.startsWith("dit.") }
        val dirs = if (isModel) listOf(base) else children.filter { it.endsWith("/") }
            .map { it.dropLast(1) }.filterNot { NightmareImport.isAux(it) }.map { "$base/$it" }
        fun lorasIn(folder: String, names: List<String>) = names
            .filter { it.endsWith(".safetensors", true) && !it.startsWith("dit.") && !it.startsWith("vae.") }
            .map { "$folder/$it" }
        val loras = if (isModel) emptyList() else lorasIn(base, children) +
            if ("_loras/" in children) lorasIn("$base/_loras", source.list("$base/_loras").orEmpty()) else emptyList()
        val models = dirs.mapNotNull { dir -> inspect(dir, source) }
        return ScanResult(models.sortedBy { it.name }, loras)
    }

    private fun inspect(dir: String, source: FileSource): FoundModel? {
        val name = dir.substringAfterLast('/')
        val own = source.list(dir)?.filterNot { it.endsWith("/") } ?: return null
        if (own.isEmpty()) return null
        val files = NightmareImport.resolve(dir, own, source)
        fun text(file: String) = runCatching { source.open("$dir/$file").use { it.readBytes().decodeToString() } }.getOrNull()
        val marked = if (MARKER in own) text(MARKER)?.let { EngineType.fromFlag(it.trim()) } else null
        val json = if (DitImport.MARKER in own) text(DitImport.MARKER)?.let { raw ->
            runCatching { DitFamily.valueOf(org.json.JSONObject(raw).getString("family")) }.getOrNull()
        } else null
        val family = json ?: NightmareImport.familyOf(own.toSet())
        val catalog = DitCatalog.byId(name)
        val known = Catalog.byId(name)?.type ?: catalog?.type
        val detected = marked ?: known ?: family?.type ?: Catalog.detectType(files.keys)
        val required = family ?: catalog?.let { c -> DitFamily.entries.firstOrNull { it.family == c.family } }
        val missing = if (required != null) DitImport.missing(files.keys, required) else emptyList()
        val problem = when {
            missing.isNotEmpty() -> tr("缺少 {0}", missing.joinToString("、"))
            "dit.gguf" !in files && int8(files["dit.safetensors"], source) -> tr("int8 权重，引擎不支持")
            detected == null || (detected.isDit && family == null && catalog == null) -> tr("无法识别模型类型")
            else -> null
        }
        val extra = if (family != null && catalog == null) NightmareImport.extra(name, family, files.keys) else DitImport.Extra()
        return FoundModel(
            name, files, detected.takeIf { problem == null }, family, extra, File(root, name).let { dst -> dst.exists() && files.keys.all { it in SKIP || File(dst, it).exists() } }, problem,
        )
    }

    /** ComfyUI 的 int8 权重在文件头里带 comfy_quant 条目。 */
    private fun int8(path: String?, source: FileSource): Boolean = path != null && runCatching {
        source.open(path).use { input ->
            val data = java.io.DataInputStream(input)
            val length = java.lang.Long.reverseBytes(data.readLong())
            length in 2..(16L shl 20) &&
                "comfy_quant" in ByteArray(length.toInt()).also { data.readFully(it) }.decodeToString()
        }
    }.getOrDefault(false)

    /** reference=true 时只建软链接（源目录须为公共目录且不能删除）；否则复制到私有目录。 */
    suspend fun importFolder(found: FoundModel, source: FileSource, reference: Boolean) = withContext(Dispatchers.IO) {
        val type = found.type ?: return@withContext
        val dst = File(root, found.name)
        if (dst.exists()) {
            // 旧版本导入时漏掉了借用的零件：只补齐缺少的文件
            found.files.filterKeys { it !in SKIP && !File(dst, it).exists() }.forEach { (name, path) ->
                val part = File(dst, File(name).name + ".part")
                try {
                    source.open(path).use { input -> part.outputStream().use { input.copyTo(it, 1 shl 20) } }
                    if (!part.renameTo(File(dst, File(name).name))) throw IOException(tr("无法安装模型"))
                } finally {
                    part.delete()
                }
            }
            return@withContext
        }
        val tmp = File(root, found.name + ".tmp").apply { deleteRecursively(); mkdirs() }
        try {
            found.files.filterKeys { it != MARKER && it != DitImport.MARKER }.forEach { (name, path) ->
                coroutineContext.ensureActive()
                val target = File(tmp, File(name).name)
                if (reference) {
                    android.system.Os.symlink(path, target.path)
                } else {
                    source.open(path).use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(1 shl 20)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (root.usableSpace < 200_000_000L) throw IOException(tr("存储空间不足"))
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                }
            }
            File(tmp, MARKER).writeText(type.flag)
            found.family?.let { DitImport.writeMarker(tmp, it, found.extra) }
            if (!tmp.renameTo(dst)) throw IOException(tr("无法安装模型"))
        } finally {
            tmp.deleteRecursively()
        }
    }

    // ---- 超分模型：一个模型一个文件夹，里面只有一个 upscaler.bin ----

    fun upscalerDir(id: String): File = File(root, id)

    /** 引擎按路径打开超分模型：内置的是 upscaler.bin，导入的 ESRGAN 可能是 .pth / .safetensors。 */
    fun upscalerFile(id: String): File =
        UPSCALER_FILES.map { File(upscalerDir(id), it) }.firstOrNull { it.isFile && it.length() > 0 }
            ?: File(upscalerDir(id), UpscalerCatalog.FILE)

    /** 已装好的超分模型 id（内置清单 + 用户导入的）。 */
    fun installedUpscalers(): List<String> = root.listFiles().orEmpty()
        .filter { it.isDirectory && !File(it, MARKER).isFile }
        .filter { dir -> UPSCALER_FILES.any { name -> File(dir, name).let { f -> f.isFile && f.length() > 0 } } }
        .map { it.name }
        .sorted()

    suspend fun downloadUpscaler(spec: UpscalerSpec, chip: Chip, onProgress: (done: Long, total: Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val build = spec.buildFor(chip) ?: throw IOException(tr("本机芯片不支持 {0}", spec.label))
            val dir = upscalerDir(spec.id).apply { mkdirs() }
            val target = File(dir, UpscalerCatalog.FILE)
            Downloader.fetch(spec.url(build), target, build.bytes) { onProgress(it, build.bytes) }
        }

    /** 导入自己的超分模型：QNN/MNN 的 .bin，或引擎能直接跑的 ESRGAN（.pth / .safetensors）。 */
    suspend fun importUpscaler(uri: Uri, name: String) = withContext(Dispatchers.IO) {
        val id = name.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_')
        if (id.isEmpty()) throw IOException(tr("文件名无法使用"))
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("bin", "pth", "safetensors")) throw IOException(tr("超分模型只支持 .bin、.pth 或 .safetensors"))
        val dir = upscalerDir(id).apply { mkdirs() }
        val target = File(dir, if (ext == "bin") UpscalerCatalog.FILE else "upscaler.$ext")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("无法打开该文件"))
        input.use { stream -> target.outputStream().use { stream.copyTo(it, 1 shl 16) } }
    }

    fun deleteUpscaler(id: String) {
        upscalerDir(id).deleteRecursively()
    }

    /** 已安装模型占用的字节数。 */
    fun usedBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    private fun unpack(input: java.io.InputStream, id: String, known: EngineType?) {
        // 先解到临时目录，成功后整体改名，失败不会留下半个模型
        val tmp = File(root, "$id.tmp").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    // 只取文件名，丢掉路径，防止恶意压缩包写到目录外面
                    val base = File(entry.name).name
                    if (base == "." || base == ".." || base == MARKER) continue
                    File(tmp, base).outputStream().use { zip.copyTo(it, 1 shl 16) }
                }
            }
            val type = known ?: Catalog.detectType(tmp.list().orEmpty().toSet())
                ?: throw IOException(tr("认不出的模型包：需要 Local Dream 格式（MNN 或 QNN 转换后的 zip）"))
            File(tmp, MARKER).writeText(type.flag)
            val dst = File(root, id).apply { deleteRecursively() }
            if (!tmp.renameTo(dst)) throw IOException(tr("无法安装模型"))
        } finally {
            tmp.deleteRecursively()
        }
    }

    private companion object {
        const val MARKER = "type.txt"
        val SKIP = setOf(MARKER, DitImport.MARKER, "parts-from")
        val UPSCALER_FILES = listOf(UpscalerCatalog.FILE, "upscaler.pth", "upscaler.safetensors")
    }
}
