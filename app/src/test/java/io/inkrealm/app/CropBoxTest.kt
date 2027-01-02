package io.inkrealm.app

import io.inkrealm.app.core.CropBox
import org.junit.Assert.assertEquals
import org.junit.Test

class CropBoxTest {
    @Test fun staysInsideAndKeepsRatio() {
        val box = CropBox.full(1920, 1080, 1f)
        assertEquals(CropBox(420f, 0f, 1080f, 1080f), box)
        assertEquals(840f, box.moved(5000f, 5000f, 1920, 1080).left)
        val small = box.resized(3, -500f, 0f, 1920, 1080, 1f)
        assertEquals(CropBox(420f, 0f, 580f, 580f), small)
        val big = small.resized(3, 9000f, 0f, 1920, 1080, 1f)
        assertEquals(1080f, big.height)
    }
}
