package io.inkrealm.app

import io.inkrealm.app.core.Inspect
import org.junit.Assert.assertEquals
import org.junit.Test

class InspectTest {
    @Test
    fun loraFamily() {
        assertEquals("Krea 2", Inspect.loraFamily("""{"diffusion_model.txtfusion.a.lora_A.weight":{}}"""))
        assertEquals("Z-Image", Inspect.loraFamily("""{"__metadata__":{"ss_base_model_version":"zimage"},"x":{}}"""))
        assertEquals(null, Inspect.loraFamily("""{"blocks.0.lora_A.weight":{}}"""))
    }
}
