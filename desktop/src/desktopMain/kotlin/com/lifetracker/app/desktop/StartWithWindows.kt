package com.lifetracker.app.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

/**
 * "Start Kairos when I sign in to Windows": one value under the current user's Run key (no administrator rights needed, and
 * nothing outside the user's own account is touched). The same place Task Manager's Startup tab reads, so the person can also
 * switch it off there.
 */
class StartWithWindows(
    private val valueName: String = NAME,
    /** The command Windows runs at sign-in. */
    private val command: () -> String? = ::currentCommand,
) {
    fun isOn(): Boolean = runCatching {
        Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, KEY, valueName)
    }.getOrDefault(false)

    /** Why the last [set] failed, for the screen and for tests. */
    var lastError: String? = null
        private set

    /** Turns it on or off. Returns false when Windows refused or there is no program path to register (a plain `gradle run`). */
    fun set(on: Boolean): Boolean = runCatching {
        lastError = null
        if (on) {
            val cmd = command() ?: run { lastError = "no program path"; return false }
            if (!Advapi32Util.registryKeyExists(WinReg.HKEY_CURRENT_USER, KEY)) Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, KEY)
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, valueName, cmd)
        } else if (isOn()) {
            Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, KEY, valueName)
        }
        true
    }.getOrElse { lastError = it.toString(); false }

    /**
     * Once per computer, switches on starting with Windows and staying on after the window is closed. A copy saved by an earlier
     * build gets it too. After that the switches in Settings are the person's own.
     *
     * A run from the source code has no program to register, so it changes nothing and leaves the once for the installed app.
     */
    fun alwaysOn(prefs: DesktopPrefs): DesktopPrefs {
        if (prefs.alwaysOnDone || command() == null) return prefs
        // Do not mark the one-time setup complete if Windows refused the registry write.
        // That leaves the app free to retry on the next launch.
        val registered = set(true)
        return prefs.copy(closeToTray = true, alwaysOnDone = registered)
    }

    /** Points an entry that is on at the copy running now: it may have been moved, or installed after trying the portable one. */
    fun refresh() {
        val now = command() ?: return
        if (isOn() && registeredCommand() != now) set(true)
    }

    /** What is registered now, if anything. */
    fun registeredCommand(): String? = runCatching {
        if (isOn()) Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, KEY, valueName) else null
    }.getOrNull()

    companion object {
        const val KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
        const val NAME = "Kairos"

        /**
         * The installed program's own path, quoted, with `--hidden` so it starts in the tray and not as a window in your face.
         * Null when the app is running from the build tool (the process is `java.exe`, not Kairos).
         */
        fun currentCommand(): String? {
            val exe = ProcessHandle.current().info().command().orElse(null) ?: return null
            return commandFor(exe)
        }

        fun commandFor(exePath: String): String? {
            val name = exePath.substringAfterLast('\\').substringAfterLast('/').lowercase()
            if (!name.endsWith(".exe") || name == "java.exe" || name == "javaw.exe") return null
            return "\"$exePath\" --hidden"
        }
    }
}
