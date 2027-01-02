package com.lifetracker.app.desktop

import com.lifetracker.app.ui.theme.ThemeMode
import com.lifetracker.app.ui.theme.ThemeModes
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/** Where a screen is, in the units Compose and Java use for windows (not physical pixels on a scaled screen). */
data class Bounds(val x: Int, val y: Int, val width: Int, val height: Int)

/** The window and a few app choices, remembered between runs. */
data class DesktopPrefs(
    /** Top-left of the window when it is not maximized. Null: let Windows place it. */
    val x: Int? = null,
    val y: Int? = null,
    val width: Int = DEFAULT_WIDTH,
    val height: Int = DEFAULT_HEIGHT,
    val maximized: Boolean = false,
    /** Start with the window hidden, only the tray icon showing. */
    val startInTray: Boolean = false,
    /** Closing the window hides it to the tray instead of quitting. On: a tracker that stops at the X misses the day. */
    val closeToTray: Boolean = true,
    /** The one-time switching on of "start with Windows" and "keep running" has happened; the person's choice rules after it. */
    val alwaysOnDone: Boolean = false,
    val theme: ThemeMode = ThemeMode.System,
    /** The switch that stops program tracking. */
    val trackingPaused: Boolean = false,
    /** Programs never recorded, such as a password manager. Names like `KeePass.exe`, case does not matter. */
    val ignoredPrograms: List<String> = emptyList(),
    /** Keep window titles (they can name files and pages). Off: only the program is recorded. */
    val recordTitles: Boolean = true,
    /** Keep counting while a video plays in the browser, even with no key or mouse for a while. */
    val countVideos: Boolean = true,
    /** Habit reminders as Windows notifications, for every habit at once. */
    val habitReminders: Boolean = true,
    /** How habit cards show their days: "Week", "Month" (the phone's own start) or "Year". */
    val habitView: String = "Month",
    /** Weigh today's bar by each habit's difficulty, as the phone's switch does. */
    val weighByDifficulty: Boolean = false,
    /** The day's water goal and the size of one glass, in ml (the phone's own starting values). */
    val waterGoalMl: Int = 3000,
    val glassMl: Int = 250,
    /** The weight you aim for, or 0 for none. */
    val weightGoalKg: Double = 0.0,
    /** When the running fast started, or 0 when not fasting. */
    val fastStartMs: Long = 0,
    val fastGoalHours: Int = 16,
    /** The money page: your currency sign, what you had before you began, and the stretch of time it shows. */
    val moneyCurrency: String = "₹",
    val moneyStart: Double = 0.0,
    val moneyRange: String = "All",
    val moneyFrom: String = "",
    val moneyTo: String = "",
    /** The open money book ("" = the main one), what the main one is called, the day a budget month starts, and people added by name. */
    val moneyLedger: String = "",
    val moneyMainName: String = "Main",
    val moneyStartDay: Int = 1,
    val moneyPeople: List<String> = emptyList(),
    /** The folder shared with the phone, or "" when syncing is off. */
    val syncFolder: String = "",
    /** Ids of the parts switched off ([Part]). */
    val offParts: Set<String> = emptySet(),
    /** Look for a new version once a day and say so, and the version last said. */
    val lookForUpdates: Boolean = true,
    /** Notes Kairos brings up by itself. Off until switched on. */
    val budgetNotes: Boolean = false,
    val eveningNote: Boolean = false,
    val updateSeen: String = "",
) {
    fun toJson(): String = JSONObject().apply {
        x?.let { put("x", it) }
        y?.let { put("y", it) }
        put("width", width)
        put("height", height)
        put("maximized", maximized)
        put("startInTray", startInTray)
        put("closeToTray", closeToTray)
        put("alwaysOnDone", alwaysOnDone)
        put("theme", theme.name)
        put("trackingPaused", trackingPaused)
        put("ignoredPrograms", org.json.JSONArray(ignoredPrograms))
        put("recordTitles", recordTitles)
        put("countVideos", countVideos)
        put("habitReminders", habitReminders)
        put("habitView", habitView)
        put("weighByDifficulty", weighByDifficulty)
        put("waterGoalMl", waterGoalMl)
        put("glassMl", glassMl)
        put("weightGoalKg", weightGoalKg)
        put("fastStartMs", fastStartMs)
        put("fastGoalHours", fastGoalHours)
        put("moneyCurrency", moneyCurrency)
        put("moneyStart", moneyStart)
        put("moneyRange", moneyRange)
        put("moneyFrom", moneyFrom)
        put("moneyTo", moneyTo)
        put("moneyLedger", moneyLedger)
        put("moneyMainName", moneyMainName)
        put("moneyStartDay", moneyStartDay)
        put("moneyPeople", org.json.JSONArray(moneyPeople))
        put("syncFolder", syncFolder)
        put("offParts", org.json.JSONArray(offParts.sorted()))
        put("lookForUpdates", lookForUpdates)
        put("budgetNotes", budgetNotes)
        put("eveningNote", eveningNote)
        put("updateSeen", updateSeen)
    }.toString(2)

    /** The same prefs with the window's place updated. A maximized window keeps the size it had before it was maximized. */
    fun withWindow(floating: Boolean, x: Int?, y: Int?, width: Int, height: Int): DesktopPrefs =
        if (floating) copy(x = x, y = y, width = width, height = height, maximized = false) else copy(maximized = true)

    companion object {
        const val DEFAULT_WIDTH = 1100
        const val DEFAULT_HEIGHT = 720
        const val MIN_WIDTH = 760
        const val MIN_HEIGHT = 520

        /** Reads saved prefs. Anything missing or wrong falls back to the default for that one value. */
        fun parse(text: String?): DesktopPrefs {
            val json = runCatching { JSONObject(text ?: "") }.getOrNull() ?: return DesktopPrefs()
            fun int(name: String): Int? = if (json.has(name) && json.opt(name) is Number) json.getInt(name) else null
            return DesktopPrefs(
                x = int("x"),
                y = int("y"),
                width = int("width") ?: DEFAULT_WIDTH,
                height = int("height") ?: DEFAULT_HEIGHT,
                maximized = json.optBoolean("maximized", false),
                startInTray = json.optBoolean("startInTray", false),
                closeToTray = json.optBoolean("closeToTray", true),
                alwaysOnDone = json.optBoolean("alwaysOnDone", false),
                theme = ThemeModes.parse(json.optString("theme", "")),
                trackingPaused = json.optBoolean("trackingPaused", false),
                ignoredPrograms = json.optJSONArray("ignoredPrograms")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optString(it, "").trim().takeIf { s -> s.isNotEmpty() } }
                } ?: emptyList(),
                recordTitles = json.optBoolean("recordTitles", true),
                countVideos = json.optBoolean("countVideos", true),
                habitReminders = json.optBoolean("habitReminders", true),
                habitView = json.optString("habitView", "Month"),
                weighByDifficulty = json.optBoolean("weighByDifficulty", false),
                waterGoalMl = json.optInt("waterGoalMl", 3000).coerceIn(500, 10_000),
                glassMl = json.optInt("glassMl", 250).coerceIn(50, 2_000),
                weightGoalKg = json.optDouble("weightGoalKg", 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0,
                fastStartMs = json.optLong("fastStartMs", 0L).coerceAtLeast(0L),
                fastGoalHours = json.optInt("fastGoalHours", 16).coerceIn(1, 72),
                moneyCurrency = json.optString("moneyCurrency", "₹").trim().take(4).ifEmpty { "₹" },
                moneyStart = json.optDouble("moneyStart", 0.0).takeIf { it.isFinite() } ?: 0.0,
                moneyRange = json.optString("moneyRange", "All"),
                moneyFrom = json.optString("moneyFrom", ""),
                moneyTo = json.optString("moneyTo", ""),
                moneyLedger = json.optString("moneyLedger", ""),
                moneyMainName = json.optString("moneyMainName", "Main").trim().take(24).ifEmpty { "Main" },
                moneyStartDay = json.optInt("moneyStartDay", 1).coerceIn(1, 28),
                syncFolder = json.optString("syncFolder", ""),
                lookForUpdates = json.optBoolean("lookForUpdates", true),
                budgetNotes = json.optBoolean("budgetNotes", false),
                eveningNote = json.optBoolean("eveningNote", false),
                updateSeen = json.optString("updateSeen", ""),
                offParts = json.optJSONArray("offParts")?.let { a ->
                    (0 until a.length()).map { a.optString(it, "") }.filter { id -> Part.entries.any { it.id == id } }.toSet()
                } ?: emptySet(),
                moneyPeople = json.optJSONArray("moneyPeople")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optString(it, "").trim().takeIf { s -> s.isNotEmpty() } }
                } ?: emptyList(),
            )
        }
    }
}

