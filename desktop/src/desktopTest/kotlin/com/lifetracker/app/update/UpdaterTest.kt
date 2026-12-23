package com.lifetracker.app.update

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdaterTest {
    private val bytes = "not really an installer".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val url = "https://github.com/HackerXMindset/Life-Tracker/releases/download/windows-latest/Kairos-Windows-Setup.exe"

    private fun withDir(body: (File) -> Unit) {
        val dir = Files.createTempDirectory("kairos-update").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    private fun release(assetUrl: String, digest: String = "sha256:$sha") =
        """{"body":"version 0.1.90","assets":[{"name":"Kairos-Windows-Portable.zip"},
        {"name":"Kairos-Windows-Setup.exe","size":${bytes.size},"digest":"$digest","browser_download_url":"$assetUrl"}]}"""

    @Test
    fun theInstallerIsReadFromTheRelease() {
        assertEquals(UpdateCheck.Setup(url, bytes.size.toLong(), sha), UpdateCheck.setupIn(release(url)))
        assertEquals(UpdateCheck.Result.Newer("0.1.90", UpdateCheck.setupIn(release(url))), UpdateCheck.check("0.1.1") { release(url) })
    }

    @Test
    fun aDownloadFromAnywhereElseIsNotOffered() {
        assertNull(UpdateCheck.setupIn(release("https://example.com/Kairos-Windows-Setup.exe")))
        assertNull(UpdateCheck.setupIn("""{"body":"version 0.1.90"}"""))
    }

    @Test
    fun aMatchingDownloadIsKept() = withDir { dir ->
        val file = Updater.download(UpdateCheck.Setup(url, bytes.size.toLong(), sha), dir) { bytes.inputStream() }
        assertContentEquals(bytes, file.readBytes())
        assertEquals(listOf("Kairos-Windows-Setup.exe"), dir.list()!!.toList())
    }

    @Test
    fun aShortOrChangedDownloadLeavesNothingToRun() = withDir { dir ->
        assertFailsWith<IllegalStateException> { Updater.download(UpdateCheck.Setup(url, 999, null), dir) { bytes.inputStream() } }
        assertFailsWith<IllegalStateException> { Updater.download(UpdateCheck.Setup(url, bytes.size.toLong(), "00"), dir) { bytes.inputStream() } }
        assertTrue(dir.list()!!.isEmpty())
    }

    @Test
    fun theInstallerRunsWithAProgressWindowAndALog() {
        val command = Updater.command(File("Setup.exe"), File("setup.log"))
        assertTrue("/SILENT" in command)
        assertTrue(command.last().startsWith("/LOG="))
    }
}
