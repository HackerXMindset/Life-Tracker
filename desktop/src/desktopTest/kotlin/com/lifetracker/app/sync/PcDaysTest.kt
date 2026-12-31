package com.lifetracker.app.sync

import com.lifetracker.app.data.DayFiles
import com.lifetracker.app.data.DayStore
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.Segment
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class PcDaysTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 30)
    private val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(hour: Int, minute: Int = 0, second: Int = 0) = start + ((hour * 60 + minute) * 60 + second) * 1000L

    private val rules = CategoryRules(mapOf(CategoryRules.key("Code.exe", null) to "Work"))

    private fun code(from: Long, to: Long, title: String? = null) = Segment(from, to, "Code.exe", null, title)

    @Test
    fun piecesOfOneProgramAreOneRowAndFlickersOnlyCount() {
        val day = PcDays.build(
            date,
            listOf(
                code(at(9), at(9, 10), "short.kt"),
                code(at(9, 10, 30), at(9, 40), "long.kt"),
                Segment(at(10), at(10, 0, 30), "explorer.exe", null, null),
                Segment(at(11), at(11, 5), "brave.exe", "github.com", "Pull requests"),
            ),
            rules,
            listOf(FocusSessionData("f1", "", 25, 1500, true, at(14), "")),
        )
        assertEquals(listOf("Code", "github.com", "Focus session"), day.rows.map { it.title })
        assertEquals(listOf("program", "site", "focus"), day.rows.map { it.kind })
        assertEquals(at(9), day.rows.first().startMs)
        assertEquals(at(9, 40), day.rows.first().endMs)
        assertEquals("Work · long.kt", day.rows.first().detail)
        // 10 min + 29 min 30 s + 30 s + 5 min
        assertEquals(45, day.activeMinutes)
        assertEquals(44, day.byActivity["Work"])
    }

    @Test
    fun theFileReachesThePhoneAndOnlyTheNewestStays() = runBlocking {
        val shared = Files.createTempDirectory("pcshared").toFile()
        val pc = Files.createTempDirectory("pcown").toFile()
        val phone = Files.createTempDirectory("pcphone").toFile()
        try {
            val send = PcDaysSend(pc)
            var title = "one.kt"
            val make: suspend (LocalDate) -> DeviceDay = { d ->
                val segments = if (d == date) listOf(code(at(9), at(9, 30), title)) else emptyList()
                PcDays.build(d, segments, rules, emptyList())
            }
            assertEquals(true, send.send(shared, date, "same", make))
            assertEquals(false, send.send(shared, date, "same", make))
            title = "two.kt"
            assertEquals(true, send.send(shared, date, "same", make))
            assertEquals(1, shared.listFiles()!!.count { DayFiles.PC.deviceOf(it.name) != null })

            val store = DayStore(File(phone, "pc-days.json"), DayFiles.PC, { at(23) }, zone)
            assertEquals(emptyList(), store.take(shared))
            assertEquals("Work · two.kt", store.days.value.getValue(date.toString()).rows.single().detail)
        } finally {
            shared.deleteRecursively()
            pc.deleteRecursively()
            phone.deleteRecursively()
        }
    }
}
