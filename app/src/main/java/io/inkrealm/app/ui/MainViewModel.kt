package io.inkrealm.app.ui

import kotlinx.coroutines.cancelAndJoin
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineStart
import io.inkrealm.app.core.isNewerVersion
import io.inkrealm.app.engine.H3Engine
import io.inkrealm.app.engine.LibraryStore
import io.inkrealm.app.core.joinPrompt
import io.inkrealm.app.core.LoraPreset
import io.inkrealm.app.core.buildFor
import io.inkrealm.app.engine.HubApi
import io.inkrealm.app.core.Catalog
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.DitBuild
import io.inkrealm.app.core.RemoteFile
import io.inkrealm.app.core.OpenStore
import android.os.SystemClock
import io.inkrealm.app.engine.ApiServer
import io.inkrealm.app.engine.ApiResponse
import io.inkrealm.app.engine.ShizukuAccess
import io.inkrealm.app.engine.ShellSource
import io.inkrealm.app.engine.LocalSource
import io.inkrealm.app.engine.FileSource
import io.inkrealm.app.engine.ScanResult
import kotlinx.coroutines.runBlocking

import io.inkrealm.app.engine.FoundModel

import io.inkrealm.app.engine.DownloadTier

import io.inkrealm.app.i18n.tr
import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import io.inkrealm.app.engine.ModelImport
import io.inkrealm.app.engine.StagedImport
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.inkrealm.app.core.DitSpec
import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.core.ModelSpec
import io.inkrealm.app.core.UpscalerSpec
import io.inkrealm.app.core.supportsSampler
import org.json.JSONObject
import io.inkrealm.app.core.sizesFor
import io.inkrealm.app.engine.Backend
import io.inkrealm.app.engine.Downloader
import io.inkrealm.app.engine.EngineClient
import io.inkrealm.app.engine.GenRequest
import io.inkrealm.app.engine.InstalledModel
import io.inkrealm.app.engine.KeepAliveService
import io.inkrealm.app.engine.DiagLog
import io.inkrealm.app.engine.ModelStore
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ModelStore(app)
    private val backend = Backend(app)
    private val historyDir = File(app.filesDir, "history").apply { mkdirs() }
    private val prefs = app.getSharedPreferences("ink", 0)
    val chip = backend.chip

    // ---- 模型 ----
    var models by mutableStateOf(store.installed()); private set
    var model by mutableStateOf(models.firstOrNull { it.id == prefs.getString("model", null) } ?: models.firstOrNull())
        private set
    var downloadingId by mutableStateOf<String?>(null); private set
    var downloadProgress by mutableStateOf(0f); private set
    /** 已下载字节 / 文件总字节 / 实时速度（字节每秒）。给进度条用。 */
    var downloadBytes by mutableStateOf(0L); private set
    var downloadTotal by mutableStateOf(0L); private set
    var downloadSpeed by mutableStateOf(0L); private set
    /** 当前下载的第几个文件 / 共几个（DiT 模型是多文件）。 */
    var downloadFileIndex by mutableStateOf(0); private set
    var downloadFileCount by mutableStateOf(1); private set
    private var downloadJob: Job? = null
    init { DiagLog.attach(java.io.File(getApplication<Application>().filesDir, "diag.log")) }
    private var speedStamp = 0L
    private var speedBytes = 0L
    var mirror by mutableStateOf(prefs.getBoolean("mirror", false)); private set

    // ---- 参数 ----
    var prompt by mutableStateOf(prefs.getString("prompt", null) ?: model?.prompt.orEmpty())
    var negative by mutableStateOf(prefs.getString("negative", null) ?: model?.negative.orEmpty())
    var steps by mutableStateOf(20)
    var cfg by mutableStateOf(7f)
    var sampler by mutableStateOf("dpm")
    var seedText by mutableStateOf("")
    var strength by mutableStateOf(0.6f)
    var batch by mutableStateOf(1)
    var useGpu by mutableStateOf(false)
    var livePreview by mutableStateOf(prefs.getBoolean("preview", true))
    var lastSeed by mutableStateOf<Long?>(null); private set
    // ---- 模型预热 ----
    var warmStart by mutableStateOf(prefs.getBoolean("warm_start", true)); private set
    private var warmJob: Job? = null

    fun updateWarmStart(on: Boolean) {
        warmStart = on
        prefs.edit().putBoolean("warm_start", on).apply()
        if (on) warmUp() else warmJob?.cancel()
    }

    /**
     * 打开应用或切换模型时提前把引擎加载好，省掉第一张图的加载时间。
     * 只预热成功出过图的模型（运行库和引擎文件都已齐全，不会偷偷下载），内存不足 11 GB 的手机不预热。
     */
    fun warmUp() {
        if (objectMaking) return
        val m = model ?: return
        // 开了“生成后卸载”就不预热；运行库缺失时也不预热，避免后台悄悄下载
        if (!warmStart || busy || unloadAfter || m.type == EngineType.WAN || m.id == H3Engine.MODEL_ID) return
        if (backend.runtimeMissingBytes() > 0L && m.type.needsNpu) return
        if (m.type.isDit && !io.inkrealm.app.engine.DitEngine.ready(backend.runtimeDir())) return   // 引擎升级后等用户出图时再下载
        if (backend.ramBytes < 11_000_000_000L || !prefs.getBoolean("warm_ok_${m.id}", false)) return
        val previous = warmJob
        val (w, h) = size
        warmJob = viewModelScope.launch {
            previous?.cancelAndJoin()
            try {
                backend.ensure(m, w, h) {}
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 预热失败不打扰用户，点生成时会照常加载并报错
                io.inkrealm.app.engine.DiagLog.add("预热失败 ${m.id}: ${e.message}")
            }
        }
    }

    var contentFilter by mutableStateOf(prefs.getBoolean("content_filter", true)); private set

    fun updateContentFilter(on: Boolean) {
        contentFilter = on
        prefs.edit().putBoolean("content_filter", on).apply()
    }

    /** 过滤开启时确保检测模型已下载；下载失败就不出图。 */
    private suspend fun prepareFilter() {
        if (!contentFilter) return
        val context = getApplication<Application>()
        if (io.inkrealm.app.engine.ContentFilter.installed(context)) return
        status = tr("正在下载内容过滤模型（约 12 MB）")
        try {
            withContext(Dispatchers.IO) { io.inkrealm.app.engine.ContentFilter.install(context, mirror) }
        } catch (e: java.io.IOException) {
            throw IllegalStateException(tr("内容过滤模型下载失败，请检查网络，或在设置中关闭内容过滤"), e)
        }
    }

    // ---- 高级设置 ----
    var lowRamMode by mutableStateOf(prefs.getString("lowram", "auto") ?: "auto"); private set
    var previewStride by mutableStateOf(prefs.getInt("stride2", 1)); private set
    var autoSave by mutableStateOf(prefs.getBoolean("autosave", false)); private set
    var unloadAfter by mutableStateOf(prefs.getBoolean("unload", false)); private set
    var storage by mutableStateOf<Pair<Long, Long>?>(null); private set
    var downloadThreads by mutableStateOf(prefs.getInt("threads", 16)); private set

    val downloadTier get() = DownloadTier.highest(chip, ramBytes)

    fun updateThreads(n: Int) {
        downloadThreads = n
        Downloader.threads = n
        prefs.edit().putInt("threads", n).apply()
    }

    // ---- NPU 运行库 ----
    var runtimeNeeded by mutableStateOf(backend.runtimeNeededBytes()); private set
    var runtimeMissing by mutableStateOf(backend.runtimeMissingBytes()); private set
    var runtimeBusy by mutableStateOf(false); private set
    var runtimeProgress by mutableStateOf(0f); private set
    private var runtimeJob: Job? = null
    var previewImage by mutableStateOf<Bitmap?>(null); private set
    val ramBytes = backend.ramBytes
    var size by mutableStateOf(model?.let { sizesFor(it.type).first() } ?: (512 to 512))

    // ---- 画布 ----
    var image by mutableStateOf<Bitmap?>(null); private set
    var useAsReference by mutableStateOf(false)

    // ---- 局部重绘 ----
    /** 开着时在画布上拖动就是画遮罩，不再是缩放平移。 */
    var maskMode by mutableStateOf(false)
    /** 笔刷直径，按 512 画布的像素算，画到别的尺寸会等比缩放。 */
    var brushSize by mutableStateOf(28f)
    var eraser by mutableStateOf(false)
    /** 遮罩内容变了就 +1，界面据此重绘。 */
    var maskVersion by mutableStateOf(0); private set
    private var maskBitmap: Bitmap? = null
    val mask: Bitmap? get() = maskBitmap

    // ---- 图片转 3D ----
    private val trellis = io.inkrealm.app.engine.Trellis(app)
    var objects by mutableStateOf<List<File>>(emptyList()); private set
    var objectReady by mutableStateOf(false); private set
    var objectMissing by mutableStateOf(0L); private set
    var objectStatus by mutableStateOf<String?>(null); private set
    var objectProgress by mutableStateOf(0f); private set
    private var objectJob: Job? = null
    var objectMaking by mutableStateOf(false); private set

    fun refreshObjects() {
        objects = trellis.results.listFiles().orEmpty().filter { it.extension == "glb" }.sortedByDescending { it.name }
        objectReady = trellis.installed()
        objectMissing = trellis.missingBytes()
    }

    fun downloadObjectModel() = objectTask(tr("正在下载…")) {
        trellis.download { objectProgress = it }
    }

    fun makeObject() {
        val picture = image ?: return
        if (busy) { error = tr("请等当前任务完成后再试"); return }
        objectMaking = true   // 和出图互斥，内存放不下两套模型
        objectTask(tr("正在读取图片"), { objectMaking = false }) {
            val cut = withContext(Dispatchers.Default) {
                runCatching { io.inkrealm.app.three.Cutout.of(picture) }
                    .getOrElse { throw java.io.IOException(tr("抠不出主体，请换纯色背景或透明底的图片")) }
            }
            warmJob?.cancelAndJoin()
            withContext(Dispatchers.IO) { backend.stop() }
            trellis.make(cut, Random.nextLong(0, 0xFFFF_FFFFL)) { stage, fraction ->
                objectProgress = fraction
                objectStatus = tr("正在生成 3D：{0}", stage)
            }
        }
    }

    private fun objectTask(first: String, after: () -> Unit = {}, work: suspend () -> Unit) {
        if (objectJob?.isActive == true) { after(); return }
        objectStatus = first
        objectProgress = 0f
        keepAlive()
        objectJob = viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("生成失败")
            } finally {
                objectStatus = null
                after()
                refreshObjects()
                keepAlive()
            }
        }
    }

    fun cancelObject() { objectJob?.cancel() }

    fun deleteObjectModel() {
        if (objectJob?.isActive == true) return
        trellis.delete()
        refreshObjects()
    }

    fun deleteObject(file: File) { file.delete(); refreshObjects() }

    // ---- 裁切图生图 ----
    var crop by mutableStateOf<io.inkrealm.app.core.CropBox?>(null); private set
    var editingCrop by mutableStateOf(false)

    fun applyCrop(box: io.inkrealm.app.core.CropBox?) {
        crop = box
        editingCrop = false
        if (box != null) useAsReference = true
    }

    // ---- 扩图 / 高清修复 / 变体种子 / 宽高比 ----
    var aspectRatio by mutableStateOf("1:1")
    var subseedText by mutableStateOf("")
    var subseedStrength by mutableStateOf(0f)
    var ultrafix by mutableStateOf(false)

    // ---- 超分 ----
    var upscalers by mutableStateOf(store.installedUpscalers()); private set
    var upscalerId by mutableStateOf(upscalers.firstOrNull())
    var upscaling by mutableStateOf(false); private set
    private var upscaleJob: Job? = null

    private val undoStack = mutableStateListOf<Bitmap?>()
    private val redoStack = mutableStateListOf<Bitmap?>()
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()
    var history by mutableStateOf(listHistory()); private set
    /** 画布上这张图的生成参数；超分后随新图一起存入图库。 */
    private var currentMeta: String? = null

    // ---- 视频（Wan）----
    private val videoDir = File(app.filesDir, "videos").apply { mkdirs() }
    /** 最近生成的视频；有值时画布显示播放器。 */
    var videoFile by mutableStateOf<File?>(null); private set
    var videos by mutableStateOf<List<File>>(emptyList()); private set

    fun refreshVideos() {
        videos = videoDir.listFiles().orEmpty().filter { it.extension == "mp4" }.sortedByDescending { it.name }
    }

    fun deleteVideo(file: File) {
        if (videoFile == file) videoFile = null
        file.delete()
        File(videoDir, file.nameWithoutExtension + ".json").delete()
        refreshVideos()
    }

    fun saveVideoWithToast(file: File) = saveVideo(file, toast = true)
    /** 帧数必须是 4n+1：17 ≈ 0.7 秒，33 ≈ 1.4 秒，49 ≈ 2 秒（24fps）。 */
    var videoFrames by mutableIntStateOf(33)
    var videoFps by mutableIntStateOf(24)
    var videoPaused by mutableStateOf(false); private set
    val isVideoModel: Boolean get() = model?.type == EngineType.WAN

    fun closeVideo() { videoFile = null }

    fun togglePause() {
        val s = lastSession ?: return
        val next = !videoPaused
        viewModelScope.launch { EngineClient.pause(s, next); videoPaused = next }
    }
    private var lastSession: io.inkrealm.app.engine.Session? = null

    private fun generateVideo(m: io.inkrealm.app.engine.InstalledModel) {
        val (w, h) = size
        val firstSeed = seedText.toLongOrNull() ?: Random.nextLong(0, 0xFFFF_FFFFL)
        // 有参考图就是图生视频：以这张图作为第一帧
        // 14B 文生视频版不接收首帧图；图生视频版必须有
        val start = image?.takeIf { useAsReference && m.id != "wan22_t2v_a14b" }?.let { centerCrop(it, w, h) }
        if (m.id == "wan22_i2v_a14b" && start == null) { error = tr("该模型需要先添加参考图并开启“图生图”"); return }
        if (io.inkrealm.app.core.MinorSafety.refuses(joinPrompt(fixedPrompt(m), prompt))) {
            error = tr("已拒绝：不允许生成涉及未成年人的性内容")
            return
        }
        saveParams(m)
        lastSeed = firstSeed
        busy = true; error = null; videoPaused = false
        keepAlive()
        job = viewModelScope.launch {
            val raw = File(videoDir, "frames.nmv1")
            try {
                warmJob?.join()
                prepareFilter()
                val session = backend.ensure(m) { text -> status = text }
                lastSession = session
                status = tr("生成视频中"); progress = 0f
                val result = EngineClient.video(
                    session,
                    EngineClient.VideoRequest(
                        joinPrompt(fixedPrompt(m), prompt), negative, steps, cfg, firstSeed, w, h, videoFrames, videoFps,
                        image = start, loras = ownLoras(m) + userLoraList(m), out = raw,
                    ),
                ) { s, t -> progress = s.toFloat() / t * 0.9f }   // 后 10% 留给编码
                status = tr("编码 MP4")
                val mp4 = File(videoDir, "${System.currentTimeMillis()}.mp4")
                withContext(Dispatchers.IO) {
                    io.inkrealm.app.engine.VideoEncoder.encode(result.file, mp4) { i, n -> progress = 0.9f + 0.1f * i / n }
                    // 同名 json 记录参数，和图片历史一致
                    File(videoDir, mp4.nameWithoutExtension + ".json").writeText(
                        JSONObject().put("model", m.id).put("prompt", prompt).put("negative", negative)
                            .put("steps", steps).put("cfg", cfg.toDouble()).put("width", w).put("height", h)
                            .put("frames", videoFrames).put("fps", videoFps).put("seed", firstSeed).toString(),
                    )
                    raw.delete()   // 原始帧动辄几百 MB，编完就删
                }
                val hidden = contentFilter && withContext(Dispatchers.Default) {
                    // 检测出错同样不保留
                    var block = true
                    try { block = io.inkrealm.app.engine.ContentFilter.blocksVideo(getApplication(), mp4) }
                    finally { if (block) { mp4.delete(); File(videoDir, mp4.nameWithoutExtension + ".json").delete() } }
                    block
                }
                if (hidden) error = tr("内容过滤已隐藏这张结果") else videoFile = mp4
                refreshVideos()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("视频生成失败")
                withContext(Dispatchers.IO) { backend.stop() }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { raw.delete() }
                busy = false; status = null; progress = null; videoPaused = false; lastSession = null
                if (unloadAfter) withContext(NonCancellable + Dispatchers.IO) { backend.stop() }
                runtimeMissing = backend.runtimeMissingBytes()
                keepAlive()
            }
        }
    }

    fun saveVideo(mp4: File, toast: Boolean = false) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, "pixel_dream_${System.currentTimeMillis()}.mp4")
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Pixel Dream")
                    }
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error(tr("无法创建文件"))
                    resolver.openOutputStream(uri)!!.use { o -> mp4.inputStream().use { it.copyTo(o) } }
                }.isSuccess
            }
            val text = if (ok) tr("已保存到相册 Movies/Pixel Dream") else tr("保存失败")
            if (toast) android.widget.Toast.makeText(getApplication<Application>(), text, android.widget.Toast.LENGTH_SHORT).show() else error = text
        }
    }

    fun shareVideo(mp4: File) {
        val ctx = getApplication<Application>()
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", mp4)
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, tr("分享视频")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ---- 用户导入的 LoRA（仅 DiT 家族可用：引擎的 DiT 路径能按路径直接挂 safetensors）----
    private val loraDir = File(app.filesDir, "loras").apply { mkdirs() }
    var userLoras by mutableStateOf(listLoras()); private set
    /** 已启用的 LoRA：文件名 → 强度。不在表里就是没启用。 */
    val loraOn = mutableStateMapOf<String, Float>()

    // ---- 打开满 100 次后询问一次是否点星；“以后再说”则再过 100 次 ----
    private val launches = prefs.getInt("launches", 0) + 1
    var askStar by mutableStateOf(!prefs.getBoolean("star_done", false) && launches >= prefs.getInt("star_at", 100))
        private set

    init { prefs.edit().putInt("launches", launches).apply() }

    // ---- 启动时后台检查一次更新；没网或接口失败就什么都不显示 ----
    data class Update(val version: String, val notes: String, val url: String)
    var update by mutableStateOf<Update?>(null); private set

    /** 进入应用时的更新弹窗；只能点按钮关闭。 */
    var updatePrompt by mutableStateOf(false); private set
    private var hideUpdateUntil by mutableStateOf(prefs.getLong("update_hide_until", 0L))
    /** 顶部红色横条：有新版本且没在 24 小时静默期内。 */
    val updateBanner: Boolean get() = update != null && System.currentTimeMillis() >= hideUpdateUntil

    init { checkUpdate() }

    private fun checkUpdate() {
        viewModelScope.launch {
            update = withContext(Dispatchers.IO) {
                runCatching {
                    val c = java.net.URL("https://api.github.com/repos/p8735489-prog/Pixel_Dream/releases?per_page=50").openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 8_000
                    c.readTimeout = 8_000
                    c.setRequestProperty("User-Agent", "PixelDream")
                    c.setRequestProperty("Accept", "application/vnd.github+json")
                    try {
                        val all = org.json.JSONArray(c.inputStream.bufferedReader().use { it.readText() })
                        val newer = (0 until all.length()).map { all.getJSONObject(it) }
                            .filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") && isNewerVersion(it.getString("tag_name"), APP_VERSION) }
                            .sortedWith { a, b -> if (isNewerVersion(a.getString("tag_name"), b.getString("tag_name"))) -1 else 1 }
                        newer.firstOrNull()?.let { latest ->
                            val notes = newer.joinToString("\n\n") { r ->
                                "${r.getString("tag_name").removePrefix("v")} ${tr("更新")}\n" + r.optString("body").replace("## ", "").trim()
                            }
                            Update(latest.getString("tag_name"), notes, latest.getString("html_url"))
                        }
                    } finally {
                        c.disconnect()
                    }
                }.getOrNull()
            }
            updatePrompt = updateBanner
        }
    }

    fun showUpdate() {
        updatePrompt = update != null
    }

    fun dismissUpdate() {
        updatePrompt = false
    }

    /** 横条上的叉号：24 小时内不再提示。 */
    fun hideUpdate() {
        hideUpdateUntil = System.currentTimeMillis() + 24 * 60 * 60 * 1000L
        prefs.edit().putLong("update_hide_until", hideUpdateUntil).apply()
        updatePrompt = false
    }

    fun dismissStar() {
        askStar = false
        prefs.edit().putBoolean("star_done", true).apply()
    }

    fun postponeStar() {
        askStar = false
        prefs.edit().putInt("star_at", launches + 100).apply()
    }

    // ---- 个人整理：封面、备注、置顶、预设、固定提示词 ----
    val library = LibraryStore(app)
    var showCovers by mutableStateOf(prefs.getBoolean("covers", true)); private set
    var coverVersion by mutableStateOf(0); private set
    var pins by mutableStateOf(library.pins()); private set
    var presets by mutableStateOf(library.presets()); private set
    var activePreset by mutableStateOf<String?>(null); private set
    val notes = mutableStateMapOf<String, String>().apply { putAll(library.texts("note_")) }
    val modelPrompts = mutableStateMapOf<String, String>().apply { putAll(library.texts("prefix_")) }

    fun updateCovers(on: Boolean) {
        showCovers = on
        prefs.edit().putBoolean("covers", on).apply()
    }

    fun setCover(key: String, uri: Uri) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { library.saveCover(key, uri) } }
                .onFailure { error = tr("无法读取图片") }
            coverVersion++
        }
    }

    fun coverFromRepo(key: String, repo: String) {
        viewModelScope.launch {
            try {
                if (!withContext(Dispatchers.IO) { library.coverFromRepo(key, repo) }) error = tr("无图片")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = tr("图片加载失败")
            }
            coverVersion++
        }
    }

    fun removeCover(key: String) {
        library.removeCover(key)
        coverVersion++
    }

    fun setModelPrompt(id: String, text: String) {
        modelPrompts[id] = text
        library.setText("prefix_$id", text)
    }

    fun setNote(name: String, text: String) {
        notes[name] = text.trim()
        library.setText("note_$name", text)
    }

    fun togglePin(name: String) {
        pins = if (name in pins) pins - name else pins + name
        library.setPins(pins)
    }

    fun setLora(name: String, weight: Float?) {
        if (weight == null) loraOn.remove(name) else loraOn[name] = weight
    }

    /** 启用预设即按它的固定权重替换当前组合；再点一次停用。 */
    fun togglePreset(p: LoraPreset) {
        loraOn.clear()
        if (activePreset == p.id) {
            activePreset = null
        } else {
            activePreset = p.id
            p.items.filterKeys { name -> userLoras.any { it.name == name } }.forEach { (n, w) -> loraOn[n] = w }
        }
    }

    fun savePreset(p: LoraPreset) {
        presets = if (presets.any { it.id == p.id }) presets.map { if (it.id == p.id) p else it } else presets + p
        library.setPresets(presets)
        if (activePreset == p.id) {
            activePreset = null
            togglePreset(p)
        }
    }

    fun deletePreset(p: LoraPreset) {
        if (activePreset == p.id) togglePreset(p)
        presets = presets.filterNot { it.id == p.id }
        library.setPresets(presets)
        removeCover("p_" + p.id)
    }

    private fun fixedPrompt(m: io.inkrealm.app.engine.InstalledModel): String {
        val preset = presets.firstOrNull { it.id == activePreset }?.prompt?.takeIf { m.type.isDit }.orEmpty()
        return joinPrompt(modelPrompts[m.id].orEmpty(), preset)
    }

    private fun listLoras(): List<File> =
        loraDir.listFiles().orEmpty().filter { it.extension == "safetensors" }.sortedBy { it.name }

    fun importLora(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val shown = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    // 只取文件名本身，防止名字里带路径跳出目录
                    val name = File(shown ?: "lora.safetensors").name
                    require(name.endsWith(".safetensors", ignoreCase = true)) { tr("只支持 .safetensors 格式的 LoRA") }
                    val tmp = File(loraDir, "$name.tmp")
                    (resolver.openInputStream(uri) ?: error(tr("无法打开该文件"))).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    if (!tmp.renameTo(File(loraDir, name))) { tmp.delete(); error(tr("无法保存 {0}", name)) }
                }
                userLoras = listLoras()
            }.onFailure { error = it.message ?: tr("导入失败") }
        }
    }

    fun deleteLora(file: File) {
        loraOn.remove(file.name)
        setNote(file.name, "")
        removeCover("l_" + file.name)
        if (file.name in pins) togglePin(file.name)
        presets = presets.map { it.copy(items = it.items - file.name) }
        library.setPresets(presets)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { file.delete() }
            userLoras = listLoras()
        }
    }

    // ---- 状态 ----
    var status by mutableStateOf<String?>(null); private set
    var progress by mutableStateOf<Float?>(null); private set
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false); private set
    private var job: Job? = null

    init {
        Downloader.mirror = mirror
        Downloader.threads = downloadThreads
        backend.lowRamMode = lowRamMode
        model?.let(::loadParams)
        prefetchCovers()   // 必须放在它用到的属性之后
    }

    val mirrorChosen get() = prefs.contains("mirror")

    fun updateMirror(on: Boolean) {
        mirror = on
        Downloader.mirror = on
        prefs.edit().putBoolean("mirror", on).apply()
    }

    fun select(m: InstalledModel) {
        if (busy) return
        model = m
        size = sizesFor(m.type).first()
        if (m.type == EngineType.WAN) {
            // 14B 按 16 fps 训练，5B 按 24 fps
            videoFps = if (m.id.endsWith("a14b")) 16 else 24
            videoFrames = 33
        }
        aspectRatio = "1:1"
        clearMask()
        if (prompt.isBlank()) prompt = m.prompt
        if (negative.isBlank()) negative = m.negative
        loadParams(m)
        if (m.type != EngineType.WAN) videoFile = null
        prefs.edit().putString("model", m.id).apply()
    }

    // 每个模型单独记住步数、CFG、采样器：Turbo 模型和普通模型的参数差别很大
    private fun loadParams(m: InstalledModel) {
        steps = prefs.getInt("steps:${m.id}", m.steps)
        cfg = prefs.getFloat("cfg:${m.id}", m.cfg)
        val saved = prefs.getString("sampler:${m.id}", m.sampler)
        sampler = saved?.takeIf { supportsSampler(m.type, it) } ?: m.sampler
    }

    private fun saveParams(m: InstalledModel) {
        prefs.edit().putInt("steps:${m.id}", steps).putFloat("cfg:${m.id}", cfg)
            .putString("sampler:${m.id}", sampler).putBoolean("preview", livePreview).apply()
    }

    fun resetParams() {
        val m = model ?: return
        steps = m.steps
        cfg = m.cfg
        sampler = m.sampler
        saveParams(m)
    }

    /** 后台悄悄补齐模型封面；每个模型只自动尝试一次，失败不提示。 */
    private fun prefetchCovers() {
        if (!showCovers) return
        val tried = prefs.getStringSet("covers_tried", emptySet()).orEmpty()
        val wanted = models.mapNotNull { m -> repoOf(m.id)?.let { "m_" + m.id to it } }
            .filter { (key, _) -> key !in tried && library.cover(key) == null }
        if (wanted.isEmpty()) return
        prefs.edit().putStringSet("covers_tried", tried + wanted.map { it.first }).apply()
        viewModelScope.launch(Dispatchers.IO) {
            wanted.forEach { (key, repo) ->
                if (runCatching { library.coverFromRepo(key, repo) }.getOrDefault(false)) withContext(Dispatchers.Main) { coverVersion++ }
            }
        }
    }

    private fun refreshModels() {
        models = store.installed()
        prefetchCovers()
        val current = models.firstOrNull { it.id == model?.id }
        if (current == null) {
            model = null
            models.firstOrNull()?.let(::select)
        }
    }

    private fun keepAlive() = KeepAliveService.set(getApplication(), taskText())

    /** 后台通知里写清楚正在做什么。 */
    private fun taskText(): String? {
        val id = downloadingId
        return when {
            objectStatus != null -> tr("Pixel Dream 正在处理 3D")
            upscaling -> tr("Pixel Dream 正在超分")
            busy -> tr("Pixel Dream 正在绘画")
            id == "import" -> tr("Pixel Dream 正在导入模型")
            id != null -> tr("Pixel Dream 正在下载 {0} 中", DitCatalog.byId(id)?.label ?: Catalog.byId(id)?.label ?: id.substringBeforeLast("_hf"))
            runtimeBusy -> tr("Pixel Dream 正在下载 {0} 中", tr("高通运行库"))
            else -> null
        }
    }

    /** 所有模型下载共用：暂停后界面立即可再点，新任务会等上一个收尾后再写文件。 */
    private fun startDownload(id: String, block: suspend () -> Unit) {
        if (downloadingId != null) return
        downloadingId = id
        resetDownloadProgress()
        keepAlive()
        val previous = downloadJob
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                withContext(NonCancellable) { previous?.join() }
                ensureActive()
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                DiagLog.add("任务失败 $id ${DiagLog.describe(e)}")
                error = e.message ?: tr("下载失败")
            } finally {
                if (downloadJob === coroutineContext[Job]) {
                    downloadingId = null
                    keepAlive()
                }
            }
        }
        downloadJob = job
        job.start()
    }

    fun hasPartial(id: String) = store.hasPartial(id, chip)

    fun download(spec: ModelSpec) {
        startDownload(spec.id) {
            store.download(spec, chip, ::onDownloadProgress)
            refreshModels()
        }
    }

    fun downloadDit(spec: DitSpec) {
        startDownload(spec.id) {
            store.downloadDit(spec, chip, ramBytes, ::onDownloadProgress)
            refreshModels()
        }
    }

    val openStore = OpenStoreState()
    val scope get() = viewModelScope

    fun openModelId(repo: String, path: String): String =
        (repo.substringAfter('/') + "_" + path.substringAfterLast('/').substringBeforeLast('.'))
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_') + "_hf" + Integer.toHexString("$repo/$path".hashCode())

    /** 配套文件（文本编码器、分词器、VAE）沿用官方商店同家族模型的那一套。 */
    private fun companionFiles(v: OpenStore.Verdict): List<RemoteFile> {
        val spec = DitCatalog.byId(v.companion) ?: return emptyList()
        val build = spec.buildFor(chip, ramBytes) ?: spec.builds.last()
        return build.files.filter { !it.name.startsWith("dit.") && it.name != spec.ownLora }
    }

    fun companionBytes(v: OpenStore.Verdict) = companionFiles(v).sumOf { it.bytes }

    /** 下载审核通过的社区 DiT，需要时在本机转换，再按导入模型登记。 */
    fun downloadOpen(repo: String, file: HubApi.RepoFile, v: OpenStore.Verdict) {
        if (downloadingId != null) return
        val id = openModelId(repo, file.path)
        val url = HubApi.fileUrl(repo, file.path)
        val dit = when {
            v.convert != null -> RemoteFile(url, "dit.gguf", 0L, sourceBytes = file.bytes, convert = v.convert)
            else -> RemoteFile(url, "dit.safetensors", file.bytes)
        }
        val spec = DitSpec(id, id, v.family.type, v.family.family, v.family.steps, v.family.cfg,
            listOf(DitBuild(0, 0L, listOf(dit) + companionFiles(v))))
        startDownload(id) {
            val picture = openStore.image
            store.downloadDit(spec, chip, ramBytes, ::onDownloadProgress)
            withContext(Dispatchers.IO) {
                DitImport.writeMarker(store.dirOf(id), v.family)
                // 模型页的图片直接作为封面
                if (picture != null) runCatching { library.saveCover("m_$id", picture) }
            }
            coverVersion++
            refreshModels()
        }
    }

    fun openLoraName(repo: String, path: String): String =
        (repo.substringAfter('/') + "_" + path.substringAfterLast('/').substringBeforeLast('.'))
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_') + "_hf" + Integer.toHexString("$repo/$path".hashCode()) + ".safetensors"

    fun downloadOpenLora(repo: String, file: HubApi.RepoFile) {
        if (downloadingId != null) return
        val name = openLoraName(repo, file.path)
        startDownload(name) {
            if (loraDir.usableSpace < file.bytes + 200_000_000L) throw java.io.IOException(tr("存储空间不足"))
            Downloader.fetch(HubApi.fileUrl(repo, file.path), File(loraDir, name), file.bytes) { onDownloadProgress(it, file.bytes, 0, 1) }
            userLoras = listLoras()
        }
    }

    private fun resetDownloadProgress() {
        downloadProgress = 0f
        downloadBytes = 0L
        downloadTotal = 0L
        downloadSpeed = 0L
        downloadFileIndex = 0
        downloadFileCount = 1
        speedStamp = System.currentTimeMillis()
        speedBytes = 0L
    }

    /** 每 500ms 刷一次速度，避免进度回调太密导致界面卡顿。 */
    private fun onDownloadProgress(done: Long, total: Long, fileIndex: Int, fileCount: Int) {
        if (downloadTotal == 0L) speedBytes = done   // 续传的已有部分不算进网速
        downloadBytes = done
        downloadTotal = total
        downloadFileIndex = fileIndex
        downloadFileCount = fileCount
        downloadProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
        val now = System.currentTimeMillis()
        val elapsed = now - speedStamp
        if (elapsed >= 500) {
            downloadSpeed = ((done - speedBytes) * 1000 / elapsed).coerceAtLeast(0L)
            speedStamp = now
            speedBytes = done
        }
    }

    fun downloadRuntime() {
        if (runtimeBusy || busy) return
        runtimeBusy = true
        runtimeProgress = 0f
        keepAlive()
        runtimeJob = viewModelScope.launch {
            try {
                backend.downloadRuntime { runtimeProgress = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagLog.add("运行库下载失败 ${DiagLog.describe(e)}")
                error = e.message ?: tr("运行库下载失败")
            } finally {
                runtimeBusy = false
                runtimeMissing = backend.runtimeMissingBytes()
                keepAlive()
            }
        }
    }

    fun cancelRuntime() {
        runtimeJob?.cancel()
    }

    fun deleteRuntime() {
        if (busy || runtimeBusy) return
        warmJob?.cancel()
        backend.deleteRuntime()
        runtimeMissing = backend.runtimeMissingBytes()
    }

    fun updateLowRam(mode: String) {
        if (busy) return
        lowRamMode = mode
        backend.lowRamMode = mode
        prefs.edit().putString("lowram", mode).apply()
        // 停引擎要等它退出（最多 3 秒后强杀），别卡在主线程
        viewModelScope.launch { withContext(Dispatchers.IO) { backend.stop() } }
    }

    fun updateStride(v: Int) {
        previewStride = v
        prefs.edit().putInt("stride2", v).apply()
    }

    fun updateAutoSave(v: Boolean) {
        autoSave = v
        prefs.edit().putBoolean("autosave", v).apply()
    }

    fun updateUnload(v: Boolean) {
        unloadAfter = v
        prefs.edit().putBoolean("unload", v).apply()
    }

    fun refreshStorage() {
        viewModelScope.launch {
            storage = withContext(Dispatchers.IO) {
                store.usedBytes() to historyDir.listFiles().orEmpty().sumOf { it.length() }
            }
        }
    }

    fun clearHistory() {
        if (busy) return
        historyDir.listFiles()?.forEach { it.delete() }
        history = listHistory()
        refreshStorage()
    }

    fun engineLog(): String = backend.logTail().joinToString("\n").ifEmpty { tr("引擎还没有运行过") }

    /** 诊断报告：版本、机型、当前参数、最后一次错误和引擎日志。 */
    fun report(): String = buildString {
        appendLine("Pixel Dream $APP_VERSION")
        appendLine("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} / Android ${android.os.Build.VERSION.RELEASE}")
        appendLine("SoC ${chip.soc} v${chip.arch} / RAM ${ramBytes / 1_000_000_000L} GB")
        appendLine("model ${model?.id} (${model?.type?.flag}) ${size.first}x${size.second} steps=$steps cfg=$cfg sampler=$sampler")
        appendLine("error: ${error ?: "-"}")
        appendLine("network mirror=$mirror threads=$downloadThreads")
        appendLine("---- download log ----")
        appendLine(DiagLog.text())
        appendLine("---- engine log ----")
        appendLine(engineLog())
    }

    fun shareLog() {
        val app = getApplication<Application>()
        runCatching {
            val file = File(app.cacheDir, "logs/pixeldream-log.txt").apply { parentFile?.mkdirs(); writeText(report()) }
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri("", uri)
            app.startActivity(Intent.createChooser(send, tr("分享日志")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { error = tr("分享失败") }
    }

    fun exportLog(uri: Uri) {
        val text = report()
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }.isSuccess
            withContext(Dispatchers.Main) { error = if (ok) tr("日志已导出") else tr("保存失败") }
        }
    }

    /** 扫描别的应用的模型目录。其他应用的 Android/data 经 Shizuku 读取。 */
    private suspend fun sourceFor(path: String): FileSource? =
        if ("/Android/data/" in path) ShizukuAccess.connect(getApplication())?.let { ShellSource(it) } else LocalSource

    fun scanModels(path: String, onDone: (ScanResult?) -> Unit) {
        viewModelScope.launch {
            onDone(withContext(Dispatchers.IO) { runCatching { sourceFor(path)?.let { store.scan(path, it) } }.getOrNull() })
        }
    }

    fun importScanned(path: String, found: List<FoundModel>, loras: List<String>, reference: Boolean) {
        if (downloadingId != null) return
        downloadingId = "import"
        keepAlive()
        viewModelScope.launch {
            try {
                val source = sourceFor(path) ?: throw java.io.IOException(tr("Shizuku 未连接"))
                found.forEach { store.importFolder(it, source, reference) }
                withContext(Dispatchers.IO) {
                    loras.forEach { p ->
                        val target = File(loraDir, p.substringAfterLast('/'))
                        if (target.exists()) return@forEach
                        if (reference) {
                            android.system.Os.symlink(p, target.path)
                        } else {
                            val tmp = File(loraDir, target.name + ".tmp")
                            source.open(p).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 20) } }
                            tmp.renameTo(target)
                        }
                    }
                }
                userLoras = listLoras()
                error = tr("已导入 {0} 个模型、{1} 个 LoRA", found.size, loras.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("导入失败")
            } finally {
                refreshModels()
                downloadingId = null
                keepAlive()
            }
        }
    }

    // ---- 局域网接口 ----
    var apiAddress by mutableStateOf<String?>(null); private set
    val apiToken: String
        get() = prefs.getString("apiToken", null) ?: ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }.also { prefs.edit().putString("apiToken", it).apply() }

    fun setApi(on: Boolean) {
        if (on) {
            runCatching { ApiServer.start(apiToken, ::handleApi) }
                .onSuccess { apiAddress = ApiServer.address() }
                .onFailure { error = tr("无法监听端口 {0}", ApiServer.PORT) }
        } else {
            ApiServer.stop()
            apiAddress = null
        }
        KeepAliveService.listening = apiAddress
        keepAlive()
    }

    /** 在接口线程上调用；界面状态只在主线程读写。 */
    private fun handleApi(method: String, path: String, body: String): ApiResponse = runBlocking(Dispatchers.Main) {
        fun fail(status: Int, message: String) = ApiResponse.json(status, JSONObject().put("error", message).toString())
        when {
            method == "GET" && path == "/v1/status" -> ApiResponse.json(
                200, JSONObject().put("busy", busy).put("model", model?.id ?: "").put("progress", (progress ?: 0f).toDouble()).toString(),
            )
            method == "GET" && path == "/v1/models" -> ApiResponse.json(
                200,
                org.json.JSONArray().also { list ->
                    models.forEach { list.put(JSONObject().put("id", it.id).put("name", it.label).put("type", it.type.flag)) }
                }.toString(),
            )
            method == "POST" && path == "/v1/generate" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                val text = json?.optString("prompt").orEmpty()
                if (json == null || text.isBlank()) return@runBlocking fail(400, "prompt required")
                if (busy) return@runBlocking fail(409, "busy")
                val wanted = json.optString("model")
                if (wanted.isNotEmpty()) select(models.firstOrNull { it.id == wanted } ?: return@runBlocking fail(404, "model not found"))
                val current = model ?: return@runBlocking fail(400, "no model")
                if (current.type == EngineType.WAN) return@runBlocking fail(400, "video models are not supported")
                // 借用界面上的参数跑一张，完成后还原
                val saved = listOf(prompt, negative, seedText)
                val savedSteps = steps
                val savedCfg = cfg
                val savedBatch = batch
                val savedReference = useAsReference
                prompt = text
                negative = json.optString("negative", negative)
                steps = json.optInt("steps", steps).coerceIn(1, 100)
                cfg = json.optDouble("cfg", cfg.toDouble()).toFloat().coerceIn(0f, 30f)
                seedText = if (json.has("seed")) json.optLong("seed").toString() else ""
                batch = 1
                useAsReference = false
                val before = image
                generate()
                job?.join()
                val result = image.takeIf { it !== before }
                val problem = error ?: "generation failed"
                prompt = saved[0]; negative = saved[1]; seedText = saved[2]
                steps = savedSteps; cfg = savedCfg; batch = savedBatch; useAsReference = savedReference
                if (result == null) {
                    fail(500, problem)
                } else {
                    val png = withContext(Dispatchers.IO) {
                        java.io.ByteArrayOutputStream().also { result.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                    }
                    ApiResponse(200, "image/png", png)
                }
            }
            else -> fail(404, "not found")
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadingId = null
        keepAlive()
    }

    private val modelImport = ModelImport(getApplication())
    /** 等用户选择精度或家族的导入。 */
    var pendingImport by mutableStateOf<StagedImport?>(null); private set
    /** 正在导入时按钮上的进度文字。 */
    var importNote by mutableStateOf<String?>(null); private set

    /** 统一导入：认出模型类型；只有 8 Gen 3 及以上的 16 位权重才询问是否量化。 */
    fun importModel(uri: Uri) {
        if (downloadingId != null || pendingImport != null) return
        downloadingId = "import"
        keepAlive()
        viewModelScope.launch {
            var staged: StagedImport? = null
            try {
                importNote = tr("正在读取…")
                staged = modelImport.stage(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("导入失败")
            } finally {
                downloadingId = null
                importNote = null
                keepAlive()
            }
            val s = staged ?: return@launch
            if (s.dit && (s.family == null || (s.precision != null && chip.arch >= 75))) pendingImport = s
            else finishImport(s, s.precision != null)
        }
    }

    fun chooseImportFamily(family: DitFamily) {
        val s = pendingImport?.copy(family = family, companion = modelImport.companionOf(family)) ?: return
        pendingImport = null
        if (s.precision != null && chip.arch >= 75) pendingImport = s else finishImport(s, s.precision != null)
    }

    fun confirmImport(toQ8: Boolean) {
        val s = pendingImport ?: return
        if (downloadingId != null) { error = tr("请等当前任务完成后再试"); return }
        pendingImport = null
        finishImport(s, toQ8)
    }

    fun cancelImport() {
        val s = pendingImport ?: return
        pendingImport = null
        viewModelScope.launch(Dispatchers.IO) { s.dir.deleteRecursively() }
    }

    private fun finishImport(staged: StagedImport, toQ8: Boolean) {
        startDownload("import") {
            try {
                importNote = if (toQ8) tr("正在转换为 Q8…") else tr("正在导入…")
                var shown = -1
                val dir = modelImport.install(staged, toQ8) {
                    val percent = (it * 100).toInt()
                    if (percent != shown && staged.dit) { shown = percent; importNote = tr("正在处理 {0}%", percent) }
                }
                val family = staged.family
                if (staged.dit && family != null) {
                    withContext(Dispatchers.IO) { DitImport.writeMarker(dir, family) }
                    val missing = DitImport.missing(dir.list().orEmpty().toSet(), family)
                    val spec = staged.companion?.let { DitCatalog.byId(it) }
                    val build = spec?.let { it.buildFor(chip, ramBytes) ?: it.builds.last() }
                    val files = build?.files.orEmpty().filter {
                        !it.name.startsWith("dit.") && it.name != spec?.ownLora && !java.io.File(dir, it.name).isFile
                    }
                    if (files.isNotEmpty()) {
                        importNote = tr("正在下载配套文件…")
                        val parts = DitSpec(staged.id, staged.id, family.type, family.family, family.steps, family.cfg, listOf(DitBuild(0, 0L, files)))
                        store.downloadDit(parts, chip, ramBytes, ::onDownloadProgress)
                    } else if (missing.isNotEmpty()) {
                        throw java.io.IOException(tr("这个包里缺少：{0}", missing.joinToString("、")))
                    } else {
                        withContext(Dispatchers.IO) { java.io.File(dir, "type.txt").writeText(family.type.flag) }
                    }
                }
                refreshModels()
                error = tr("已导入 {0}", staged.id)
            } finally {
                importNote = null
                withContext(NonCancellable + Dispatchers.IO) { staged.dir.deleteRecursively() }
            }
        }
    }

    fun delete(m: InstalledModel) {
        if (busy) return
        // 先停引擎再删文件，两步都要等进程退出，放到后台线程做
        viewModelScope.launch {
            warmJob?.cancelAndJoin()   // 预热中的模型可能正在读这些文件
            withContext(Dispatchers.IO) {
                backend.stop()
                store.delete(m.id)
            }
            refreshModels()
        }
    }

    private fun displayName(uri: Uri): String =
        getApplication<Application>().contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "model.zip"

    /** 供界面取文件名（比如导入超分模型时要判断扩展名）。 */
    fun displayNameOf(uri: Uri): String = displayName(uri)

    // ---- 画布操作 ----
    private fun show(next: Bitmap?) {
        currentMeta = null
        undoStack.add(image)
        if (undoStack.size > 12) undoStack.removeAt(0)
        redoStack.clear()
        swapImage(next)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.add(image)
        swapImage(undoStack.removeAt(undoStack.lastIndex))
        if (image == null) useAsReference = false
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.add(image)
        swapImage(redoStack.removeAt(redoStack.lastIndex))
    }

    /** 换了不同尺寸的图，旧裁切框就没意义了（留着会越界）。 */
    private fun swapImage(next: Bitmap?) {
        if (next == null || next.width != image?.width || next.height != image?.height) crop = null
        image = next
    }

    /** 工作流把某张图放到画布上。 */
    fun useImage(picture: Bitmap?) {
        if (picture !== image) show(picture)
    }

    fun newCanvas() {
        show(null)
        useAsReference = false
        clearMask()
    }

    // ---- 遮罩 ----

    private fun ensureMask(): Bitmap? {
        val src = image ?: return null
        val current = maskBitmap
        if (current != null && current.width == src.width && current.height == src.height) return current
        return Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888).also {
            maskBitmap = it
            maskVersion++
        }
    }

    /** 在遮罩上画一笔。坐标是相对图片的 0..1。 */
    fun paintMask(nx: Float, ny: Float) {
        if (image == null) return
        val m = ensureMask() ?: return
        val x = nx.coerceIn(0f, 1f) * m.width
        val y = ny.coerceIn(0f, 1f) * m.height
        val r = brushSize / 2f * m.width / 512f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            if (eraser) {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            } else {
                color = android.graphics.Color.WHITE
            }
        }
        android.graphics.Canvas(m).drawCircle(x, y, r, paint)
        maskVersion++
    }

    /** 涂抹编辑器是否打开。 */
    var editingMask by mutableStateOf(false)
    private val maskUndo = ArrayDeque<Bitmap?>()
    var maskSteps by mutableStateOf(0); private set

    fun openMaskEditor() {
        if (image == null || busy) return
        maskUndo.clear(); maskSteps = 0
        maskMode = false
        editingMask = true
    }

    fun closeMaskEditor() {
        editingMask = false
        maskUndo.clear(); maskSteps = 0
        if (maskBitmap != null) useAsReference = true
    }

    /** 每一笔开始前记下当前遮罩，用于撤销。 */
    fun beginStroke() {
        maskUndo.addLast(maskBitmap?.let { it.copy(Bitmap.Config.ARGB_8888, true) })
        if (maskUndo.size > 12) maskUndo.removeFirst()
        maskSteps = maskUndo.size
    }

    fun undoStroke() {
        if (maskUndo.isEmpty()) return
        maskBitmap = maskUndo.removeLast()
        maskSteps = maskUndo.size
        maskVersion++
    }

    /** 两点之间连续涂抹，坐标为 0..1。 */
    fun smear(x0: Float, y0: Float, x1: Float, y1: Float) {
        val m = ensureMask() ?: return
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeWidth = brushSize * m.width / 512f
            if (eraser) xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            else color = android.graphics.Color.WHITE
        }
        // 长度为零的线段有些设备不画，补一个极小偏移
        android.graphics.Canvas(m).drawLine(x0 * m.width, y0 * m.height, x1 * m.width + 0.01f, y1 * m.height, paint)
        maskVersion++
    }

    fun clearMask() {
        if (maskBitmap == null) return
        maskBitmap = null
        maskVersion++
    }

    fun invertMask() {
        val m = ensureMask() ?: return
        val paint = android.graphics.Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.XOR)
            color = android.graphics.Color.WHITE
        }
        android.graphics.Canvas(m).drawRect(0f, 0f, m.width.toFloat(), m.height.toFloat(), paint)
        maskVersion++
    }

    /** 引擎要的是“白 = 重画”的不透明图，所以把透明遮罩垫到黑底上。 */
    private fun solidMask(mask: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).apply {
            drawColor(android.graphics.Color.BLACK)
            drawBitmap(mask, 0f, 0f, null)
        }
        return out
    }

    /** 扩图：四周加边，新加出来的地方整片进遮罩，生成时由模型补全。 */
    fun outpaint(left: Int, top: Int, right: Int, bottom: Int) {
        val src = image ?: run { error = tr("扩图前需载入图片"); return }
        val align = { v: Int -> (v / 8) * 8 }
        val l = align(left); val t = align(top); val r = align(right); val b = align(bottom)
        if (l + t + r + b == 0) return
        val w = src.width + l + r
        val h = src.height + t + b
        if (w > 4096 || h > 4096) { error = tr("扩图后太大了（最多 4096）"); return }
        val padded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(padded).apply {
            drawColor(android.graphics.Color.BLACK)
            drawBitmap(src, l.toFloat(), t.toFloat(), null)
        }
        val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(m).apply {
            drawColor(android.graphics.Color.WHITE)
            drawRect(
                l.toFloat(), t.toFloat(), (l + src.width).toFloat(), (t + src.height).toFloat(),
                android.graphics.Paint().apply {
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                },
            )
        }
        show(padded)
        maskBitmap = m
        maskVersion++
        useAsReference = true
        maskMode = false
        size = w to h
        aspectRatio = "1:1"
    }

    // ---- 超分 ----

    fun downloadUpscaler(spec: UpscalerSpec) {
        startDownload(spec.id) {
            store.downloadUpscaler(spec, chip) { done, total -> onDownloadProgress(done, total, 0, 1) }
            refreshUpscalers()
        }
    }

    fun importUpscaler(uri: Uri, name: String) {
        if (downloadingId != null) return
        downloadingId = "import"
        keepAlive()
        viewModelScope.launch {
            try {
                store.importUpscaler(uri, name)
                refreshUpscalers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("导入失败")
            } finally {
                downloadingId = null
                keepAlive()
            }
        }
    }

    fun deleteUpscaler(id: String) {
        if (busy || upscaling) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                backend.stopUpscaler()
                store.deleteUpscaler(id)
            }
            refreshUpscalers()
        }
    }

    private fun refreshUpscalers() {
        upscalers = store.installedUpscalers()
        if (upscalerId !in upscalers) upscalerId = upscalers.firstOrNull()
    }

    fun upscale() {
        if (objectMaking) { error = tr("请等当前任务完成后再试"); return }
        val src = image ?: run { error = tr("超分前需载入图片"); return }
        val id = upscalerId ?: run { error = tr("请先下载或导入超分模型"); return }
        if (busy || upscaling) return
        val file = store.upscalerFile(id)
        if (!file.isFile) { error = tr("超分模型文件缺失，请重新下载"); return }
        upscaling = true
        busy = true
        status = tr("正在超分…")
        progress = null
        keepAlive()
        upscaleJob = viewModelScope.launch {
            try {
                warmJob?.cancelAndJoin()
                val session = backend.ensureUpscaler { text -> status = text }
                val started = SystemClock.elapsedRealtime()
                val meta = currentMeta
                val out = EngineClient.upscale(session, src, file.absolutePath, false)
                show(out)
                val record = JSONObject(meta ?: "{}")
                    .put("width", out.width).put("height", out.height)
                    .put("upscale", out.width / maxOf(1, src.width)).put("upscaler", id)
                    .put("upscaleMs", SystemClock.elapsedRealtime() - started).toString()
                currentMeta = record
                withContext(Dispatchers.IO) { saveHistory(out, record) }
                history = listHistory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("超分失败")
                withContext(Dispatchers.IO) { backend.stopUpscaler() }
            } finally {
                upscaling = false
                busy = false
                status = null
                progress = null
                keepAlive()
            }
        }
    }

    fun stopUpscaling() {
        upscaleJob?.cancel()
    }

    fun openImage(uri: Uri) {
        crop = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = ImageDecoder.createSource(getApplication<Application>().contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        // 大图先缩小，避免内存溢出
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > 2048) decoder.setTargetSampleSize((longest + 2047) / 2048)
                    }
                }
            }.onSuccess {
                show(it)
                clearMask()
                useAsReference = true
            }.onFailure { error = tr("无法打开该图片") }
        }
    }

    fun openHistory(file: File) {
        BitmapFactory.decodeFile(file.path)?.let(::show)
        currentMeta = runCatching { File(file.path.removeSuffix(".png") + ".json").readText() }.getOrNull()
        applyParams(file)
    }

    /** 删掉一张历史作品，连同旁边记录参数的 json。 */
    fun deleteHistory(file: File) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                file.delete()
                File(file.path.removeSuffix(".png") + ".json").delete()
            }
            history = listHistory()
        }
    }

    private fun saveHistory(bitmap: Bitmap, record: String) {
        val stamp = System.currentTimeMillis()
        File(historyDir, "$stamp.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(historyDir, "$stamp.json").writeText(record)
    }

    /** 直接分享图库里的文件，不改动画布和当前参数。 */
    /** 把图库里的一张原图复制到系统相册。 */
    fun saveHistoryToAlbum(file: File) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = app.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "pixeldream_${file.name}")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Pixel Dream")
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                    try {
                        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                }.isSuccess
            }
            // 大图是全屏弹窗，用系统提示才看得见
            android.widget.Toast.makeText(app, if (ok) tr("已保存到相册 Pictures/Pixel Dream") else tr("保存失败"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun shareHistory(file: File) {
        val app = getApplication<Application>()
        runCatching {
            val dir = File(app.cacheDir, "logs").apply { mkdirs() }
            // 清掉一小时前的旧副本
            dir.listFiles()?.filter { it.name.startsWith("pixeldream-") && it.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() }
            val copy = File(dir, "pixeldream-${file.name}")
            file.copyTo(copy, overwrite = true)
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", copy)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri("", uri)
            app.startActivity(Intent.createChooser(send, tr("分享")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { error = tr("分享失败") }
    }

    private fun listHistory(): List<File> =
        historyDir.listFiles().orEmpty().filter { it.extension == "png" }.sortedByDescending { it.name }

    /** 把历史作品旁边记录的参数填回来，方便复现。 */
    private fun applyParams(png: File) {
        val json = File(png.path.removeSuffix(".png") + ".json")
        if (busy || !json.isFile) return
        runCatching {
            val o = JSONObject(json.readText())
            models.firstOrNull { it.id == o.getString("model") }?.let(::select)
            prompt = o.getString("prompt")
            negative = o.getString("negative")
            steps = o.getInt("steps")
            cfg = o.getDouble("cfg").toFloat()
            sampler = o.getString("sampler")
            size = o.getInt("width") to o.getInt("height")
            lastSeed = o.getLong("seed")
            seedText = o.getLong("seed").toString()
        }
    }

    // ---- 生成 ----
    /** 底栏「随机」：清掉固定种子，用当前提示词再画一张。 */
    fun randomGenerate() {
        if (busy) return
        seedText = ""
        generate()
    }

    private var lastFastModel: String? = null

    /** 对话模型加载前调用：空闲时卸掉绘画引擎腾出内存。 */
    fun releaseEngine() { if (!busy) { warmJob?.cancel(); backend.stop() } }

    /** 超速模式少跑三成步数，最少 4 步（不超过原步数）。 */
    private fun effectiveSteps(): Int =
        if (io.inkrealm.app.engine.RunPrefs.mode(getApplication()) == io.inkrealm.app.engine.SpeedMode.TURBO) (steps * 7 / 10).coerceAtLeast(minOf(4, steps)) else steps

    fun generate() {
        val m = model ?: run { error = tr("请先下载或导入模型"); return }
        if (busy || prompt.isBlank()) return
        if (objectMaking) { error = tr("正在生成 3D，请稍后再出图"); return }
        if (m.type == EngineType.WAN) { generateVideo(m); return }
        val fastH3 = m.id == H3Engine.MODEL_ID
        if (fastH3 && useAsReference && image != null) {
            error = tr("该模型仅支持文生图，请关闭“图生图”")
            return
        }
        if (useAsReference && image != null && !m.canImg2Img) {
            error = tr("该模型缺少 VAE 编码器，仅支持文生图，请关闭“图生图”")
            return
        }
        if (io.inkrealm.app.core.MinorSafety.refuses(joinPrompt(fixedPrompt(m), prompt))) {
            error = tr("已拒绝：不允许生成涉及未成年人的性内容")
            return
        }
        prefs.edit().putString("prompt", prompt).putString("negative", negative).apply()
        val (w, h) = size
        // 开始前把参考图和遮罩固定下来，批量生成时每张都基于同一张原图
        val base = image?.takeIf { useAsReference }
        // 裁切框按出图比例收一下，保证贴回去不变形
        val region = base?.let { b ->
            crop?.let { c ->
                val r = io.inkrealm.app.core.CropBox.fit(c, w.toFloat() / h)
                val x = r.left.toInt().coerceIn(0, b.width - 1)
                val y = r.top.toInt().coerceIn(0, b.height - 1)
                android.graphics.Rect(x, y, x + r.width.toInt().coerceIn(1, b.width - x), y + r.height.toInt().coerceIn(1, b.height - y))
            }
        }
        fun cut(src: Bitmap) = region?.let { Bitmap.createBitmap(src, it.left, it.top, it.width(), it.height()) } ?: src
        val reference = base?.let { centerCrop(cut(it), w, h) }
        val mask = maskBitmap?.takeIf { useAsReference && base != null && it.width == base.width && it.height == base.height }
            ?.let { solidMask(centerCrop(cut(it), w, h)) }
        if (region != null && mask != null && isBlank(mask)) {
            error = tr("涂抹区域不在裁切框内，请调整裁切或重新涂抹")
            return
        }
        val firstSeed = seedText.toLongOrNull() ?: Random.nextLong(0, 0xFFFF_FFFFL)
        val subseed = subseedText.toLongOrNull() ?: 0L
        val ratio = aspectRatio.takeIf { m.type.isSdxl || m.type == EngineType.ANIMA }
        saveParams(m)
        lastSeed = firstSeed
        busy = true
        error = null
        keepAlive()
        job = viewModelScope.launch {
            try {
                warmJob?.join()
                prepareFilter()
                // 加速版 H3 走单独的引擎进程，先停掉常规引擎让出 NPU
                if (fastH3) withContext(Dispatchers.IO) { backend.stopUpscaler(); if (lastFastModel != m.id) backend.stop() }
                lastFastModel = if (fastH3) m.id else null
                var session = if (fastH3) null else backend.ensure(m, w, h) { text -> status = text }
                repeat(batch) { i ->
                    status = if (batch > 1) tr("生成中 {0}/{1}", i + 1, batch) else tr("生成中")
                    progress = 0f
                    val request = GenRequest(
                        joinPrompt(fixedPrompt(m), prompt), negative, effectiveSteps(), cfg, (firstSeed + i) and 0xFFFF_FFFFL, sampler, w, h,
                        useGpu && !m.type.needsNpu, reference, strength, livePreview, previewStride,
                        mask = mask, aspectRatio = ratio,
                        subseed = subseed, subseedStrength = subseedStrength,
                        ultrafix = ultrafix && reference != null && mask == null,
                        loras = if (fastH3) emptyList() else ownLoras(m) + userLoraList(m),
                    )
                    var result: Bitmap? = null
                    val started = SystemClock.elapsedRealtime()
                    if (fastH3) {
                        status = tr("正在加载 {0}…", m.label)
                        result = backend.h3.generate(m.dir, request.prompt, negative, w, h, request.steps, cfg, request.seed) { s, t ->
                            status = tr("生成中")
                            progress = s.toFloat() / t
                        }
                    }
                    while (result == null) {
                        try {
                            result = EngineClient.generate(session!!, request) { s, t, preview ->
                                progress = s.toFloat() / t
                                if (preview != null && !contentFilter) previewImage = preview   // 过滤开启时不显示未检测的预览
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val budget = withContext(Dispatchers.IO) { backend.lowerMapBudget(m) } ?: throw e
                            status = tr("NPU 内存映射失败，以 {0} GB 预算重试", budget)
                            progress = 0f
                            withContext(Dispatchers.IO) { backend.stop() }
                            session = backend.ensure(m, w, h) { text -> status = text }
                        }
                    }
                    val elapsed = SystemClock.elapsedRealtime() - started
                    previewImage = null
                    val picture = result
                    if (contentFilter && withContext(Dispatchers.Default) { io.inkrealm.app.engine.ContentFilter.blocks(getApplication(), picture) }) {
                        clearMask()
                        error = tr("内容过滤已隐藏这张结果")
                        return@repeat
                    }
                    // 裁切过：把结果贴回原图，框外内容原样保留
                    val output = if (region != null && base != null) pasteBack(base, picture, region) else picture
                    show(output)
                    val loras = org.json.JSONArray()
                    request.loras.forEach { (path, weight) ->
                        loras.put(JSONObject().put("name", File(path).name.removeSuffix(".safetensors")).put("weight", weight.toDouble()))
                    }
                    val record = JSONObject().put("model", m.id).put("modelName", m.label)
                        .put("prompt", prompt).put("fixedPrompt", fixedPrompt(m)).put("negative", request.negative)
                        .put("steps", request.steps).put("cfg", request.cfg.toDouble()).put("sampler", request.sampler)
                        .put("width", w).put("height", h).put("seed", request.seed)
                        .put("durationMs", elapsed).put("loras", loras).put("upscale", 1).toString()
                    currentMeta = record
                    prefs.edit().putBoolean("warm_ok_${m.id}", true).apply()
                    // 遮罩只对这一张有意义，画完就清掉，免得下一张被旧遮罩挡住
                    clearMask()
                    withContext(Dispatchers.IO) {
                        if (autoSave) runCatching { writeToGallery(output) }
                        saveHistory(output, record)
                    }
                    history = listHistory()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("生成失败")
                withContext(Dispatchers.IO) { backend.stop() }
            } finally {
                busy = false
                status = null
                progress = null
                previewImage = null
                if (unloadAfter) withContext(NonCancellable + Dispatchers.IO) { backend.stop() }
                runtimeMissing = backend.runtimeMissingBytes()
                keepAlive()
            }
        }
    }

    fun stopGenerating() {
        job?.cancel()
    }

    /** 黑底遮罩里一个要重画的像素都没有。 */
    private fun isBlank(mask: Bitmap): Boolean {
        val row = IntArray(mask.width)
        return (0 until mask.height).all { y ->
            mask.getPixels(row, 0, mask.width, 0, y, mask.width, 1)
            row.all { it and 0xFF < 8 }
        }
    }

    /** 把局部结果缩放后贴回原图；框内侧边缘做一点羽化，避免接缝。 */
    private fun pasteBack(base: Bitmap, part: Bitmap, r: android.graphics.Rect): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val patch = Bitmap.createScaledBitmap(part, r.width(), r.height(), true).copy(Bitmap.Config.ARGB_8888, true)
        patch.setHasAlpha(true)
        val f = (minOf(r.width(), r.height()) / 40f).coerceAtLeast(1f)
        val w = patch.width.toFloat()
        val h = patch.height.toFloat()
        val canvas = android.graphics.Canvas(patch)
        fun fade(x0: Float, y0: Float, x1: Float, y1: Float, area: android.graphics.RectF) {
            canvas.drawRect(area, android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(x0, y0, x1, y1, 0, -0x1000000, android.graphics.Shader.TileMode.CLAMP)
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            })
        }
        if (r.left > 0) fade(0f, 0f, f, 0f, android.graphics.RectF(0f, 0f, f, h))
        if (r.top > 0) fade(0f, 0f, 0f, f, android.graphics.RectF(0f, 0f, w, f))
        if (r.right < base.width) fade(w, 0f, w - f, 0f, android.graphics.RectF(w - f, 0f, w, h))
        if (r.bottom < base.height) fade(0f, h, 0f, h - f, android.graphics.RectF(0f, h - f, w, h))
        android.graphics.Canvas(out).drawBitmap(patch, r.left.toFloat(), r.top.toFloat(), null)
        return out
    }

    private fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val sw = maxOf(w, (src.width * scale).toInt())
        val sh = maxOf(h, (src.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(src, sw, sh, true)
        return Bitmap.createBitmap(scaled, (sw - w) / 2, (sh - h) / 2, w, h)
    }

    // ---- 保存与分享 ----
    private fun writeToGallery(bitmap: Bitmap): Uri? {
        val resolver = getApplication<Application>().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ink_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Pixel Dream")
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return uri
    }

    fun save() {
        if (isVideoModel) videoFile?.let { saveVideo(it); return }
        val bitmap = image ?: return
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) { runCatching { writeToGallery(bitmap) }.getOrNull() }
            error = if (uri != null) tr("已保存到相册 Pictures/Pixel Dream") else tr("保存失败")
        }
    }

    fun share() {
        if (isVideoModel) videoFile?.let { shareVideo(it); return }
        val bitmap = image ?: return
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) { runCatching { writeToGallery(bitmap) }.getOrNull() } ?: return@launch
            val send = Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            getApplication<Application>().startActivity(
                Intent.createChooser(send, tr("分享图片")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun onCleared() {
        ApiServer.stop()
        KeepAliveService.listening = null
        backend.stop()
        backend.stopUpscaler()
        KeepAliveService.set(getApplication(), null)
    }
}

/** 模型自带的蒸馏 LoRA（MOSS、Ideogram、Anima 2.9B）：文件在就每次出图都挂上，强度 1.0。 */
private fun ownLoras(m: io.inkrealm.app.engine.InstalledModel): List<Pair<String, Double>> =
    (io.inkrealm.app.core.DitCatalog.byId(m.id)?.ownLora ?: io.inkrealm.app.core.DitImport.extraOf(m.dir).lora)
        ?.let { java.io.File(m.dir, it) }?.takeIf { it.isFile }
        ?.let { listOf(it.absolutePath to 1.0) }.orEmpty()

/** 用户启用的 LoRA（仅 DiT 模型）。 */
private fun MainViewModel.userLoraList(m: io.inkrealm.app.engine.InstalledModel): List<Pair<String, Double>> =
    if (!m.type.isDit) emptyList()
    else userLoras.mapNotNull { f -> loraOn[f.name]?.let { f.absolutePath to it.toDouble() } }
