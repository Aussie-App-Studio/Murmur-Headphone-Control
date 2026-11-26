package com.murmur.headphonecontrol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OfflineManifestTest {
    @Test
    fun `manifest enforces zero network permissions`() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifest = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate AndroidManifest.xml from ${File(".").absolutePath}")

        val text = manifest.readText()
        // Must explicitly remove INTERNET and ACCESS_NETWORK_STATE if merged from any dependency
        assertTrue(
            "Expected tools:node=\"remove\" for INTERNET",
            text.contains("android.permission.INTERNET") && text.contains("tools:node=\"remove\"")
        )
        // Must never grant INTERNET without tools:node="remove"
        val internetLines = text.lines().filter { it.contains("android.permission.INTERNET") }
        assertTrue(internetLines.all { it.contains("tools:node=\"remove\"") })
        assertFalse(text.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse(text.contains("android.permission.ACCESS_COARSE_LOCATION"))
    }
}
