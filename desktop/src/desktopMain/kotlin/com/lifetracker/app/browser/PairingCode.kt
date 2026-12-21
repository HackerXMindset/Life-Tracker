package com.lifetracker.app.browser

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom

/** The secret the extension must send. Made once, kept in a file next to the app's other settings, shown in Settings. */
object PairingCode {
    const val LENGTH = 32 // hex characters = 128 bits

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(LENGTH / 2)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isValid(code: String): Boolean = code.length == LENGTH && code.all { it in '0'..'9' || it in 'a'..'f' }

    /** Reads the saved code; makes and saves a new one when there is none or the file is damaged. */
    fun loadOrCreate(file: File): String {
        val saved = try {
            file.takeIf { it.isFile }?.readText()?.trim()
        } catch (e: Exception) {
            null
        }
        if (saved != null && isValid(saved)) return saved
        return generate().also { save(file, it) }
    }

    /** Throws away the old code and makes a new one, so an extension paired earlier stops working. */
    fun renew(file: File): String = generate().also { save(file, it) }

    fun save(file: File, code: String) {
        file.absoluteFile.parentFile?.mkdirs()
        val tmp = File(file.absolutePath + ".tmp")
        tmp.writeText(code)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** Compares without stopping at the first different character. */
    fun matches(expected: String, given: String): Boolean =
        MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), given.toByteArray(Charsets.UTF_8))
}
