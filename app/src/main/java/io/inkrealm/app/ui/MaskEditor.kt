package io.inkrealm.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.inkrealm.app.i18n.tr

/** 全屏涂抹式局部重绘：手指涂过的区域会被重新绘制。交互参照 Local Dream。 */
@Composable
fun MaskEditor(vm: MainViewModel) {
    val image = vm.image ?: return
    Dialog(onDismissRequest = vm::closeMaskEditor, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.clearMask(); vm.closeMaskEditor() }) { Icon(Icons.Outlined.Close, tr("取消")) }
                    Text(tr("局部重绘"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    FilledIconButton(onClick = vm::closeMaskEditor) { Icon(Icons.Outlined.Check, tr("完成")) }
                }
                if (vm.model?.canImg2Img != true) {
                    Text(
                        tr("当前模型不支持局部重绘，请切换到带 VAE 编码器的 SD 1.5 或 SDXL 模型。"),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.aspectRatio(image.width.toFloat() / image.height).pointerInput(image) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                var x = down.position.x / size.width
                                var y = down.position.y / size.height
                                vm.beginStroke()
                                vm.smear(x, y, x, y)
                                down.consume()
                                drag(down.id) { change ->
                                    val nx = change.position.x / size.width
                                    val ny = change.position.y / size.height
                                    vm.smear(x, y, nx, ny)
                                    x = nx
                                    y = ny
                                    change.consume()
                                }
                            }
                        },
                    ) {
                        Image(image.asImageBitmap(), tr("当前图片"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        // 读版本号，遮罩内容变化后重绘
                        if (vm.maskVersion >= 0) vm.mask?.let {
                            Image(
                                it.asImageBitmap().also { bitmap -> bitmap.prepareToDraw() }, tr("遮罩"), Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit, alpha = 0.55f,
                                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
                Text(tr("笔刷 {0}", vm.brushSize.toInt()), style = MaterialTheme.typography.labelMedium)
                ThemedSlider(vm.brushSize, { vm.brushSize = it }, 6f..96f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppFilterChip(!vm.eraser, { vm.eraser = false }, label = { Text(tr("涂抹")) })
                    AppFilterChip(vm.eraser, { vm.eraser = true }, label = { Text(tr("橡皮擦")) })
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = vm::undoStroke, enabled = vm.maskSteps > 0) { Icon(Icons.AutoMirrored.Outlined.Undo, tr("撤销")) }
                    IconButton(onClick = vm::invertMask) { Icon(Icons.Outlined.InvertColors, tr("反选")) }
                    IconButton(onClick = vm::clearMask) { Icon(Icons.Outlined.DeleteOutline, tr("清空遮罩")) }
                }
            }
        }
    }
}
