package io.inkrealm.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import io.inkrealm.app.core.LoraPreset
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 模型与 LoRA 的个人整理信息：封面、备注、置顶、预设、固定提示词。只存在本机。 */
class LibraryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val covers = File(context.filesDir, "covers").apply { mkdirs() }

    fun text(key: String): String = prefs.getString(key, "").orEmpty()

    fun setText(key: String, value: String) {
        prefs.edit().apply { if (value.isBlank()) remove(key) else putString(key, value.trim()) }.apply()
    }

    fun texts(prefix: String): Map<String, String> =
        prefs.all.filterKeys { it.startsWith(prefix) }.map { (k, v) -> k.removePrefix(prefix) to v.toString() }.toMap()

    fun pins(): Set<String> = prefs.getStringSet("pins", emptySet()).orEmpty().toSet()

    fun setPins(value: Set<String>) = prefs.edit().putStringSet("pins", value).apply()

    fun presets(): List<LoraPreset> = runCatching {
        val a = JSONArray(prefs.getString("presets", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val items = o.getJSONObject("items")
            LoraPreset(
                o.getString("id"), o.getString("name"),
                items.keys().asSequence().associateWith { items.getDouble(it).toFloat() },
                o.optString("prompt"),
            )
        }
    }.getOrDefault(emptyList())

    fun setPresets(value: List<LoraPreset>) {
        val a = JSONArray()
        value.forEach { p ->
            val items = JSONObject()
            p.items.forEach { (name, weight) -> items.put(name, weight.toDouble()) }
            a.put(JSONObject().put("id", p.id).put("name", p.name).put("prompt", p.prompt).put("items", items))
        }
        prefs.edit().putString("presets", a.toString()).apply()
    }

    fun cover(key: String): File? = file(key).takeIf { it.isFile }

    private fun file(key: String) = File(covers, key.replace(Regex("[^\\p{L}\\p{N}._-]"), "_").take(100) + ".jpg")

    fun removeCover(key: String) {
        file(key).delete()
    }

    /** 从相册读图，缩小后保存。 */
    fun saveCover(key: String, uri: Uri) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > 512) decoder.setTargetSize(info.size.width * 512 / long, info.size.height * 512 / long)
        }
        saveCover(key, bitmap)
    }

    fun saveCover(key: String, bitmap: Bitmap) {
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        val small = if (side > 384) Bitmap.createScaledBitmap(square, 384, 384, true) else square
        file(key).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    /** 取仓库模型页的图片保存为封面；仓库没有图片时返回 false。 */
    suspend fun coverFromRepo(key: String, repo: String): Boolean {
        val url = io.inkrealm.app.core.OpenStore.pageImage(repo, HubApi.readme(repo), HubApi.files(repo).map { it.path })
            ?: return false
        val bytes = HubApi.bytes(url)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 384) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        saveCover(key, bitmap)
        return true
    }
}
