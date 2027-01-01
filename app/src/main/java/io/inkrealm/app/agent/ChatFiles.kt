package io.inkrealm.app.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ChatInfo(val id: String, val title: String)

/** 对话记录：每个对话一个目录，chat.json 加图片文件。 */
class ChatFiles(private val root: File) {
    fun list(): List<ChatInfo> = root.listFiles().orEmpty().mapNotNull { dir ->
        runCatching {
            val file = File(dir, "chat.json")
            file.lastModified() to ChatInfo(dir.name, JSONObject(file.readText()).optString("title"))
        }.getOrNull()
    }.sortedByDescending { it.first }.map { it.second }

    fun save(id: String, lines: List<ChatLine>, history: List<JSONObject>) {
        if (lines.isEmpty()) return
        val dir = File(root, id).apply { mkdirs() }
        val saved = JSONArray()
        lines.forEach { line ->
            val o = JSONObject().put("user", line.user).put("text", line.text).put("key", line.key)
            line.image?.let { image ->
                val file = File(dir, "${line.key}.jpg")
                if (!file.isFile) file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                o.put("image", file.name)
            }
            saved.put(o)
        }
        val json = JSONObject().put("title", lines.firstOrNull { it.user && it.text.isNotBlank() }?.text?.take(30).orEmpty())
            .put("lines", saved).put("history", JSONArray(history))
        val temp = File(dir, "chat.tmp")
        temp.writeText(json.toString())
        temp.renameTo(File(dir, "chat.json"))
    }

    fun load(id: String): Pair<List<ChatLine>, List<JSONObject>> {
        val dir = File(root, id)
        val json = JSONObject(File(dir, "chat.json").readText())
        val lines = json.getJSONArray("lines")
        val history = json.getJSONArray("history")
        return (0 until lines.length()).map { i ->
            val o = lines.getJSONObject(i)
            val image = o.optString("image").takeIf { it.isNotEmpty() }?.let { BitmapFactory.decodeFile(File(dir, it).path) }
            ChatLine(o.getBoolean("user"), o.getString("text"), image, o.optString("key").ifEmpty { UUID.randomUUID().toString() })
        } to (0 until history.length()).map { history.getJSONObject(it) }
    }

    fun delete(id: String) { File(root, id).deleteRecursively() }
}
