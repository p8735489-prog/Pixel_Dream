package io.inkrealm.app

import io.inkrealm.app.core.isNewerVersion
import org.junit.Test

class UpdateTest {
    @Test
    fun compare() {
        check(isNewerVersion("v0.35.0", "0.34.0"))
        check(isNewerVersion("v0.100.0", "0.99.9"))
        check(!isNewerVersion("v0.34.0-build60", "0.34.0"))
        check(!isNewerVersion("v0.33.0", "0.34.0"))
    }
}
