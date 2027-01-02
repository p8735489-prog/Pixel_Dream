package io.inkrealm.app.core

/** 裁切框，单位是原图像素。所有操作都保证框在图内。 */
data class CropBox(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun contains(x: Float, y: Float) = x >= left && x <= left + width && y >= top && y <= top + height

    /** 顺序：左上、右上、左下、右下。 */
    fun corners() = listOf(left to top, left + width to top, left to top + height, left + width to top + height)

    fun moved(dx: Float, dy: Float, imageW: Int, imageH: Int) = copy(
        left = (left + dx).coerceIn(0f, maxOf(0f, imageW - width)),
        top = (top + dy).coerceIn(0f, maxOf(0f, imageH - height)),
    )

    /** 拖一个角缩放，对角固定不动，比例锁定为 [aspect]。 */
    fun resized(corner: Int, dx: Float, dy: Float, imageW: Int, imageH: Int, aspect: Float): CropBox {
        val toRight = corner % 2 == 1
        val toBottom = corner >= 2
        val anchorX = if (toRight) left else left + width
        val anchorY = if (toBottom) top else top + height
        val roomW = if (toRight) imageW - anchorX else anchorX
        val roomH = if (toBottom) imageH - anchorY else anchorY
        val byX = width + if (toRight) dx else -dx
        val byY = (height + if (toBottom) dy else -dy) * aspect
        val maxW = minOf(roomW, roomH * aspect)
        val w = (if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) byX else byY).coerceIn(minOf(MIN, maxW), maxW)
        val h = w / aspect
        return CropBox(if (toRight) anchorX else anchorX - w, if (toBottom) anchorY else anchorY - h, w, h)
    }

    companion object {
        private const val MIN = 64f

        /** 图内居中、符合比例的最大框。 */
        fun full(imageW: Int, imageH: Int, aspect: Float) = fit(CropBox(0f, 0f, imageW.toFloat(), imageH.toFloat()), aspect)

        /** 在 [box] 内居中取符合比例的最大框（改了出图尺寸后用）。 */
        fun fit(box: CropBox, aspect: Float): CropBox {
            val w = minOf(box.width, box.height * aspect)
            val h = w / aspect
            return CropBox(box.left + (box.width - w) / 2, box.top + (box.height - h) / 2, w, h)
        }
    }
}
