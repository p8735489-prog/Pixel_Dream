package io.inkrealm.app.convert

import io.inkrealm.app.core.DitFamily
import android.util.Half
import io.inkrealm.app.i18n.tr
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject

/**
 * ComfyUI int8（含 ConvRot）的 DiT `.safetensors` → Q8_0 GGUF：引擎跑不了 int8。
 * 移植自 Nightmare Mobile 的 Int8Gguf（CC BY-NC 4.0）。4 位打包格式暂未移植。
 */
object Int8Gguf {
    internal class Module(val scale: FloatArray, val group: Int)

    private val INT8_WEIGHT = Regex("\"[^\"]*weight\"\\s*:\\s*\\{[^{}]*\"dtype\"\\s*:\\s*\"I8\"")

    /** 文件头里有没有真正的 int8 权重；只带 comfy_quant 的 fp8 文件不算。 */
    fun converts(header: String): Boolean = INT8_WEIGHT.containsMatchIn(header)

    fun convert(src: File, dst: File, family: DitFamily?, onProgress: (Long, Long) -> Unit, isCancelled: () -> Boolean): Long {
        val open = { src.inputStream() as InputStream }
        val modules = scan(open, isCancelled = isCancelled)
        return SafetensorsGguf.convertStream(open, dst, rule(modules, family), onProgress, isCancelled)
    }

    private class Entry(val name: String, val dtype: String, val shape: LongArray, val begin: Long, val end: Long)

