package com.lifetracker.app.tracking

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference

/**
 * Looks at the real computer through Windows calls: the window in front, its program and title, and how long since the last
 * key press or mouse move. Never throws: a window it cannot read just gives a reading with no program.
 */
class WindowsReader : WindowReader {
    override fun read(): Reading {
        val idle = runCatching { idleMs() }.getOrDefault(0L)
        val hwnd = runCatching { User32.INSTANCE.GetForegroundWindow() }.getOrNull()
        if (hwnd == null || hwnd.pointer == null) return Reading(null, null, idle, locked = false)
        val process = runCatching { processName(hwnd) }.getOrNull()
        val title = runCatching { titleOf(hwnd) }.getOrNull()?.takeIf { it.isNotBlank() }
        val locked = process != null && process.lowercase() in LOCK_SCREEN_PROGRAMS
        return Reading(process, title, idle, locked)
    }

    private fun idleMs(): Long {
        val info = WinUser.LASTINPUTINFO()
        if (!User32.INSTANCE.GetLastInputInfo(info)) return 0L
        // Both are in milliseconds since Windows started; the difference stays right across the 49-day wrap.
        return ((Kernel32.INSTANCE.GetTickCount().toLong() - info.dwTime.toLong()) and 0xFFFFFFFFL)
    }

    private fun titleOf(hwnd: WinDef.HWND): String {
        val buffer = CharArray(512)
        val n = User32.INSTANCE.GetWindowText(hwnd, buffer, buffer.size)
        return String(buffer, 0, n.coerceAtLeast(0))
    }

    private fun processName(hwnd: WinDef.HWND): String? {
        val pid = IntByReference()
        User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid)
        if (pid.value == 0) return null
        val handle = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION, false, pid.value) ?: return null
        try {
            val buffer = CharArray(1024)
            val size = IntByReference(buffer.size)
            if (!Kernel32.INSTANCE.QueryFullProcessImageName(handle, 0, buffer, size)) return null
            val path = String(buffer, 0, size.value)
            return path.substringAfterLast('\\').substringAfterLast('/').ifBlank { null }
        } finally {
            Kernel32.INSTANCE.CloseHandle(handle)
        }
    }

    companion object {
        /** When one of these is in front, the screen is locked or showing the sign-in. */
        val LOCK_SCREEN_PROGRAMS = setOf("logonui.exe", "lockapp.exe")

        val isWindows: Boolean get() = System.getProperty("os.name", "").lowercase().startsWith("windows")
    }
}
