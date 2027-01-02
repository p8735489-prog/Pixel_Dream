package io.inkrealm.app.engine

import io.inkrealm.app.i18n.tr
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import io.inkrealm.app.core.Chip
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.core.Chips
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.DitSpec
import io.inkrealm.app.core.ditLaunch
import io.inkrealm.app.core.isHugeSize
import io.inkrealm.app.core.QnnFiles
import io.inkrealm.app.core.RunOn
import io.inkrealm.app.core.launchCommand
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 正在运行的引擎：端口号和访问令牌。 */
data class Session(val port: Int, val token: String)

/** 把 C++ 引擎作为子进程启动和停止。一次只跑一个模型。 */
class Backend(private val context: Context) {
    private var process: Process? = null
    private var session: Session? = null
    private var key: String? = null
    private val log = ArrayDeque<String>()

    val h3 = H3Engine(context)

    val chip: Chip = Chips.describe(Build.SOC_MODEL, Build.SOC_MANUFACTURER)

    /** auto 按内存自动判断；on 强制分段加载；off 关闭（Anima 例外，始终分段）。 */
    @Volatile var lowRamMode = "auto"

    /** DiT 的运行方式和 8s 系 INT8 开关：高级页写在 [RunPrefs]，这里每次启动时读。 */
    private val mode get() = RunPrefs.mode(context)

    private val runOn: RunOn get() {
        val chosen = RunPrefs.runOn(context)
        return when {
            chosen == RunOn.CPU -> chosen          // 用户指定的 CPU 不动
            mode == SpeedMode.QUALITY -> RunOn.NPU // 16 位
            mode == SpeedMode.FAST || mode == SpeedMode.TURBO -> RunOn.AUTO   // 能用 INT8 的模型都用
            else -> chosen
        }
    }
    private val threads: Int get() = RunPrefs.threads(context).takeIf { it > 0 } ?: if (mode == SpeedMode.FAST || mode == SpeedMode.TURBO) 8 else 0
    private val int8Hmx: Boolean get() = RunPrefs.int8Hmx(context)

    private val spectrum: Boolean get() = when (mode) {
        SpeedMode.FAST, SpeedMode.TURBO -> true
        SpeedMode.QUALITY -> false
        SpeedMode.BALANCED -> RunPrefs.spectrum(context)
    }
    private val keepRunners: Boolean get() = RunPrefs.keepRunners(context, chip.arch)

    val ramBytes: Long get() = memory().totalMem

