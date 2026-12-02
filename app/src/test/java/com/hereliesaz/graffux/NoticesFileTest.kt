@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-38: "Open-source notices" listed only the icon set. The libraries notice is generated from the release runtime
 * classpath (scripts/gen-notices.py); this fails if it goes missing or loses the libraries the app is built on.
 */
class NoticesFileTest {
    private val text = listOf(File("src/main/res/raw/notice_libraries.txt"), File("app/src/main/res/raw/notice_libraries.txt"))
        .first { it.exists() }.readText()

    @Test fun `the notice names the licences and the libraries that ship`() {
        listOf(
            "Apache License 2.0", "androidx.compose.ui:ui ", "com.google.dagger:hilt-android ", "androidx.ink:ink-brush ",
            "org.jetbrains.kotlinx:kotlinx-coroutines-core", "com.google.firebase:firebase-analytics ",
            "com.microsoft.onnxruntime:onnxruntime-android ", "wgpu", "GLM",
        ).forEach { assertTrue("notice_libraries.txt does not mention $it", text.contains(it)) }
    }

    @Test fun `the notice is generated, not hand written, and every library has a licence heading`() {
        assertTrue(text.contains("scripts/gen-notices.py"))
        assertTrue("a library has no licence", !text.contains("Licence not stated in its POM"))
    }
}
