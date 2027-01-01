package io.inkrealm.app

import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.OpenStore
import io.inkrealm.app.core.OpenStore.Tensor
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenStoreTest {
    private fun t(vararg shape: Long, dtype: String = "BF16") = Tensor(shape.toList(), dtype)

    private fun rejected(tensors: Map<String, Tensor>) =
        runCatching { OpenStore.review(tensors) }.exceptionOrNull() is OpenStore.Rejected

    @Test
    fun review() {
        val anima = mapOf("net.llm_adapter.a.weight" to t(64, 64), "net.blocks.0.w.weight" to t(64, 64))
        assertEquals("anima", OpenStore.review(anima).convert)
        val klein = mapOf("double_stream_modulation_img.lin.weight" to t(64, 64, dtype = "F8_E4M3"), "img_in.weight" to t(3072, 128))
        assertEquals("flux2_klein_4b", OpenStore.review(klein).companion)
        check(rejected(mapOf("lora_unet_x.lora_down.weight" to t(8, 8))))
        val moss = mapOf("shared_block_modulation.1.weight" to t(64, 64), "video_embedder.proj.weight" to t(64, 64),
            "layers.0.attn.comfy_attention.config" to t(20, dtype = "U8"))
        assertEquals("moss", OpenStore.review(moss).convert)
        check(rejected(mapOf("unet.conv_in.weight" to t(320, 4))))
        val h3 = mapOf("video_patch_proj.w" to t(8, 8, dtype = "F8_E4M3"), "token_refiner.w" to t(8, 8, dtype = "F8_E4M3"))
        assertEquals("minimax_h3_image", OpenStore.review(h3).companion)
        check(rejected(h3 + ("audio_patch_proj.w" to t(8, 8))))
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
    fun locked() {
        check(OpenStore.supportedRepo("circlestone-labs/Anima", emptyList()))
        check(!OpenStore.supportedRepo("cagliostrolab/animagine-xl-4.0", emptyList()))
        check(!OpenStore.supportedRepo("Comfy-Org/Wan-Animate-2", emptyList()))
        check(!OpenStore.supportedRepo("x/anima-GGUF", emptyList()))
        check(OpenStore.supportedRepo("x/Z-Image-fp8", emptyList()))
    }

    @Test
    fun image() {
        assertEquals(null, OpenStore.pageImage("a/b", "![x](https://img.shields.io/badge/y)", listOf("m.gguf")))
        assertEquals("https://huggingface.co/a/b/resolve/main/s/1.png", OpenStore.pageImage("a/b", "<img src=\"./s/1.png\">", emptyList()))
    }
}
