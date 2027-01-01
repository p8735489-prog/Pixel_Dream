package io.inkrealm.app

import io.inkrealm.app.agent.LlmModels
import org.junit.Assert.assertEquals
import org.junit.Test

class LlmModelsTest {
    @Test
    fun names() {
        assertEquals("Q4_K_M", LlmModels.quant("Qwen_Qwen3-4B-Q4_K_M.gguf"))
        assertEquals("Q8_0", LlmModels.quant("model-7B-q8_0.gguf"))
        assertEquals("Q3_K_L", LlmModels.quant("m-Q3_K_L"))
        assertEquals("4B", LlmModels.params("Qwen_Qwen3-4B-Q4_0.gguf"))
    }
}
