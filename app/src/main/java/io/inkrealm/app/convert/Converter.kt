package io.inkrealm.app.convert

import java.io.File

/** 把下载下来的 safetensors 转成引擎能读的 GGUF（边读边量化为 Q8_0）。 */
fun interface Converter {
    fun run(src: File, dst: File, onProgress: (done: Long, total: Long) -> Unit, isCancelled: () -> Boolean): Long
}

fun converterFor(name: String?): Converter? = when (name) {
    "anima" -> AnimaGguf.converter
    "iris" -> IrisGguf.converter
    "moss" -> MossGguf.converter
    else -> null
}