/** Puts a remembered window somewhere you can see it, even if the screens have changed since. */
object WindowFit {
    /** How much of the window's top edge must be on a screen so you can still grab it. */
    private const val GRAB_WIDTH = 120
    private const val TITLE_BAR = 40

    class Fitted(val x: Int?, val y: Int?, val width: Int, val height: Int)

    fun fit(prefs: DesktopPrefs, screens: List<Bounds>): Fitted {
        val biggestWidth = screens.maxOfOrNull { it.width } ?: Int.MAX_VALUE
        val biggestHeight = screens.maxOfOrNull { it.height } ?: Int.MAX_VALUE
        val width = prefs.width.coerceIn(DesktopPrefs.MIN_WIDTH, maxOf(DesktopPrefs.MIN_WIDTH, biggestWidth))
        val height = prefs.height.coerceIn(DesktopPrefs.MIN_HEIGHT, maxOf(DesktopPrefs.MIN_HEIGHT, biggestHeight))
        val x = prefs.x
        val y = prefs.y
        if (x == null || y == null || screens.isEmpty()) return Fitted(null, null, width, height)
        val grabbable = screens.any { s ->
            val overlapX = minOf(x + width, s.x + s.width) - maxOf(x, s.x)
            val overlapY = minOf(y + TITLE_BAR, s.y + s.height) - maxOf(y, s.y)
            overlapX >= GRAB_WIDTH && overlapY >= TITLE_BAR / 2
        }
        return if (grabbable) Fitted(x, y, width, height) else Fitted(null, null, width, height)
    }
}

/** The prefs file: `%APPDATA%\Kairos\desktop.json`. */
class PrefsStore(private val file: File) {
    fun load(): DesktopPrefs = DesktopPrefs.parse(runCatching { file.readText() }.getOrNull())

    /** Writes to a temporary file first, then swaps it in, so a crash mid-write never leaves a half file. */
    fun save(prefs: DesktopPrefs) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(prefs.toJson())
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    companion object {
        fun default(): PrefsStore {
            val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + File.separator + ".config")
            return PrefsStore(File(File(base, "Kairos"), "desktop.json"))
        }
    }
}
