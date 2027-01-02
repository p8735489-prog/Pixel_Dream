package io.inkrealm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.inkrealm.app.core.CropBox
import io.inkrealm.app.i18n.tr

/** 裁切编辑器：框出要图生图的区域，框的比例跟随出图尺寸。 */
@Composable
fun CropEditor(vm: MainViewModel) {
    val image = vm.image ?: return
    val aspect = vm.size.first.toFloat() / vm.size.second
    var box by remember { mutableStateOf(vm.crop?.let { CropBox.fit(it, aspect) } ?: CropBox.full(image.width, image.height, aspect)) }
    Dialog(onDismissRequest = { vm.editingCrop = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.editingCrop = false }) { Icon(Icons.Outlined.Close, tr("取消")) }
                    Text(tr("裁切区域"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = { vm.applyCrop(null) }) { Icon(Icons.Outlined.RestartAlt, tr("重置")) }
                    FilledIconButton(onClick = { vm.applyCrop(box) }) { Icon(Icons.Outlined.Check, tr("完成")) }
                }
                val primary = MaterialTheme.colorScheme.primary
                val bitmap = remember(image) { image.asImageBitmap() }
                Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black).padding(16.dp)) {
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(image, aspect) {
                            var corner = -1
                            var active = false
                            detectDragGestures(
                                onDragStart = { p ->
                                    val s = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                                    val ox = (size.width - image.width * s) / 2
                                    val oy = (size.height - image.height * s) / 2
                                    val x = (p.x - ox) / s
                                    val y = (p.y - oy) / s
                                    val reach = 36.dp.toPx() / s
                                    corner = box.corners().indexOfFirst { (cx, cy) -> kotlin.math.hypot(cx - x, cy - y) < reach }
                                    active = corner >= 0 || box.contains(x, y)
                                },
                            ) { change, drag ->
                                if (!active) return@detectDragGestures
                                change.consume()
                                val s = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                                box = if (corner < 0) box.moved(drag.x / s, drag.y / s, image.width, image.height)
                                else box.resized(corner, drag.x / s, drag.y / s, image.width, image.height, aspect)
                            }
                        },
                    ) {
                        val s = minOf(size.width / image.width, size.height / image.height)
                        val ox = (size.width - image.width * s) / 2
                        val oy = (size.height - image.height * s) / 2
                        drawImage(
                            bitmap, dstOffset = IntOffset(ox.toInt(), oy.toInt()),
                            dstSize = IntSize((image.width * s).toInt(), (image.height * s).toInt()),
                        )
                        val l = ox + box.left * s
                        val t = oy + box.top * s
                        val w = box.width * s
                        val h = box.height * s
                        val shade = Color.Black.copy(alpha = 0.55f)
                        drawRect(shade, Offset(ox, oy), Size(image.width * s, t - oy))
                        drawRect(shade, Offset(ox, t + h), Size(image.width * s, oy + image.height * s - t - h))
                        drawRect(shade, Offset(ox, t), Size(l - ox, h))
                        drawRect(shade, Offset(l + w, t), Size(ox + image.width * s - l - w, h))
                        drawRect(primary, Offset(l, t), Size(w, h), style = Stroke(2.dp.toPx()))
                        for (i in 1..2) {
                            drawLine(Color.White.copy(alpha = 0.4f), Offset(l + w * i / 3, t), Offset(l + w * i / 3, t + h))
                            drawLine(Color.White.copy(alpha = 0.4f), Offset(l, t + h * i / 3), Offset(l + w, t + h * i / 3))
                        }
                        box.corners().forEach { (cx, cy) -> drawCircle(primary, 8.dp.toPx(), Offset(ox + cx * s, oy + cy * s)) }
                    }
                }
                Text(
                    tr("只重绘框内区域，保存时保留整张图片"), Modifier.align(Alignment.CenterHorizontally).padding(12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
