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

    fun save(id: String, lines: List<ChatLine>, history: List<JSONObject>, named: String? = null) {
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
            if (line.steps.isNotEmpty()) o.put("steps", JSONArray(line.steps.map {
                JSONObject().put("thought", it.thought).put("name", it.name).put("input", it.input).put("output", it.output ?: "已取消").put("millis", it.millis)
            }))
            saved.put(o)
        }
        // 模型起过的标题要保留；没有就用第一句话
        val kept = named ?: runCatching { JSONObject(File(dir, "chat.json").readText()).takeIf { it.optBoolean("named") }?.getString("title") }.getOrNull()
        val json = JSONObject().put("title", kept ?: lines.firstOrNull { it.user && it.text.isNotBlank() }?.text?.take(30).orEmpty())
            .put("named", kept != null)
            .put("lines", saved).put("history", JSONArray(history))
        val temp = File(dir, "chat.tmp")
        temp.writeText(json.toString())
        temp.renameTo(File(dir, "chat.json"))
    }

    fun named(id: String): Boolean = runCatching { JSONObject(File(File(root, id), "chat.json").readText()).optBoolean("named") }.getOrDefault(false)

    fun load(id: String): Pair<List<ChatLine>, List<JSONObject>> {
        val dir = File(root, id)
        val json = JSONObject(File(dir, "chat.json").readText())
        val lines = json.getJSONArray("lines")
        val history = json.getJSONArray("history")
        return (0 until lines.length()).map { i ->
            val o = lines.getJSONObject(i)
            val image = o.optString("image").takeIf { it.isNotEmpty() }?.let { BitmapFactory.decodeFile(File(dir, it).path) }
            val steps = o.optJSONArray("steps")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { Step(it.getBoolean("thought"), it.getString("name"), it.getString("input"), it.getString("output"), it.getLong("millis")) }
            }.orEmpty()
            ChatLine(o.getBoolean("user"), o.getString("text"), image, o.optString("key").ifEmpty { UUID.randomUUID().toString() }, steps)
        } to (0 until history.length()).map { history.getJSONObject(it) }
    }

    fun delete(id: String) { File(root, id).deleteRecursively() }
}
