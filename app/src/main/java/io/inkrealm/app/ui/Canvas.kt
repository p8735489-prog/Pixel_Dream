package io.inkrealm.app.ui

import io.inkrealm.app.ui.liquid.glass

import io.inkrealm.app.i18n.tr
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** 棋盘格画布，中间是“生成区域”，支持双指缩放和平移。 */
@Composable
fun CanvasArea(vm: MainViewModel, modifier: Modifier) {
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val (w, h) = vm.size
    // 涂遮罩时把视图复位，否则手指落点和图上的位置对不上
    LaunchedEffect(vm.maskMode) {
        if (vm.maskMode) {
            zoom = 1f
            pan = Offset.Zero
        }
    }

    Box(
        modifier
            .padding(vertical = 8.dp)
            .clipToBounds()
            .pointerInput(vm.maskMode) {
                if (!vm.maskMode) {
                    detectTransformGestures { _, drag, scale, _ ->
                        zoom = (zoom * scale).coerceIn(0.5f, 6f)
                        pan += drag
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(8.dp)
                .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y)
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
            if (vm.image == null && vm.previewImage == null) {
                PixelPicture(Modifier.align(Alignment.Center))
            } else {
                Text(
                    tr("生成区域 {0}×{1}", w, h),
                    Modifier.padding(8.dp)
                        .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.8f), MaterialTheme.shapes.small)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelMedium,
                )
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
        if (vm.image != null && (zoom != 1f || pan != Offset.Zero)) {
            AppTonalButton(
                onClick = { zoom = 1f; pan = Offset.Zero },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) { Text(tr("复位视图")) }
        }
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

/** 空画布上的像素风图片图标。 */
@Composable
private fun PixelPicture(modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.outline
    androidx.compose.foundation.Canvas(modifier.size(64.dp, 56.dp)) {
        val u = size.width / 16f
        fun block(x: Int, y: Int, w: Int, h: Int) = drawRect(ink, Offset(x * u, y * u), androidx.compose.ui.geometry.Size(w * u, h * u))
        block(1, 0, 14, 1); block(1, 13, 14, 1); block(0, 1, 1, 12); block(15, 1, 1, 12)
        // 山形：每一列的高度
        intArrayOf(2, 2, 3, 4, 3, 2, 3, 4, 5, 6, 5, 4).forEachIndexed { i, h -> block(2 + i, 12 - h, 1, h) }
    }
}
