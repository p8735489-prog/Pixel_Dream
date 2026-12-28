package io.inkrealm.app.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.inkrealm.app.i18n.tr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 图库的视频分页。 */
@Composable
fun VideoHistory(vm: MainViewModel, header: @Composable () -> Unit) {
    var playing by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { vm.refreshVideos() }
    LazyVerticalGrid(
        GridCells.Adaptive(160.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp,
            top = LocalBarPadding.current.calculateTopPadding() + 8.dp,
            bottom = LocalBarPadding.current.calculateBottomPadding() + 8.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
        if (vm.videos.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Text(tr("暂无视频"), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(vm.videos, key = { it.name }) { file ->
            val cover by produceState<Bitmap?>(null, file) {
                value = withContext(Dispatchers.IO) {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(file.path)
                        reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
                    } catch (e: Exception) {
                        null
                    } finally {
                        reader.release()
                    }
                }
            }
            Box(
                Modifier.aspectRatio(1f).pressScale(0.94f).clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { playing = file },
                contentAlignment = Alignment.Center,
            ) {
                cover?.let { Image(it.asImageBitmap(), tr("历史作品"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Icon(
                    Icons.Outlined.PlayArrow, tr("播放"),
                    Modifier.size(40.dp).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50)).padding(6.dp),
                    tint = Color.White,
                )
            }
        }
    }
    playing?.let { file ->
        val prompt by produceState("", file) {
            value = withContext(Dispatchers.IO) {
                runCatching { JSONObject(File(file.path.removeSuffix(".mp4") + ".json").readText()).optString("prompt") }.getOrDefault("")
            }
        }
        Dialog(onDismissRequest = { playing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp)) {
                IconButton(onClick = { playing = null }) { Icon(Icons.Outlined.Close, tr("关闭"), tint = Color.White) }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { VideoPlayer(file, Modifier.fillMaxSize()) }
                Text(prompt, color = Color.White, maxLines = 3, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton(onClick = { vm.saveVideoWithToast(file) }) { Icon(Icons.Outlined.SaveAlt, tr("保存"), tint = Color.White) }
                    IconButton(onClick = { vm.shareVideo(file) }) { Icon(Icons.Outlined.Share, tr("分享"), tint = Color.White) }
                    IconButton(onClick = { playing = null; vm.deleteVideo(file) }) { Icon(Icons.Outlined.Delete, tr("删除"), tint = Color.White) }
                }
            }
        }
    }
}
