package io.inkrealm.app.ui

import io.inkrealm.app.ui.liquid.GlassParams
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.Backdrop
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.clipToBounds

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

import io.inkrealm.app.ui.liquid.glass

import io.inkrealm.app.i18n.tr
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** 画布：固定不动。没有图片时显示像素图标和一句问候。 */
@Composable
fun CanvasArea(vm: MainViewModel, modifier: Modifier) {
    val (w, h) = vm.size
    val empty = vm.image == null && vm.previewImage == null

    Box(
        modifier
            .padding(vertical = 8.dp)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        if (empty && vm.videoFile == null) BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // 空间不够（键盘弹出、小屏）时不画，避免和面板重叠
            if (maxHeight > 120.dp) EmptyCanvas((maxHeight - 56.dp).coerceAtMost(168.dp))
        }
        if (!empty) Box(
            Modifier
                .padding(8.dp)
                .aspectRatio(w.toFloat() / h)
                .clip(MaterialTheme.shapes.medium)
                .pointerInput(vm.maskMode) {
                    if (vm.maskMode) {
                        // 坐标是相对这张图框的，正好换算成 0..1
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            vm.paintMask(down.position.x / size.width, down.position.y / size.height)
                            down.consume()
                            drag(down.id) { change ->
                                vm.paintMask(change.position.x / size.width, change.position.y / size.height)
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            (vm.previewImage ?: vm.image)?.let {
                Image(it.asImageBitmap(), tr("当前图片"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            // 遮罩盖在图上：读一下版本号，内容变了才会重绘
            val maskVersion = vm.maskVersion
            if (maskVersion >= 0) {
                vm.mask?.let {
                    Image(
                        it.asImageBitmap(), tr("遮罩"), Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit, alpha = 0.5f,
                    )
                }
            }
        }
        // 视频模型：生成完直接在画布里循环播放
        vm.videoFile?.takeIf { vm.isVideoModel }?.let { file ->
            VideoPlayer(file, Modifier.fillMaxSize())
            FilledTonalIconButton(onClick = vm::closeVideo, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Outlined.Close, tr("关闭视频"))
            }
        }
        if (vm.busy) {
            val backdrop = LocalGlassBackdrop.current
            val shape = MaterialTheme.shapes.large
            val params = LocalThemeController.current?.state?.glass ?: io.inkrealm.app.ui.liquid.GlassParams()
            Surface(
                Modifier.align(Alignment.BottomCenter).padding(12.dp).enterRise()
                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                    .then(if (backdrop != null) Modifier.glass(backdrop, params, shape, 0.5f) else Modifier),
                shape = shape,
                color = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.widthIn(min = 240.dp, max = 320.dp).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(vm.status ?: tr("准备中"), style = MaterialTheme.typography.labelLarge)
                    }
                    if (vm.isVideoModel) {
                        // 视频一跑几分钟，手机会发烫：可以暂停让它降温再继续
                        AppTonalButton(onClick = vm::togglePause) { Text(if (vm.videoPaused) tr("继续") else tr("暂停（散热）")) }
                    }
                    Spacer(Modifier.height(8.dp))
                    val p = vm.progress
                    if (p == null) {
                        IndeterminateWavyProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        SmoothLinearWavyProgressIndicator(p, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${(p * 100).toInt()}%",
                            Modifier.align(Alignment.End),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 问候语：前四句按时间段，其余随时可用。 */
private val greetings = listOf("早上好", "中午好", "下午好", "晚上好")
private val prompts = listOf("今天画点什么", "今天要怎么做", "想看见什么画面", "描述你心中的画面", "从一个词开始", "让灵感落下第一个像素")

/** 和应用图标一致的像素相册，坐标是 16×16 的格子。每行：起点 x、y、宽、高。 */
private val FRAME = listOf(intArrayOf(2, 2, 12, 1), intArrayOf(1, 3, 14, 10), intArrayOf(2, 13, 12, 1))
private val SUN = listOf(intArrayOf(4, 4, 2, 1), intArrayOf(3, 5, 4, 2), intArrayOf(4, 7, 2, 1))
private val HILL = listOf(
    intArrayOf(12, 7, 1, 1), intArrayOf(11, 8, 3, 1), intArrayOf(5, 9, 1, 1), intArrayOf(10, 9, 5, 1),
    intArrayOf(4, 10, 3, 1), intArrayOf(9, 10, 6, 1), intArrayOf(2, 11, 13, 2),
)

private fun DrawScope.pixels(rects: List<IntArray>, color: Color) {
    val cell = size.width / 16
    // 多画半个像素，避免格子之间出现缝
    for ((x, y, w, h) in rects.map { it.toList() }) drawRect(color, Offset(x * cell, y * cell), Size(w * cell + 0.5f, h * cell + 0.5f))
}

/** 液态玻璃版：太阳和山先画进单独的图层，再盖一块真实折射、模糊它们的玻璃相框。 */
@Composable
private fun GlassAlbum(art: Dp, page: Backdrop) {
    val own = rememberLayerBackdrop()
    val params = (LocalThemeController.current?.state?.glass ?: GlassParams()).copy(
        blur = 2f, refractionHeight = 14f, refractionAmount = 28f, dispersion = true,
    )
    val c = MaterialTheme.colorScheme
    val cell = art / 16
    Box(Modifier.size(art)) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().layerBackdrop(own)) {
            pixels(SUN, c.tertiary)
            pixels(HILL, c.primary)
        }
        // 折射效果只支持圆角形状，这里用一格大小的圆角对应像素相框
        Box(
            Modifier.padding(horizontal = cell, vertical = cell * 2).fillMaxSize()
                .glass(rememberCombinedBackdrop(page, own), params, RoundedCornerShape(cell * 1.5f), color = c.surface, shadow = true),
        )
    }
}

@Composable
private fun EmptyCanvas(art: androidx.compose.ui.unit.Dp) {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val now = greetings[when (hour) { in 5..10 -> 0; in 11..13 -> 1; in 14..17 -> 2; else -> 3 }]
    // 存下标而不是文字：切换语言后同一句话跟着换
    val pick = androidx.compose.runtime.saveable.rememberSaveable { (0..prompts.size).random() }
    val c = MaterialTheme.colorScheme
    val glass = LocalGlassBackdrop.current
    val caption = c.primary.copy(alpha = 0.8f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (glass != null) GlassAlbum(art.coerceAtMost(112.dp), glass)
        else androidx.compose.foundation.Canvas(Modifier.size(art)) {
            pixels(FRAME, c.primaryContainer)
            pixels(SUN, c.tertiary)
            pixels(HILL, c.primary)
        }
        Spacer(Modifier.height(12.dp))
        Text(tr(if (pick == prompts.size) now else prompts[pick]), color = caption, style = MaterialTheme.typography.titleMedium)
    }
}

/** 循环播放一个本地 MP4。 */
@Composable
fun VideoPlayer(file: java.io.File, modifier: Modifier = Modifier) {
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = modifier,
        factory = { ctx ->
            android.widget.VideoView(ctx).apply {
                setOnPreparedListener { mp -> mp.isLooping = true; start() }
            }
        },
        update = { view ->
            // 同一个文件不重复设置，否则每次重组都会从头播放
            if (view.tag != file.path) { view.tag = file.path; view.setVideoPath(file.path); view.start() }
        },
    )
}
