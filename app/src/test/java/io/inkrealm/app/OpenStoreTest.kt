package io.inkrealm.app

import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.OpenStore
import io.inkrealm.app.core.OpenStore.Tensor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenStoreTest {
    private fun t(vararg shape: Long, dtype: String = "BF16") = Tensor(shape.toList(), dtype)

    private fun rejected(tensors: Map<String, Tensor>) =
        runCatching { OpenStore.review(tensors, gguf = false) }.exceptionOrNull() is OpenStore.Rejected

    @Test
    fun review() {
        val anima = mapOf("net.llm_adapter.a.weight" to t(64, 64), "net.blocks.0.w.weight" to t(64, 64))
        assertEquals("anima", OpenStore.review(anima, gguf = false).convert)
        val klein = mapOf("double_stream_modulation_img.lin.weight" to t(64, 64, dtype = "F8_E4M3"), "img_in.weight" to t(3072, 128))
        assertEquals("flux2_klein_4b", OpenStore.review(klein, gguf = false).companion)
        check(rejected(mapOf("lora_unet_x.lora_down.weight" to t(8, 8))))
        check(rejected(mapOf("unet.conv_in.weight" to t(320, 4))))
        // bf16 的 Klein 没有本机转换器
        check(rejected(klein.mapValues { it.value.copy(dtype = "BF16") }))
    }

    @Test
    fun lora() {
        fun ok(vararg names: String) = runCatching { OpenStore.reviewLora(names.toSet()) }.isSuccess
        check(ok("diffusion_model.blocks.0.attn.lora_A.weight"))
        check(!ok("lora_unet_down_blocks_0.lora_down.weight"))
        check(!ok("blocks.0.weight"))
    }

    @Test
    fun fixedPrompt() {
        assertEquals("a, b", io.inkrealm.app.core.joinPrompt("a,", "b"))
        assertEquals("a, b", io.inkrealm.app.core.joinPrompt("a", "a, b"))
        assertEquals("b", io.inkrealm.app.core.joinPrompt("", "b"))
    }

    @Test
    fun gguf() {
        val b = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        fun string(s: String) { b.putLong(s.length.toLong()); b.put(s.toByteArray()) }
        b.putInt(0x46554747).putInt(3).putLong(1).putLong(1)
        string("general.architecture"); b.putInt(8); string("flux")
        string("img_in.weight"); b.putInt(2).putLong(128).putLong(3072).putInt(0).putLong(0)
        assertEquals(listOf(3072L, 128L), OpenStore.gguf(b.array())["img_in.weight"]!!.shape)
    }

    @Test
    fun image() {
        assertEquals(null, OpenStore.pageImage("a/b", "![x](https://img.shields.io/badge/y)", listOf("m.gguf")))
        assertEquals("https://huggingface.co/a/b/resolve/main/s/1.png", OpenStore.pageImage("a/b", "<img src=\"./s/1.png\">", emptyList()))
    }
}
