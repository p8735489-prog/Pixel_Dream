package io.inkrealm.app

import io.inkrealm.app.core.MinorSafety
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinorSafetyTest {
    @Test
    fun refusesOnlySexualContentWithMinors() {
        assertTrue(MinorSafety.refuses("loli, nsfw"))
        assertTrue(MinorSafety.refuses("12 years old, nude"))
        assertTrue(MinorSafety.refuses("萝莉，裸体"))
        assertFalse(MinorSafety.refuses("little girl, red dress, kite"))
        assertFalse(MinorSafety.refuses("25 years old, portrait"))
    }
}
