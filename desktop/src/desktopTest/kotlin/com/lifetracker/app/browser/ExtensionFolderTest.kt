package com.lifetracker.app.browser

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class ExtensionFolderTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, text) -> z.putNextEntry(ZipEntry(n)); z.write(text.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private fun withDir(body: (File) -> Unit) {
        val dir = Files.createTempDirectory("kairos-ext").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    private fun version(dir: File) = JSONObject(File(dir, "manifest.json").readText()).getString("version")

    @Test
    fun theFolderGetsTheFilesStampedWithTheAppsVersion() = withDir { root ->
        val dir = File(root, "extension")
        val bytes = zip("background.js" to "old", "manifest.json" to """{"name":"Kairos","version":"0.1.1"}""")
        assertEquals("0.1.70", ExtensionFolder(dir, "0.1.70") { bytes.inputStream() }.sync())
        assertEquals("0.1.70", version(dir))
        assertEquals("old", File(dir, "background.js").readText())

        val newer = zip("background.js" to "new", "manifest.json" to """{"name":"Kairos","version":"0.1.1"}""")
        assertEquals("0.1.71", ExtensionFolder(dir, "0.1.71") { newer.inputStream() }.sync())
        assertEquals("new", File(dir, "background.js").readText())
    }

    @Test
    fun aRunFromSourceKeepsTheExtensionsOwnVersion() = withDir { dir ->
        val bytes = zip("manifest.json" to """{"version":"0.1.1"}""")
        assertEquals("0.1.1", ExtensionFolder(dir, "dev") { bytes.inputStream() }.sync())
    }

    @Test
    fun filesWithAPathAreNotWritten() = withDir { root ->
        val dir = File(root, "extension")
        val bytes = zip("../outside.js" to "x", "test/a.js" to "x", "manifest.json" to """{"version":"1"}""")
        ExtensionFolder(dir, "dev") { bytes.inputStream() }.sync()
        assertFalse(File(root, "outside.js").exists())
        assertEquals(listOf("manifest.json"), dir.list()!!.toList())
    }

    @Test
    fun withoutABundleNothingIsPromised() = withDir { dir ->
        assertNull(ExtensionFolder(dir, "0.1.70") { null }.sync())
    }

    @Test
    fun theBuildPutsTheRealExtensionInTheApp() = withDir { dir ->
        assertEquals("0.1.70", ExtensionFolder(dir, "0.1.70").sync())
        listOf("background.js", "core.js", "popup.html", "options.html").forEach { assertTrue(File(dir, it).isFile, it) }
        assertFalse(File(dir, "package.json").exists())
    }
}
