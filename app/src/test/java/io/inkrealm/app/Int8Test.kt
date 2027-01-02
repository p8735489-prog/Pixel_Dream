package io.inkrealm.app

import io.inkrealm.app.convert.Int8Gguf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Int8Test {
    @Test fun onlyRealInt8IsConverted() {
        assertTrue(Int8Gguf.converts("""{"a.weight":{"dtype":"I8","shape":[4,4],"data_offsets":[0,16]}}"""))
        assertFalse(Int8Gguf.converts("""{"a.weight":{"dtype":"F8_E4M3","shape":[4,4],"data_offsets":[0,16]},"a.comfy_quant":{"dtype":"U8","shape":[9],"data_offsets":[16,25]}}"""))
    }

    @Test fun hadamardUndoesItself() {
        val x = FloatArray(16) { it.toFloat() }
        Int8Gguf.hadamard(x, 0, 16)
        Int8Gguf.hadamard(x, 0, 16)
        assertArrayEquals(FloatArray(16) { it.toFloat() }, x, 1e-4f)
    }
}
