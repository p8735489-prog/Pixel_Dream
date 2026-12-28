package io.inkrealm.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.inkrealm.app.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 列表左侧的圆角封面；点一下更换。设置里关闭后不占位置。 */
@Composable
fun Cover(vm: MainViewModel, key: String, repo: String? = null) {
    if (!vm.showCovers) return
    var menu by remember { mutableStateOf(false) }
    val version = vm.coverVersion
    val bitmap by produceState<android.graphics.Bitmap?>(null, key, version) {
        value = withContext(Dispatchers.IO) { vm.library.cover(key)?.let { BitmapFactory.decodeFile(it.path) } }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.setCover(key, it) }
    }
    Box(
        Modifier.size(76.dp).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { menu = true },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), tr("封面图片"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Outlined.Image, tr("封面图片"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(tr("从相册选择")) }, {
                menu = false
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            if (repo != null) DropdownMenuItem({ Text(tr("使用模型页图片")) }, { menu = false; vm.coverFromRepo(key, repo) })
            if (bitmap != null) DropdownMenuItem({ Text(tr("移除图片")) }, { menu = false; vm.removeCover(key) })
        }
    }
}
