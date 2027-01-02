package io.inkrealm.app.three

import android.graphics.Bitmap

/**
 * 给 3D 引擎抠图：引擎只认透明底。已经带透明的图原样用；
 * 否则从四边向内填充，把和边缘颜色接近的背景抠掉（适合纯色或干净背景）。
 */
object Cutout {
    fun of(source: Bitmap): Bitmap {
        val scale = 1024f / maxOf(source.width, source.height)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true) else source
        val w = small.width
        val h = small.height
        val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        if (px.none { it ushr 24 < 250 }) check(clear(px, w, h)) { "background" }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** 原地抠掉背景；抠完几乎不剩或几乎没抠掉时返回 false。 */
    internal fun clear(px: IntArray, w: Int, h: Int, tolerance: Int = 14): Boolean {
        fun near(a: Int, b: Int, limit: Int) = kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)) <= limit &&
            kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)) <= limit && kotlin.math.abs((a and 255) - (b and 255)) <= limit
        val seen = BooleanArray(px.size)
        val queue = IntArray(px.size)
        var tail = 0
        fun push(i: Int) { seen[i] = true; queue[tail++] = i }
        for (x in 0 until w) { for (i in intArrayOf(x, (h - 1) * w + x)) if (!seen[i]) push(i) }
        for (y in 0 until h) { for (i in intArrayOf(y * w, y * w + w - 1)) if (!seen[i]) push(i) }
        var head = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            for (n in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, i - w, i + w)) {
                // 只和相邻像素比，能跟住渐变背景
                if (n in px.indices && !seen[n] && near(px[i], px[n], tolerance)) push(n)
            }
        }
        if (tail < px.size / 20 || tail > px.size * 97L / 100) return false
        for (k in 0 until tail) px[queue[k]] = 0
        return true
    }
}
