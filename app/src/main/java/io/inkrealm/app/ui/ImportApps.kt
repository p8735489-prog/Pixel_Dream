package io.inkrealm.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.inkrealm.app.engine.ScanResult
import io.inkrealm.app.engine.ShizukuAccess
import io.inkrealm.app.i18n.tr

private const val NIGHTMARE = "/storage/emulated/0/Android/data/com.abrah.nightmare/files/models/"

/** 从其他绘画应用提取模型与 LoRA。 */
@Composable
fun ImportFromApps(vm: MainViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var nightmare by remember { mutableStateOf(true) }
    var path by remember { mutableStateOf(NIGHTMARE) }
    var reference by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScanResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val private = "/Android/data/" in path

    fun reset() { result = null; message = null }
    fun scan() {
        reset()
        if (private) {
            if (!ShizukuAccess.granted()) {
                message = if (ShizukuAccess.running()) tr("请授予 Shizuku 权限后重新扫描") else tr("读取其他应用的私有目录需要 Shizuku。请安装并启动 Shizuku 后重试。")
                ShizukuAccess.request()
                return
            }
        } else if (!Environment.isExternalStorageManager()) {
            message = tr("请授予“所有文件访问”权限后重新扫描")
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName)))
            return
        }
        vm.scanModels(path) {
            result = it
            message = when {
                it == null -> tr("无法读取该目录")
                it.models.isEmpty() && it.loras.isEmpty() -> tr("目录中没有模型")
                else -> null
            }
        }
    }

    @Composable
    fun Mode(selected: Boolean, enabled: Boolean, title: String, note: String, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().selectable(selected, enabled = enabled, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, null, enabled = enabled)
            Column(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("从其他应用导入")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilterChip(nightmare, { nightmare = true; path = NIGHTMARE; reference = false; reset() }, label = { Text("Nightmare") })
                    AppFilterChip(!nightmare, { nightmare = false; path = "/storage/emulated/0/Download/models/"; reset() }, label = { Text(tr("自定义")) })
                }
                OutlinedTextField(path, { path = it; reset() }, Modifier.fillMaxWidth(), readOnly = nightmare, textStyle = MaterialTheme.typography.bodySmall)
                Mode(reference && !private, !private, tr("直接使用源目录"), if (private) tr("其他应用的私有目录不支持") else tr("节省存储空间；源文件删除后模型失效")) { reference = true }
                Mode(!reference || private, true, tr("复制到 Pixel Dream 私有目录"), tr("适合更换应用；会占用额外存储空间")) { reference = false }
                AppTonalButton(onClick = ::scan) { Text(tr("扫描")) }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                result?.models?.forEach { m ->
                    val state = when {
                        m.installed -> tr("已安装")
                        m.type == null -> tr("不支持") + " · " + m.problem.orEmpty()
                        else -> tr("支持") + " · " + m.type.flag
                    }
                    Text("${m.name}  —  $state", style = MaterialTheme.typography.bodyMedium)
                }
                result?.loras?.forEach { Text("LoRA  —  " + it.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            val models = result?.models.orEmpty().filter { it.type != null && !it.installed }
            val loras = result?.loras.orEmpty()
            val count = models.size + loras.size
            AppTextButton(onClick = { vm.importScanned(path, models, loras, reference && !private); onDismiss() }, enabled = count > 0) {
                Text(tr("导入 {0} 项", count))
            }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(tr("取消")) } },
    )
}
