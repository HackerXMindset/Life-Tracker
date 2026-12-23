package com.lifetracker.app.browser

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject

/**
 * The browser extension this app ships, written out to a folder that stays in the same place across updates. The browser loads it
 * from there; when a newer app writes newer files, the extension sees the version in the heartbeat answer and reloads itself.
 */
class ExtensionFolder(
    val dir: File,
    private val appVersion: String,
    private val bundle: () -> InputStream? = ::bundled,
) {
    /** Writes what changed. Returns the version now in the folder, or null when it could not be written. */
    fun sync(): String? = runCatching {
        val files = LinkedHashMap<String, ByteArray>()
        ZipInputStream(bundle() ?: return null).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // The extension is flat; anything with a path in it does not belong.
                if (!entry.isDirectory && entry.name.none { it == '/' || it == '\\' }) files[entry.name] = zip.readBytes()
            }
        }
        val manifest = JSONObject(String(files.remove(MANIFEST) ?: return null, Charsets.UTF_8))
        if (isVersion(appVersion)) manifest.put("version", appVersion)
        dir.mkdirs()
        files.forEach { (name, bytes) -> writeIfChanged(File(dir, name), bytes) }
        // Last, so a browser never sees the new version number beside old code.
        writeIfChanged(File(dir, MANIFEST), manifest.toString(2).toByteArray(Charsets.UTF_8))
        manifest.getString("version")
    }.getOrNull()

    private fun writeIfChanged(file: File, bytes: ByteArray) {
        if (file.isFile && file.readBytes().contentEquals(bytes)) return
        file.writeBytes(bytes)
    }

    companion object {
        private const val MANIFEST = "manifest.json"
        const val RESOURCE = "/kairos-extension.zip"

        /** What a browser accepts as a version: one to four numbers up to 65535. */
        fun isVersion(v: String): Boolean {
            val parts = v.split('.')
            return parts.size in 1..4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..65535 } == true }
        }

        private fun bundled(): InputStream? = ExtensionFolder::class.java.getResourceAsStream(RESOURCE)
    }
}
