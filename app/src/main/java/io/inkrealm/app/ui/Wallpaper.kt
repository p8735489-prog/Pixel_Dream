package io.inkrealm.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun backgroundFile(context: Context) = File(context.filesDir, "background.jpg")

/** 把相册图片缩到长边不超过 2048 后存到应用目录；ImageDecoder 会按 EXIF 自动转正。 */
fun importBackground(context: Context, uri: Uri): Boolean = runCatching {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val scale = 2048f / maxOf(info.size.width, info.size.height)
        if (scale < 1f) decoder.setTargetSize(
            (info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1),
        )
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    // 先写临时文件，写完再替换，失败时保留原来的背景
    val temp = File(context.filesDir, "background.tmp")
    temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
    check(temp.renameTo(backgroundFile(context)))
}.isSuccess

/** 铺满屏幕的自定义背景；[stamp] 变化时重新读取。 */
@Composable
fun Wallpaper(stamp: Long) {
    val context = LocalContext.current
    val image by produceState<android.graphics.Bitmap?>(null, stamp) {
        value = withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(backgroundFile(context).path) }
    }
    image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}