    /** 第一遍：读出每个 int8 模块的缩放和设置（模块名是权重名去掉 `.weight`）。 */
    internal fun scan(open: () -> InputStream, onProgress: (Long, Long) -> Unit = { _, _ -> }, isCancelled: () -> Boolean = { false }): Map<String, Module> =
        DataInputStream(java.io.BufferedInputStream(open(), 1 shl 20)).use { input ->
            val headerLen = ByteArray(8).also { input.readFully(it) }.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).long }
            if (headerLen <= 0 || headerLen > 64L shl 20) throw IOException("not a safetensors file")
            val header = JSONObject(String(ByteArray(headerLen.toInt()).also { input.readFully(it) }, Charsets.UTF_8))
            val layers = header.optJSONObject("__metadata__")?.optString("_quantization_metadata")?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { JSONObject(it).optJSONObject("layers") }.getOrNull() }
            val entries = header.keys().asSequence().filter { it != "__metadata__" }.associateWith { k ->
                val t = header.getJSONObject(k)
                val off = t.getJSONArray("data_offsets")
                Entry(k, t.getString("dtype"), t.getJSONArray("shape").let { a -> LongArray(a.length()) { a.getLong(it) } }, off.getLong(0), off.getLong(1))
            }
            val int8 = entries.values.filter { it.dtype == "I8" && it.name.endsWith(".weight") }.map { it.name.removeSuffix(".weight") }
            val wanted = int8.flatMap { m -> listOfNotNull(entries["$m.weight_scale"], entries["$m.comfy_quant"]) }.sortedBy { it.begin }
            val bytes = HashMap<String, ByteArray>()
            val last = wanted.lastOrNull()?.end ?: 0L
            var at = 0L
            for (e in wanted) {
                if (isCancelled()) throw ModelInstaller.Cancelled()
                if (e.begin < at) throw IOException("the file's tensors overlap")
                var skip = e.begin - at
                while (skip > 0) {
                    val n = input.skip(skip)
                    if (n <= 0) throw IOException("the file ended early")
                    skip -= n
                }
                val b = ByteArray((e.end - e.begin).toInt())
                input.readFully(b)
                bytes[e.name] = b
                at = e.end
                onProgress(at, last)
            }
            int8.associateWith { m -> module(m, entries, bytes, layers) }
        }

    private fun module(m: String, entries: Map<String, Entry>, bytes: Map<String, ByteArray>, layers: JSONObject?): Module {
        val weight = entries.getValue("$m.weight")
        if (weight.shape.size != 2) throw IOException("$m.weight is int8 but not a matrix")
        val config = bytes["$m.comfy_quant"]?.let { runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull() }
            ?: layers?.let { l -> PREFIXES.firstNotNullOfOrNull { p -> if (m.startsWith(p)) l.optJSONObject(m.removePrefix(p)) else null } ?: l.optJSONObject(m) }
        val format = config?.optString("format").orEmpty()
        if (format.isNotEmpty() && format !in FORMATS) throw IOException(tr("暂不支持的量化格式：{0}", format))
        val rotated = config?.optBoolean("convrot") == true
        val inputs = weight.shape[1]
        val group = if (rotated) config?.optInt("convrot_groupsize", 0) ?: 0 else 0
        if (rotated && (!powerOfFour(group) || inputs % group != 0L)) {
            throw IOException("$m has a ConvRot group of $group, which does not fit its $inputs inputs")
        }
        val s = entries["$m.weight_scale"] ?: throw IOException("$m.weight is int8 with no weight_scale")
        val raw = bytes.getValue(s.name)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val scale = when (s.dtype) {
            "F32" -> FloatArray(raw.size / 4) { bb.getFloat(it * 4) }
            "BF16" -> FloatArray(raw.size / 2) { java.lang.Float.intBitsToFloat((bb.getShort(it * 2).toInt() and 0xFFFF) shl 16) }
            "F16" -> FloatArray(raw.size / 2) { Half.toFloat(bb.getShort(it * 2)) }
            else -> throw IOException("${s.name} is ${s.dtype}")
        }
        if (scale.size != 1 && scale.size.toLong() != weight.shape[0]) throw IOException("${s.name} has ${scale.size} scales for ${weight.shape[0]} rows")
        return Module(scale, group)
    }

    private val FORMATS = setOf("int8_tensorwise", "int8_rowwise")
    private val PREFIXES = listOf("model.diffusion_model.", "diffusion_model.")

    private fun powerOfFour(g: Int): Boolean {
        if (g < 4) return false
        var r = g
        while (r % 4 == 0) r /= 4
        return r == 1
    }

    private val DROPPED = listOf(".weight_scale", ".comfy_quant", ".input_scale")

    /** 缩放和设置张量可能写成不带权重前缀的名字。 */
    private val IN_BLOCKS = Regex("""(^|\.)(double|single|content_mode|txt_mode)_blocks\.""")

    /** FLUX 家族里块以外的张量不走矩阵乘路径，量化后引擎读不对（移植自噩梦 GgufWiden.widens）。 */
    private fun offMatmul(family: DitFamily?, name: String): Boolean =
        (family == DitFamily.FLUX2 || family == DitFamily.FLUX3) && !IN_BLOCKS.containsMatchIn(name)

    private fun owned(m: String, modules: Map<String, Module>): Boolean = m in modules || PREFIXES.any { (it + m) in modules }

    private fun rule(modules: Map<String, Module>, family: DitFamily?) = object : SafetensorsGguf.Rule() {
        override val kvU32 = listOf("general.quantization_version" to 2, "general.file_type" to 7)
        override fun check(names: List<String>) = Unit
        // 缩放和设置不能留下，否则引擎会再乘一次
        override fun keep(name: String): Boolean = DROPPED.none { d -> name.endsWith(d) && owned(name.removeSuffix(d), modules) }
        override fun type(name: String, outShape: LongArray, dtype: String): Int = when (dtype) {
            "I8" -> {
                if (name.removeSuffix(".weight") !in modules) throw IOException("$name is int8 with no scale")
                if (outShape.size == 2 && outShape.last() % 32 == 0L && !Fp8Widen.batchedInput(name) && !offMatmul(family, name)) SafetensorsGguf.Q8_0 else SafetensorsGguf.F32
            }
            "BF16" -> SafetensorsGguf.BF16
            "F16" -> SafetensorsGguf.F16
            "F32" -> SafetensorsGguf.F32
            else -> throw IOException("$name is $dtype, which the int8 import does not convert")
        }
        override fun decoded(name: String, firstRow: Long, x: FloatArray, rows: Int, rowLen: Int, stride: Int) {
            if (!name.endsWith(".weight")) return
            val m = modules[name.removeSuffix(".weight")] ?: return
            for (i in 0 until rows) {
                val off = i * stride
                if (m.group > 0) for (g in 0 until rowLen step m.group) hadamard(x, off + g, m.group)
                val s = if (m.scale.size == 1) m.scale[0] else m.scale[(firstRow + i).toInt()]
                for (j in off until off + rowLen) x[j] *= s
            }
        }
    }

    /** 对 [x] 从 [off] 起的 [g] 个值做归一化的 H4 Kronecker 幂变换（自身即逆变换）。 */
    internal fun hadamard(x: FloatArray, off: Int, g: Int) {
        var h = 1
        while (h < g) {
            var i = off
            while (i < off + g) {
                for (j in i until i + h) {
                    val a = x[j]; val b = x[j + h]; val c = x[j + 2 * h]; val d = x[j + 3 * h]
                    x[j] = (a + b + c - d) * 0.5f
                    x[j + h] = (a + b - c + d) * 0.5f
                    x[j + 2 * h] = (a - b + c + d) * 0.5f
                    x[j + 3 * h] = (-a + b + c + d) * 0.5f
                }
                i += 4 * h
            }
            h *= 4
        }
    }
}
