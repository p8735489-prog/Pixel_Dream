package io.inkrealm.app.convert

/** 没有专用规则的家族：二维权重量化为 Q8_0，归一化、嵌入和输出层保留 F32。 */
object GenericGguf {
    private val KEEP = listOf("time", "t_embedder", "final_layer", "img_in", "txt_in", "cap_embedder", "x_embedder", "modulation")

    internal val rule = object : SafetensorsGguf.Rule() {
        override val prefixes = listOf("model.diffusion_model.", "diffusion_model.")
        override fun check(names: List<String>) = Unit
        override fun type(name: String, outShape: LongArray, dtype: String): Int =
            if (outShape.size != 2 || outShape.last() % 32 != 0L || KEEP.any { it in name }) SafetensorsGguf.F32
            else SafetensorsGguf.Q8_0
    }
}
