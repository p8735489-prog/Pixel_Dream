package io.inkrealm.app

import io.inkrealm.app.engine.SharedParts
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedPartsTest {
    @Test fun secondModelReusesAndLastDeleteFrees() {
        val base = Files.createTempDirectory("parts").toFile()
        val root = File(base, "models")
        val parts = SharedParts(root, File(base, "parts"))
        val a = File(root, "a").apply { mkdirs() }
        val b = File(root, "b").apply { mkdirs() }
        File(a, "vae").writeText("1234")
        // 以前下载在模型目录里的文件也能认出来
        assertTrue(parts.reuse("u", 4, File(b, "vae")) { _, _ -> "u" })
        assertFalse(parts.reuse("other", 4, File(b, "llm")) { _, _ -> null })
        assertEquals("1234", File(a, "vae").readText())
        a.deleteRecursively()
        parts.prune()
        assertEquals("1234", File(b, "vae").readText())
        b.deleteRecursively()
        parts.prune()
        assertEquals(0L, parts.bytes())
        base.deleteRecursively()
    }
}
