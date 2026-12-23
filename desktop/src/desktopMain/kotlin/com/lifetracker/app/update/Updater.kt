package com.lifetracker.app.update

import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration

/**
 * "Install now": fetches the installer from the download page, checks it is the file that page describes, and starts it. Only ever
 * after the person pressed the button. The installer closes Kairos, puts the new one in place and starts it again.
 */
object Updater {
    /** Fetches [setup] into [dir]. Throws, leaving nothing behind, when the file is not the size or fingerprint the page states. */
    fun download(setup: UpdateCheck.Setup, dir: File, open: (String) -> InputStream = ::openUrl): File {
        dir.mkdirs()
        val part = File(dir, "${UpdateCheck.SETUP_NAME}.part")
        val target = File(dir, UpdateCheck.SETUP_NAME)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            open(setup.url).use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        size += n
                    }
                }
            }
            check(size == setup.size) { "the download is incomplete" }
            val got = digest.digest().joinToString("") { "%02x".format(it) }
            check(setup.sha256 == null || got.equals(setup.sha256, ignoreCase = true)) { "the download does not match the page" }
            target.delete()
            check(part.renameTo(target)) { "could not save the download" }
            return target
        } finally {
            part.delete()
        }
    }

    /** `/SILENT` shows only a progress window. The log is for finding out why an update failed. */
    fun command(setup: File, log: File): List<String> =
        listOf(setup.absolutePath, "/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/LOG=${log.absolutePath}")

    fun run(setup: File) {
        val log = File(System.getProperty("java.io.tmpdir"), "kairos-setup.log")
        ProcessBuilder(command(setup, log))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    /** Downloads into the temporary folder and starts it. */
    fun install(setup: UpdateCheck.Setup) = run(download(setup, File(System.getProperty("java.io.tmpdir"), "kairos-update")))

    private fun openUrl(url: String): InputStream {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
        val request = HttpRequest.newBuilder(URI(url)).header("User-Agent", "Kairos").build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != 200) {
            response.body().close()
            error("GitHub answered ${response.statusCode()}")
        }
        return response.body()
    }
}