    private fun memory() = ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }

    private val limits get() = context.getSharedPreferences("dit_map_limit", Context.MODE_PRIVATE)
    private var launchedBudget: Double? = null

    /** Wan 2.2 14B 的启动环境，照 Nightmare 的 wanA14Env。 */
    private fun wanA14Env(id: String, dir: File, arch: Int): Map<String, String> {
        val high = File(dir, "dit_high.gguf").takeIf { it.isFile } ?: return emptyMap()
        return buildMap {
            put("NM_WAN_HIGH_NOISE_MODEL", high.absolutePath)
            File(dir, "lightning_high.safetensors").takeIf { it.isFile }?.let { put("NM_WAN_HIGH_LORA", it.absolutePath) }
            File(dir, "lightning_low.safetensors").takeIf { it.isFile }?.let { put("NM_WAN_LOW_LORA", it.absolutePath) }
            put("DIT_MAX_VRAM", if (arch < 79) "2.75" else "4")
            if (id == "wan22_i2v_a14b") {
                put("NM_WAN_MOE_BOUNDARY", "0.9")
                put("SD_TAEHV_ENCODE_CHUNK_MPX", if (arch < 79) "3" else "7.4")
                put("SD_TAEHV_ENCODE_CHUNK", "24")
            }
        }
    }

    private fun budgetCap(id: String): Double? = limits.getFloat(id, 0f).takeIf { it > 0f }?.toDouble()

    /**
     * NPU 拒绝映射缓冲区时，把该模型的显存预算下调一档（沿用 Nightmare 的做法，最低 1.75 GiB）。
     * 只改变权重分段大小，不改变精度，也不切换到 CPU。返回新预算；不是这类错误或已到下限时返回 null。
     */
    fun lowerMapBudget(model: InstalledModel): Double? {
        if (!model.type.isDit) return null
        val refused = synchronized(log) { log.any { "buffer mapping failed" in it || "fastrpc_mmap failed" in it } }
        if (!refused) return null
        val current = budgetCap(model.id) ?: launchedBudget ?: 2.75
        val next = maxOf(1.75, current - 0.5)
        if (next >= current) return null
        limits.edit().putFloat(model.id, next.toFloat()).apply()
        val mem = memory()
        synchronized(log) {
            log.addLast("[pixeldream] NPU mapping refused: model=${model.id} soc=${chip.soc} v${chip.arch} avail=${mem.availMem} budget $current -> $next GiB")
            log.clearFailures()
        }
        return next
    }

    private fun ArrayDeque<String>.clearFailures() {
        val kept = map { it.replace("mapping failed", "mapping refused").replace("fastrpc_mmap failed", "fastrpc_mmap refused") }
        clear(); addAll(kept)
    }

    // Klein 的显存预算随出图尺寸变化，换尺寸要重启引擎
    private fun launchKey(model: InstalledModel, width: Int, height: Int) =
        "${model.id}|${runOn.name}|$int8Hmx|$spectrum|$keepRunners|${RunPrefs.mmap(context)}|${isHugeSize(width, height)}|$threads" + if (model.type == EngineType.KLEIN) "|${width}x$height" else ""

    /** 确保引擎正以指定模型运行；模型没变就直接复用。 */
    suspend fun ensure(model: InstalledModel, width: Int = 1024, height: Int = 1024, onStatus: (String) -> Unit): Session = withContext(Dispatchers.IO) {
        session?.let { if (key == launchKey(model, width, height) && process?.isAlive == true) return@withContext it }
        stop()
        stopUpscaler()   // NPU 同一时刻只给一个进程用
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val exe = File(nativeDir, "libstable_diffusion_core.so")
        if (!exe.exists()) throw IOException(tr("APK 里没有引擎文件，请用 GitHub Actions 构建的安装包"))

        // 只有 NPU 模型需要高通运行库，首次使用时下载
        val libDir = if (model.type.needsNpu) prepareRuntime(onStatus) else null

        onStatus(tr("正在加载 {0}…", model.label))
        val port = ServerSocket(0).use { it.localPort }
        val token = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val mem = memory()
        // Anima 总是分段加载；SDXL 只在 12GB 以下的手机上分段
        val big = model.type.isSdxl
        var ditFamily: String? = null
        val dit = if (model.type.isDit) {
            // 商店里的 DiT 有固定清单；导入的没有，靠导入时写下的家族标记
            val spec = DitCatalog.byId(model.id)
                ?: DitImport.familyOf(model.dir)?.let { f ->
                    DitSpec(model.id, model.label, f.type, f.family, f.steps, f.cfg, emptyList())
                }
                ?: throw IOException(tr("认不出这个 DiT 模型的家族，请用商店里的“导入 DiT”并选择家族"))
            ditFamily = spec.family
            DitImport.missingFor(model.dir, spec.family).takeIf { it.isNotEmpty() }?.let {
                throw IOException(tr("模型缺少文件：{0}。请删除后重新下载，或从其他应用重新导入以补齐。", it.joinToString("、")))
            }
            DitEngine.prepare(context, libDir!!, onStatus)
            onStatus(tr("正在加载 {0}…", model.label))
            ditLaunch(spec, chip, mem.totalMem, mem.availMem, runOn, int8Hmx, width = width, height = height, budgetCap = budgetCap(model.id), spectrum = spectrum, keepRunners = keepRunners, mmap = RunPrefs.mmap(context), threads = threads)
                .also { launch -> DiagLog.add("DiT 启动 ${spec.family} " + launch.env.entries.joinToString(" ") { "${it.key}=${it.value}" } + " " + launch.args.joinToString(" ")) }
                .also { launch -> launchedBudget = launch.env["DIT_MAX_VRAM"]?.toDoubleOrNull() }
        } else {
            null
        }
        val cmd = launchCommand(
            exe.absolutePath, model.type, model.dir.absolutePath, libDir?.absolutePath, port,
            lowRam = model.type == EngineType.ANIMA || when (lowRamMode) {
                "on" -> big
                "off" -> false
                else -> big && mem.totalMem < 13_000_000_000L
            },
            img2img = dit != null || model.canImg2Img,
        ) + dit?.args.orEmpty() +
            // Wan 14B 的两个专家模型各约 8.5 GB，只能从磁盘分块读取
            (if (File(model.dir, "dit_high.gguf").isFile && dit?.args?.contains("all=disk") != true) listOf("--dit_params_backend", "all=disk") else emptyList())

        val p = ProcessBuilder(cmd).apply {
            directory(File(nativeDir))
            redirectErrorStream(true)
            environment()["NM_BACKEND_TOKEN"] = token
            if (libDir != null) {
                environment()["LD_LIBRARY_PATH"] =
                    "${libDir.absolutePath}:/system/lib64:/vendor/lib64:/vendor/lib64/egl"
                environment()["DSP_LIBRARY_PATH"] = libDir.absolutePath
            }
            if (dit != null && libDir != null) {
                val dsp = "${libDir.absolutePath};/vendor/lib/rfsa/adsp;/vendor/dsp/cdsp;/dsp"
                environment()["ADSP_LIBRARY_PATH"] = dsp
                environment()["DSP_LIBRARY_PATH"] = dsp
                environment().putAll(dit.env)
                environment().putAll(wanA14Env(model.id, model.dir, chip.arch))
                File(model.dir, "clip_l.safetensors").takeIf { it.isFile }?.let { environment()["NM_DIT_CLIP_L"] = it.absolutePath }
                File(model.dir, "clipproj.safetensors").takeIf { it.isFile }?.let { environment()["NM_H3_CLIPPROJ"] = it.absolutePath }
                if (ditFamily == "moss") {
                    environment()["SD_QWEN35_TOKENIZER"] = File(model.dir, "tokenizer.json").absolutePath
                }
            }
        }.start()
        process = p
        synchronized(log) { log.clear() }
        // 必须持续读走输出，否则管道写满后引擎会卡住
        Thread {
            runCatching {
                p.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(log) {
                        log.addLast(line)
                        if (log.size > 200) log.removeFirst()
                    }
                }
            }
        }.start()

        val s = Session(port, token)
        repeat(720) {   // 大模型加载慢，最多等 6 分钟
            if (!p.isAlive) {
                val why = lastError()
                stop()
                throw IOException(tr("引擎启动失败：{0}", why))
            }
            if (healthy(s)) {
                session = s
                key = launchKey(model, width, height)
                return@withContext s
            }
            delay(500)
        }
        stop()
        throw IOException(tr("引擎加载超时"))
    }

    /**
     * 先礼后兵：给进程 3 秒自己退出，卡住就强杀。
     * 以前只有 destroy() + waitFor()：引擎卡在 NPU 初始化或算到一半不响应 SIGTERM 时，
     * waitFor() 会一直等下去，调用方（有时是主线程）被拖死，切换模型、删除运行库都卡住。
     */
    private fun kill(p: Process?) {
        if (p == null) return
        p.destroy()
        if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            p.waitFor(3, TimeUnit.SECONDS)
        }
    }

    fun stop() {
        h3.stop()
        kill(process)
        process = null
        session = null
        key = null
    }

    private var upProcess: Process? = null
    private var upSession: Session? = null

    /**
     * 只跑超分的引擎进程（`--upscaler_mode`）：不加载任何扩散模型，内存占用很小，
     * 所以没有生成任务时也能单独超分。超分模型文件由请求头里的路径指定，用完即释放。
     */
    suspend fun ensureUpscaler(onStatus: (String) -> Unit): Session = withContext(Dispatchers.IO) {
        upSession?.let { if (upProcess?.isAlive == true) return@withContext it }
        stopUpscaler()
        stop()   // NPU 同一时刻只给一个进程用
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val exe = File(nativeDir, "libstable_diffusion_core.so")
        if (!exe.exists()) throw IOException(tr("APK 里没有引擎文件，请用带引擎的安装包"))
        val libDir = prepareRuntime(onStatus)
        val port = ServerSocket(0).use { it.localPort }
        val token = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val cmd = listOf(exe.absolutePath, "--upscaler_mode", "--lib_dir", libDir.absolutePath, "--port", port.toString())
        val p = ProcessBuilder(cmd).apply {
            directory(File(nativeDir))
            redirectErrorStream(true)
            environment()["NM_BACKEND_TOKEN"] = token
            environment()["LD_LIBRARY_PATH"] =
                "${libDir.absolutePath}:/system/lib64:/vendor/lib64:/vendor/lib64/egl"
            environment()["DSP_LIBRARY_PATH"] = libDir.absolutePath
        }.start()
        upProcess = p
        Thread {
            runCatching {
                p.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(log) {
                        log.addLast(line)
                        if (log.size > 200) log.removeFirst()
                    }
                }
            }
        }.start()
        val s = Session(port, token)
        repeat(240) {
            if (!p.isAlive) {
                val why = lastError()
                stopUpscaler()
                throw IOException(tr("超分引擎启动失败：{0}", why))
            }
            if (healthy(s)) {
                upSession = s
                return@withContext s
            }
            delay(500)
        }
        stopUpscaler()
        throw IOException(tr("超分引擎启动超时"))
    }

    fun stopUpscaler() {
        kill(upProcess)
        upProcess = null
        upSession = null
    }

    fun lastError(): String = synchronized(log) {
        log.firstOrNull { "ERROR" in it } ?: log.lastOrNull() ?: tr("没有日志输出")
    }

    private fun healthy(s: Session): Boolean = runCatching {
        val c = URL("http://127.0.0.1:${s.port}/health").openConnection() as HttpURLConnection
        c.connectTimeout = 400
        c.readTimeout = 400
        c.setRequestProperty("X-Nightmare-Token", s.token)
        (c.responseCode == 200).also { c.disconnect() }
    }.getOrDefault(false)

    fun runtimeDir(): File = File(context.filesDir, "qnn")

    /** 本机需要的运行库总大小；不是骁龙为 0。 */
    fun runtimeNeededBytes(): Long = QnnFiles.bytesFor(chip)

    /** 还缺多少字节没下载。 */
    fun runtimeMissingBytes(): Long {
        if (!chip.qualcomm) return 0L
        return QnnFiles.neededFor(chip).sumOf { name ->
            val bytes = QnnFiles.ALL.getValue(name).first
            if (File(runtimeDir(), name).length() == bytes) 0L else bytes
        }
    }

    /** 下载（或补全）本机需要的高通运行库，已完整的文件会跳过。 */
    suspend fun downloadRuntime(onProgress: (Float) -> Unit): File {
        val dir = runtimeDir().apply { mkdirs() }
        val names = QnnFiles.neededFor(chip)
        val total = names.sumOf { QnnFiles.ALL.getValue(it).first }
        var before = 0L
        for (name in names) {
            val (bytes, sha) = QnnFiles.ALL.getValue(name)
            val file = File(dir, name)
            Downloader.fetch(QnnFiles.BASE + name, file, bytes, sha) { onProgress((before + it).toFloat() / total) }
            file.setReadable(true, false)
            file.setExecutable(true, false)
            before += bytes
        }
        onProgress(1f)
        return dir
    }

    private suspend fun prepareRuntime(onStatus: (String) -> Unit): File =
        downloadRuntime { onStatus(tr("首次下载 NPU 运行库 {0}%", (it * 100).toInt())) }

    fun deleteRuntime() {
        stop()
        stopUpscaler()
        runtimeDir().deleteRecursively()
    }

    fun logTail(): List<String> = synchronized(log) { log.toList() } + h3.logTail()
}
