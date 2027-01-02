package io.inkrealm.app.ui

import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import android.view.WindowManager
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import android.widget.Toast
import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutSlowInEasing
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.inkrealm.app.i18n.tr
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private fun timeOf(file: File) = Date(file.nameWithoutExtension.toLongOrNull() ?: file.lastModified())

/** 图库：按日期分组的缩略图，点开进入大图查看。 */
@Composable
fun HistoryPanel(vm: MainViewModel) {
    var kind by rememberSaveable { mutableStateOf(0) }
    val tabs: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppFilterChip(kind == 0, { kind = 0 }, label = { Text(tr("图片")) })
            AppFilterChip(kind == 1, { kind = 1 }, label = { Text(tr("视频")) })
            AppFilterChip(kind == 2, { kind = 2 }, label = { Text("3D") })
        }
    }
    if (kind == 1) { VideoHistory(vm, tabs); return }
    if (kind == 2) { ObjectGallery(vm, tabs); return }
    if (vm.history.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(LocalBarPadding.current).padding(16.dp), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.align(Alignment.TopStart)) { tabs() }
            Column(
                Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Outlined.Collections, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Text(tr("暂无作品"), style = MaterialTheme.typography.titleMedium)
                Text(tr("生成的作品将显示在此处"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    val history = vm.history
    val days = remember(history) { history.groupBy { DateFormat.getDateInstance(DateFormat.LONG).format(timeOf(it)) } }
    LazyVerticalGrid(
        GridCells.Adaptive(112.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp,
            top = LocalBarPadding.current.calculateTopPadding() + 8.dp,
            bottom = LocalBarPadding.current.calculateBottomPadding() + 8.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { tabs() }
        days.forEach { (day, files) ->
            item(key = day, span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                    Text(day, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    Text("${files.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(files, key = { it.name }) { file -> Thumbnail(file) { viewing = history.indexOf(file) } }
        }
    }
    viewing?.let { start -> Viewer(vm, start.coerceIn(0, history.lastIndex)) { viewing = null } }
}

@Composable
private fun Thumbnail(file: File, onClick: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 3 }) }
    }
    Box(
        Modifier.aspectRatio(1f).pressScale(0.94f).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
    ) {
        bitmap?.let { Image(it.asImageBitmap(), tr("历史作品"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** 大图：左右滑动切换，双指缩放，双击放大，单击隐藏按钮，可展开图片详情。 */
@Composable
private fun Viewer(vm: MainViewModel, start: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(start) { vm.history.size }
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val file = vm.history.getOrNull(pager.currentPage) ?: return
    Dialog(onDismissRequest = { if (details) details = false else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // 液态玻璃下大图页半透明，并模糊后面的内容
        val glass = uiStyle() == UiStyle.GLASS
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (glass && window != null) {
                window.setDimAmount(0f)
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.also { it.blurBehindRadius = 90 }
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (glass) 0.5f else 1f))) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, pageSpacing = 16.dp, key = { vm.history.getOrNull(it)?.name ?: it }) { page ->
                vm.history.getOrNull(page)?.let { item ->
                    ZoomImage(item, pager.currentPage == page, onZoom = { zoomed = it }) { if (details) details = false else chrome = !chrome }
                }
            }
            AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OverlayIconButton(Icons.Outlined.Close, tr("关闭"), onClick = onClose)
                    Text(
                        "${pager.currentPage + 1} / ${vm.history.size}", Modifier.weight(1f), color = Color.White,
                        style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    OverlayIconButton(Icons.Outlined.Delete, tr("删除")) {
                        if (vm.history.size <= 1) onClose()
                        vm.deleteHistory(file)
                    }
                }
            }
            AnimatedVisibility(chrome && !details, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                Surface(Modifier.navigationBarsPadding().padding(bottom = 16.dp), shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.14f), contentColor = Color.White) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Action(Icons.Outlined.Info, tr("详情")) { details = true }
                        Action(Icons.Outlined.Brush, tr("继续创作")) { vm.openHistory(file); onClose() }
                        Action(Icons.Outlined.SaveAlt, tr("保存")) { vm.saveHistoryToAlbum(file) }
                        Action(Icons.Outlined.Share, tr("分享")) { vm.shareHistory(file) }
                        Action(Icons.Outlined.ContentCopy, tr("复制参数")) { copyParams(context, file) }
                    }
                }
            }
            AnimatedVisibility(
                details, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(Motion.DurationLong, easing = Motion.EmphasizedDecelerate)) { it },
                exit = slideOutVertically(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)) { it },
            ) {
                Details(file) { details = false }
            }
        }
    }
}

