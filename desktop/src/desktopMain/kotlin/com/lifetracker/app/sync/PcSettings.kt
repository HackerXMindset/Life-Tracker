package com.lifetracker.app.sync

import com.lifetracker.app.data.SettingsSync
import com.lifetracker.app.data.SharedSettings
import com.lifetracker.app.desktop.DesktopPrefs
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** [SettingsSync] for the PC: the shared settings as [DesktopPrefs] holds them, and the files in the folder. */
class PcSettings(private val dir: File, now: () -> Long = System::currentTimeMillis) {
    private val sync = SettingsSync(File(dir, "sync-settings.json"), phone = false, now = now)

    private fun device(): String {
        val file = File(dir, "sync-settings-device.txt")
        runCatching { file.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        return UUID.randomUUID().toString().replace("-", "").take(8).also {
            file.absoluteFile.parentFile?.mkdirs()
            file.writeText(it)
        }
    }

    /**
     * Exchanges settings through [folder]. [change] is handed what arrived, to lay over the settings as they are then
     * (not over [prefs], which may be old by that time).
     */
    fun exchange(folder: File, prefs: DesktopPrefs, change: ((DesktopPrefs) -> DesktopPrefs) -> Unit) {
        val device = device()
        val files = folder.listFiles().orEmpty().filter { it.isFile }.associateBy { it.name }
        val others = SettingsSync.newestOfOthers(files.keys.toList(), device)
            .map { files.getValue(it) }
            .filter { it.length() <= SettingsSync.MAX_BYTES }
            .map { it.readText() }
        val own = files.filterKeys { SettingsSync.deviceOf(it) == device }
        val run = sync.run(values(prefs), others, device, again = own.isEmpty())
        if (run.apply.isNotEmpty()) change { apply(it, run.apply) }
        run.text?.let { text ->
            val name = SettingsSync.fileName(LocalDateTime.now().format(STAMP), device)
            val part = File(folder, "$name.part")
            part.writeText(text)
            Files.move(part.toPath(), File(folder, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            own.filterKeys { it != name }.values.forEach { it.delete() }
        }
        sync.done(run)
    }

    companion object {
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")

        fun values(p: DesktopPrefs): Map<String, String> = mapOf(
            SharedSettings.WATER to SharedSettings.water(p.waterGoalMl, p.glassMl),
            SharedSettings.WEIGHT_GOAL to SharedSettings.decimal(p.weightGoalKg),
            SharedSettings.FAST to SharedSettings.fast(p.fastStartMs, p.fastGoalHours),
            SharedSettings.CURRENCY to p.moneyCurrency,
            SharedSettings.MONEY_START to SharedSettings.decimal(p.moneyStart),
            SharedSettings.MONTH_DAY to p.moneyStartDay.toString(),
            SharedSettings.MAIN_BOOK to p.moneyMainName,
        )

        fun apply(prefs: DesktopPrefs, values: Map<String, String>): DesktopPrefs = values.entries.fold(prefs) { p, (key, value) ->
            when (key) {
                SharedSettings.WATER -> SharedSettings.pair(value)
                    ?.let { p.copy(waterGoalMl = it.first.toInt().coerceIn(500, 10_000), glassMl = it.second.toInt().coerceIn(50, 2_000)) }
                SharedSettings.WEIGHT_GOAL -> value.toDoubleOrNull()?.let { p.copy(weightGoalKg = it.coerceAtLeast(0.0)) }
                SharedSettings.FAST -> SharedSettings.pair(value)
                    ?.let { p.copy(fastStartMs = it.first.coerceAtLeast(0), fastGoalHours = it.second.toInt().coerceIn(1, 72)) }
                SharedSettings.CURRENCY -> value.trim().take(4).takeIf { it.isNotEmpty() }?.let { p.copy(moneyCurrency = it) }
                SharedSettings.MONEY_START -> value.toDoubleOrNull()?.let { p.copy(moneyStart = it) }
                SharedSettings.MONTH_DAY -> value.toIntOrNull()?.let { p.copy(moneyStartDay = it.coerceIn(1, 28)) }
                SharedSettings.MAIN_BOOK -> value.trim().take(24).takeIf { it.isNotEmpty() }?.let { p.copy(moneyMainName = it) }
                else -> null
            } ?: p
        }
    }
}
