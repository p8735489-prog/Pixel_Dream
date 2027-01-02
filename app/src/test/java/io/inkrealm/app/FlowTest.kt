package io.inkrealm.app

import io.inkrealm.app.flow.Graph
import io.inkrealm.app.flow.NodeType
import org.junit.Assert.*
import org.junit.Test

class FlowTest {
    @Test fun templatesAreRunnable() {
        for (refine in listOf(false, true)) for (upscale in listOf(false, true)) {
            val (order, missing) = Graph.template(refine, upscale).order()
            assertNull(missing)
            assertEquals(NodeType.SAVE, order.last().type)
        }
    }

    @Test fun rejectsWrongTypesAndCycles() {
        val g = Graph.template(false, true)
        assertFalse(g.accepts(2, 3, "model"))   // 文本接不到模型口
        assertFalse(g.accepts(4, 3, "image"))   // 超分接回出图会成环
    }
}