@Composable
private fun Action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ZoomImage(file: File, current: Boolean, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) } }
    var scale by remember { mutableFloatStateOf(1f) }
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    val tap by rememberUpdatedState(onTap)
    val scope = rememberCoroutineScope()
    var anim by remember { mutableStateOf<Job?>(null) }
    fun apply(next: Float, dx: Float, dy: Float, width: Int, height: Int) {
        scale = next.coerceIn(1f, 6f)
        x = (x + dx).coerceIn(-width * (scale - 1) / 2, width * (scale - 1) / 2)
        y = (y + dy).coerceIn(-height * (scale - 1) / 2, height * (scale - 1) / 2)
        onZoom(scale > 1.01f)
    }
    // 双击：以点击处为中心平滑放大，再次双击平滑还原
    fun doubleTap(px: Float, py: Float, width: Int, height: Int) {
        val target = if (scale > 1.01f) 1f else 2.5f
        val startScale = scale
        val startX = x
        val startY = y
        val endX = (width / 2f - px) * (target - 1)
        val endY = (height / 2f - py) * (target - 1)
        anim?.cancel()
        onZoom(target > 1f)
        anim = scope.launch {
            animate(0f, 1f, animationSpec = tween(280, easing = FastOutSlowInEasing)) { f, _ ->
                scale = startScale + (target - startScale) * f
                x = startX + (endX - startX) * f
                y = startY + (endY - startY) * f
            }
        }
    }
    // 翻到别的页后复位
    LaunchedEffect(current) { if (!current) { scale = 1f; x = 0f; y = 0f } else onZoom(scale > 1.01f) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { doubleTap(it.x, it.y, size.width, size.height) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moved = 0f
                    var dragging = false
                    do {
                        val event = awaitPointerEvent()
                        // 只有双指或已放大时接管手势，否则留给左右翻页
                        if (event.changes.size > 1 || scale > 1.01f) {
                            val pan = event.calculatePan()
                            // 手指没挪动时不能吃掉事件，否则放大后的双击缩小、单击都失效
                            moved += pan.getDistance()
                            if (event.changes.size > 1 || moved > viewConfiguration.touchSlop) dragging = true
                            if (!dragging) continue
                            anim?.cancel()
                            apply(scale * event.calculateZoom(), pan.x, pan.y, size.width, size.height)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(
                it.asImageBitmap(), tr("历史作品"),
                Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = x; translationY = y },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun Details(file: File, onClose: () -> Unit) {
    val record by produceState<JSONObject?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { JSONObject(File(file.path.removeSuffix(".png") + ".json").readText()) }.getOrDefault(JSONObject())
        }
    }
    val o = record ?: JSONObject()
    val missing = tr("未记录")
    fun text(key: String) = o.optString(key).ifEmpty { missing }
    val size = if (o.has("width")) "${o.optInt("width")} × ${o.optInt("height")}" else missing
    val time = if (o.has("durationMs")) tr("{0} 秒", "%.1f".format(o.optLong("durationMs") / 1000.0)) else missing
    val upscale = when {
        !o.has("upscale") -> missing
        o.optInt("upscale") <= 1 -> tr("未启用")
        else -> "×${o.optInt("upscale")}  ${o.optString("upscaler")}"
    }
    val loras = o.optJSONArray("loras")?.let { list ->
        (0 until list.length()).joinToString("\n") { i ->
            val l = list.getJSONObject(i)
            "${l.optString("name")}  ·  ${"%.2f".format(l.optDouble("weight"))}"
        }.ifEmpty { tr("无") }
    } ?: missing

    Surface(
        Modifier.fillMaxWidth().fillMaxHeight(0.62f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).size(36.dp, 4.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)),
            )
            Row(Modifier.padding(start = 24.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("图片详情"), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(timeOf(file)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.ExpandMore, tr("收起")) }
            }
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Info(tr("模型"), o.optString("modelName").ifEmpty { text("model") })
                    Pair2(tr("推理时间"), time, tr("图片尺寸"), size)
                    Pair2(tr("步数"), text("steps"), "CFG", text("cfg"))
                    Pair2(tr("采样器"), text("sampler"), tr("超分放大"), upscale)
                    Info("LoRA", loras)
                    Info(tr("正面提示词"), text("prompt"))
                    Info(tr("反面提示词"), if (o.has("negative")) o.optString("negative").ifEmpty { tr("无") } else missing)
                    Info(tr("种子"), text("seed"))
                }
            }
        }
    }
}

@Composable
private fun Info(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth()) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Pair2(first: String, a: String, second: String, b: String) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Info(first, a, Modifier.weight(1f).fillMaxHeight())
        Info(second, b, Modifier.weight(1f).fillMaxHeight())
    }
}

/** 把这张图的生成参数复制成文本。 */
private fun copyParams(context: Context, image: File) {
    val o = runCatching { JSONObject(File(image.path.removeSuffix(".png") + ".json").readText()) }.getOrNull()
    if (o == null) {
        Toast.makeText(context, tr("这张图没有记录参数"), Toast.LENGTH_SHORT).show()
        return
    }
    fun line(label: String, key: String) = o.optString(key).takeIf { it.isNotEmpty() }?.let { "$label: $it" }
    val loras = o.optJSONArray("loras")?.let { list ->
        (0 until list.length()).joinToString(", ") { i ->
            val l = list.getJSONObject(i)
            "${l.optString("name")} (${"%.2f".format(Locale.US, l.optDouble("weight"))})"
        }
    }.orEmpty()
    val text = listOfNotNull(
        line(tr("正面提示词"), "prompt"), line(tr("固定提示词"), "fixedPrompt"), line(tr("反面提示词"), "negative"),
        line(tr("模型"), "modelName"), line(tr("种子"), "seed"), line(tr("步数"), "steps"), line("CFG", "cfg"),
        line(tr("采样器"), "sampler"),
        if (o.has("width")) "${tr("图片尺寸")}: ${o.optInt("width")}x${o.optInt("height")}" else null,
        loras.takeIf { it.isNotEmpty() }?.let { "LoRA: $it" },
    ).joinToString("\n")
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("params", text))
    Toast.makeText(context, tr("参数已复制"), Toast.LENGTH_SHORT).show()
}
