package com.lifetracker.app.sync

import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.DayFiles
import com.lifetracker.app.data.DayStore
import com.lifetracker.app.data.DayRow
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class DayStoreTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 30)
    private val noon = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun day(vararg titles: String, at: Long = noon - 3_600_000L) =
        DeviceDay(date.toString(), 100, 5, titles.map { DayRow(at, at + 60_000L, "app", it) })

    private fun withFolders(block: (File, File) -> Unit) {
        val shared = Files.createTempDirectory("phoneshared").toFile()
        val own = Files.createTempDirectory("phoneown").toFile()
        try {
            block(shared, own)
        } finally {
            shared.deleteRecursively()
            own.deleteRecursively()
        }
    }

    private fun send(folder: File, stamp: String, device: String, day: DeviceDay) =
        File(folder, DayFiles.PHONE.fileName(stamp, device)).writeText(DayFiles.PHONE.write(listOf(day), device))

    @Test
    fun theNewestFileIsTakenInAndKeptAfterARestart() = withFolders { shared, own ->
        send(shared, "2026-12-30_10-00-00-000", "phone1", day("Old"))
        send(shared, "2026-12-30_11-00-00-000", "phone1", day("Reader", "Maps"))
        val store = DayStore(File(own, "phone-days.json"), DayFiles.PHONE, { noon }, zone)
        assertEquals(emptyList(), store.take(shared))
        assertEquals(listOf("Reader", "Maps"), store.days.value.getValue("2026-12-30").rows.map { it.title })
        // The folder can be emptied; the PC keeps what it has.
        shared.listFiles()!!.forEach { it.delete() }
        assertEquals(100, DayStore(File(own, "phone-days.json"), DayFiles.PHONE, { noon }, zone).days.value.getValue("2026-12-30").steps)
    }

    @Test
    fun anEmptyDayFromANewPhoneDoesNotWipeWhatIsHere() = withFolders { shared, own ->
        val store = DayStore(File(own, "phone-days.json"), DayFiles.PHONE, { noon }, zone)
        send(shared, "2026-12-30_10-00-00-000", "phone1", day("Reader"))
        store.take(shared)
        val empty = DeviceDay(date.toString(), 0, 0, emptyList())
        send(shared, "2026-12-30_11-00-00-000", "phone2", empty)
        store.take(shared)
        assertEquals(1, store.days.value.size)
        send(shared, "2026-12-30_12-00-00-000", "phone1", empty)
        store.take(shared)
        assertEquals(0, store.days.value.size)
    }

    @Test
    fun aDeletedDayDoesNotComeBack() = withFolders { shared, own ->
        val store = DayStore(File(own, "phone-days.json"), DayFiles.PHONE, { noon }, zone)
        send(shared, "2026-12-30_10-00-00-000", "phone1", day("Reader"))
        store.take(shared)
        assertEquals(1, store.erase(date, date))
        send(shared, "2026-12-30_11-00-00-000", "phone1", day("Reader"))
        store.take(shared)
        assertEquals(0, store.days.value.size)
        // What happens after the deletion still arrives.
        send(shared, "2026-12-30_13-00-00-000", "phone1", day("Later", at = noon + 60_000L))
        store.take(shared)
        assertEquals(listOf("Later"), store.days.value.getValue("2026-12-30").rows.map { it.title })
    }

    @Test
    fun aBrokenFileIsNamed() = withFolders { shared, own ->
        File(shared, DayFiles.PHONE.fileName("2026-12-30_10-00-00-000", "phone1")).writeText("{half")
        assertEquals(1, DayStore(File(own, "phone-days.json"), DayFiles.PHONE, { noon }, zone).take(shared).size)
    }
}
