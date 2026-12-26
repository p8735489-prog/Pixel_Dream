package io.inkrealm.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.inkrealm.app.engine.FoundModel
import io.inkrealm.app.i18n.tr

private const val NIGHTMARE = "/storage/emulated/0/Android/data/com.abrah.nightmare/files/models/"

/** 从其他绘画应用复制模型：Nightmare 的固定目录，或自己填路径。 */
@Composable
fun ImportFromApps(vm: MainViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var nightmare by remember { mutableStateOf(true) }
    var path by remember { mutableStateOf(NIGHTMARE) }
    var found by remember { mutableStateOf<List<FoundModel>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun scan() {
        if (!Environment.isExternalStorageManager()) {
            message = tr("请先授予“所有文件访问”权限，返回后再扫描")
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName)))
            return
        }
        found = null
        vm.scanModels(path) { result ->
            found = result
            message = when {
                result == null && path.contains("/Android/data") ->
                    tr("系统禁止读取其他应用的 Android/data 目录。请用文件管理器把 models 文件夹复制到 Download，再选“自定义”填入新路径。")
                result == null -> tr("读不到这个目录")
                result.isEmpty() -> tr("目录里没有模型")
                else -> null
            }
        }
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("从其他应用导入")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilterChip(nightmare, { nightmare = true; path = NIGHTMARE; found = null; message = null }, label = { Text("Nightmare") })
                    AppFilterChip(!nightmare, { nightmare = false; path = "/storage/emulated/0/Download/models/"; found = null; message = null }, label = { Text(tr("自定义")) })
                }
                OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), readOnly = nightmare, textStyle = MaterialTheme.typography.bodySmall)
                AppTonalButton(onClick = ::scan) { Text(tr("扫描")) }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                found?.forEach { m ->
                    val state = when {
                        m.installed -> tr("已安装")
                        m.type == null -> tr("不支持")
                        else -> tr("支持") + " · " + m.type.flag
                    }
                    Text("${m.dir.name}  —  $state", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            val ready = found.orEmpty().filter { it.type != null && !it.installed }
            AppTextButton(onClick = { vm.importFolders(ready); onDismiss() }, enabled = ready.isNotEmpty()) { Text(tr("导入 {0} 个", ready.size)) }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(tr("取消")) } },
    )
}
