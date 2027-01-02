package io.inkrealm.app

import io.inkrealm.app.engine.SolidLine
import io.inkrealm.app.three.Cutout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectTest {
    @Test fun readsEngineLines() {
        assertEquals(SolidLine.Stage(2, 5, "form"), SolidLine.of("@3d stage 2/5 form need=1800 steps=12"))
        assertEquals(SolidLine.Step(3, 12), SolidLine.of("@3d step 3/12"))
        assertEquals(null, SolidLine.of("loading weights"))
    }

    @Test fun cutsAPlainBackground() {
        val w = 20
        val px = IntArray(w * w) { i -> if (i % w in 6..13 && i / w in 6..13) 0xFF000000.toInt() else -1 }
        assertTrue(Cutout.clear(px, w, w))
        assertEquals(0, px[0])
        assertEquals(0xFF000000.toInt(), px[10 * w + 10])
    }
}
