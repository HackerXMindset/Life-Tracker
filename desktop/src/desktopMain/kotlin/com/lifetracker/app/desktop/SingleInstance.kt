package com.lifetracker.app.desktop

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/**
 * One Kairos at a time. A second copy (the Start menu clicked while Kairos sits in the tray, or started by hand after Windows
 * already started it) would record every minute twice and could not open the browser port.
 *
 * The first copy holds a lock on a file in its data folder; Windows drops the lock when the program ends, however it ends, so a
 * crash never leaves it stuck. A later copy leaves a note in the same folder asking the first to show its window, and quits.
 */
class SingleInstance private constructor(private val dir: File, private val file: RandomAccessFile, private val lock: FileLock) {

    /** True once after another copy asked for the window. */
    fun takeShowRequest(): Boolean = File(dir, SHOW).delete()

    /** True once after the installer asked this copy to save and quit. */
    fun takeQuitRequest(): Boolean = File(dir, QUIT).delete()

    fun release() {
        runCatching { lock.release() }
        runCatching { file.close() }
    }

    companion object {
        private const val LOCK = "instance.lock"
        private const val SHOW = "show.request"
        /** Written by the installer (desktop/installer/Kairos.iss). */
        const val QUIT = "quit.request"

        /**
         * The claim on [dir], or null when another copy holds it. If the lock cannot even be tried (a folder that cannot be
         * written), the app is let through: not starting at all would be worse than a rare double.
         */
        fun claim(dir: File): Claim {
            val file = runCatching {
                dir.mkdirs()
                RandomAccessFile(File(dir, LOCK), "rw")
            }.getOrNull() ?: return Claim.Unknown
            val lock = try {
                file.channel.tryLock()
            } catch (_: java.nio.channels.OverlappingFileLockException) {
                null
            } catch (_: java.io.IOException) {
                runCatching { file.close() }
                return Claim.Unknown
            }
            if (lock == null) {
                runCatching { file.close() }
                return Claim.Taken
            }
            // A note left from before this copy started is not a new request.
            File(dir, SHOW).delete()
            File(dir, QUIT).delete()
            return Claim.Mine(SingleInstance(dir, file, lock))
        }

        /** Asks the copy that holds the claim to show its window. */
        fun askToShow(dir: File) {
            runCatching { File(dir, SHOW).createNewFile() }
        }
    }

    sealed interface Claim {
        class Mine(val instance: SingleInstance) : Claim
        data object Taken : Claim
        data object Unknown : Claim
    }
}
