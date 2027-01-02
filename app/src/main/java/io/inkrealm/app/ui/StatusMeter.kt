package io.inkrealm.app.ui

import android.app.ActivityManager
import android.content.Context
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.inkrealm.app.i18n.tr
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 运行内存占用，单位字节。 */
data class RamUse(val app: Long, val used: Long, val total: Long)

/** 本应用占用按同一用户下所有进程（含引擎子进程）的常驻内存相加；/proc 里只看得到自己的进程。 */
private fun readRam(context: Context): RamUse {
    val info = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    val page = Os.sysconf(OsConstants._SC_PAGESIZE)
    val app = File("/proc").listFiles().orEmpty().filter { it.name.toIntOrNull() != null }.sumOf { dir ->
        runCatching {
            if (Os.stat(dir.path).st_uid != android.os.Process.myUid()) 0L
            else File(dir, "statm").readText().split(' ')[1].toLong() * page
        }.getOrDefault(0L)
    }
    val used = info.totalMem - info.availMem
    return RamUse(app.coerceAtMost(used), used, info.totalMem)
}

/** 每秒刷新一次内存占用。 */
@Composable
fun rememberRamUse(busy: Boolean): RamUse? {
    val context = LocalContext.current
    var ram by remember { mutableStateOf<RamUse?>(null) }
    LaunchedEffect(busy) {
        while (true) {
            ram = withContext(Dispatchers.IO) { runCatching { readRam(context) }.getOrNull() }
            delay(if (busy) 1000L else 3000L)
        }
    }
    return ram
}

/** 提示词卡片里的出图进度条和运行内存条。 */
@Composable
fun StatusMeter(
    busy: Boolean, progress: Float?, status: String?, ram: RamUse?,
    ring: Boolean = LocalThemeController.current?.state?.progress == ProgressStyle.CIRCLE,
) {
    val label = MaterialTheme.typography.labelMedium
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    fun gb(bytes: Long) = "%.1f".format(Locale.ROOT, bytes / 1073741824.0)
    if (ring) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (busy) Gauge(progress, tr("进度"), status ?: tr("准备中"), Modifier.weight(1f))
            if (ram != null && ram.total > 0) {
                Gauge(ram.used.toFloat() / ram.total, tr("运行内存"), "${gb(ram.used)} / ${gb(ram.total)} GB", Modifier.weight(1f))
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (busy) {
            Row {
                Text(status ?: tr("准备中"), Modifier.weight(1f), style = label, maxLines = 1)
                progress?.let { Text("${(it * 100).toInt()}%", style = label, color = dim) }
            }
            if (progress == null) IndeterminateWavyProgressIndicator(Modifier.fillMaxWidth())
            else SmoothLinearWavyProgressIndicator(progress, Modifier.fillMaxWidth())
        }
        if (ram != null && ram.total > 0) {
            Row {
                Text(tr("运行内存"), Modifier.weight(1f), style = label)
                Text(tr("应用 {0} · 已用 {1} / {2} GB", gb(ram.app), gb(ram.used), gb(ram.total)), style = label, color = dim)
            }
            Row(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                val app = ram.app.toFloat() / ram.total
                val other = (ram.used - ram.app).toFloat() / ram.total
                if (app > 0f) Box(Modifier.weight(app).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                if (other > 0f) Box(Modifier.weight(other).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                if (app + other < 1f) Spacer(Modifier.weight(1f - app - other))
            }
        }
    }
}

/** 圆环样式：环里是百分比，右侧是名称和说明；progress 为空时转圈。 */
@Composable
private fun Gauge(progress: Float?, title: String, detail: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (progress == null) CircularProgressIndicator(Modifier.fillMaxSize())
            else {
                CircularProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, Modifier.fillMaxSize())
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
