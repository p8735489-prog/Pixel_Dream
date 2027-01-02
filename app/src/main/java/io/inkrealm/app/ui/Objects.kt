package io.inkrealm.app.ui

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.inkrealm.app.engine.Trellis
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.three.ObjectView
import java.io.File
import java.text.DateFormat
import java.util.Date

/** 图库的 3D 页：用画布上的图生成模型，展示台里旋转、缩放、导出。 */
@Composable
internal fun ObjectGallery(vm: MainViewModel, tabs: @Composable () -> Unit) {
    var viewing by remember { mutableStateOf<File?>(null) }
    var removing by remember { mutableStateOf<File?>(null) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshObjects() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs()
        if (!Trellis.supported(vm.chip, vm.ramBytes)) {
            Text(tr("3D 需要骁龙 8 Gen 2 或更新芯片，且运行内存 12 GB 以上"), style = MaterialTheme.typography.bodyMedium)
        } else {
            Section("TRELLIS.2") {
                val job = vm.objectStatus
                if (job != null) {
                    Text(job, style = MaterialTheme.typography.bodySmall)
                    SmoothLinearWavyProgressIndicator(vm.objectProgress, Modifier.fillMaxWidth())
                    AppTextButton(onClick = vm::cancelObject) { Text(tr("停止")) }
                } else if (!vm.objectReady) {
                    Text(tr("需下载约 {0} GB 模型（实验功能）", "%.1f".format(vm.objectMissing / 1e9)), style = MaterialTheme.typography.bodySmall)
                    AppButton(onClick = vm::downloadObjectModel) { Text(tr("下载")) }
                } else {
                    Text(tr("把画布上的图片变成 3D 模型；纯色背景或透明底效果最好"), style = MaterialTheme.typography.bodySmall)
                    AppButton(onClick = vm::makeObject, enabled = vm.image != null && !vm.busy) { Text(tr("用画布图片生成")) }
                    AppTextButton(onClick = { clearing = true }) { Text(tr("删除 3D 模型文件")) }
                }
            }
        }
        vm.objects.forEach { file ->
            Surface(onClick = { viewing = file }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ViewInAr, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(DateFormat.getDateTimeInstance().format(Date(file.nameWithoutExtension.toLongOrNull() ?: 0L)), style = MaterialTheme.typography.titleSmall)
                        Text("GLB · %.1f MB".format(file.length() / 1e6), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { removing = file }) { Icon(Icons.Outlined.Delete, tr("删除")) }
                }
            }
        }
    }
    ConfirmDelete(removing?.name, { removing = null }) { removing?.let(vm::deleteObject); removing = null }
    ConfirmDelete("TRELLIS.2".takeIf { clearing }, { clearing = false }) { vm.deleteObjectModel(); clearing = false }
    viewing?.let { Stage(it) { viewing = null } }
}

/** 全屏展示台：单指旋转，双指缩放和平移。 */
@Composable
private fun Stage(file: File, close: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val c = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.surfaceContainerHighest, c.surface)))) {
            ObjectView(file, Modifier.fillMaxSize(), fullScreen = true, onFailed = { message = tr("这台手机无法显示该模型") })
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                FilledTonalIconButton(onClick = close) { Icon(Icons.Outlined.Close, tr("收起")) }
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(onClick = {
                    val uri = export(context, file)
                    if (uri == null) message = tr("保存失败") else {
                        val send = Intent(Intent.ACTION_SEND).setType("model/gltf-binary").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, tr("分享")))
                    }
                }) { Icon(Icons.Outlined.Share, tr("分享")) }
                FilledTonalIconButton(onClick = {
                    message = if (export(context, file) != null) tr("已保存到下载目录 Pixel Dream") else tr("保存失败")
                }) { Icon(Icons.Outlined.Download, tr("导出")) }
            }
            message?.let { Text(it, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) }
        }
    }
}

private fun export(context: android.content.Context, file: File): Uri? = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "pixeldream_${file.name}")
        put(MediaStore.Downloads.MIME_TYPE, "model/gltf-binary")
        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pixel Dream")
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
    resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    uri
}.getOrNull()

/** 商店里的 TRELLIS.2 卡片：下载、停止和删除都在这里，和图库 3D 页共用同一份状态。 */
@Composable
internal fun ObjectStoreCard(vm: MainViewModel) {
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshObjects() }
    Section(tr("3D 模型") + " · TRELLIS.2") {
        val job = vm.objectStatus
        if (!Trellis.supported(vm.chip, vm.ramBytes)) {
            Text(tr("3D 需要骁龙 8 Gen 2 或更新芯片，且运行内存 12 GB 以上"), style = MaterialTheme.typography.bodySmall)
        } else if (job != null) {
            Text(job, style = MaterialTheme.typography.bodySmall)
            SmoothLinearWavyProgressIndicator(vm.objectProgress, Modifier.fillMaxWidth())
            AppTextButton(onClick = vm::cancelObject) { Text(tr("停止")) }
        } else if (vm.objectReady) {
            Text(tr("已安装，在图库的 3D 页使用"), style = MaterialTheme.typography.bodySmall)
            AppTextButton(onClick = { clearing = true }) { Text(tr("删除 3D 模型文件")) }
        } else {
            Text(tr("需下载约 {0} GB 模型（实验功能）", "%.1f".format(vm.objectMissing / 1e9)), style = MaterialTheme.typography.bodySmall)
            AppButton(onClick = vm::downloadObjectModel) { Text(tr("下载")) }
        }
    }
    ConfirmDelete("TRELLIS.2".takeIf { clearing }, { clearing = false }) { vm.deleteObjectModel(); clearing = false }
}
