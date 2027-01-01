package com.lifetracker.app.ask

import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.timeline.DayLoader
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class AskDataTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 20)
    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun withData(block: suspend (AskData, KairosDatabase, com.lifetracker.app.data.ActivityDao) -> Unit) {
        val dir = File.createTempFile("ask", "").apply { delete(); mkdirs() }
        val db = KairosDb.open(File(dir, "kairos.db"))
        val activityDb = ActivityDb.open(File(dir, "activity.db"))
        try {
            val activity = activityDb.activityDao()
            val data = AskData(db.entryDao(), db.planDao(), db.foodDao(), db.moneyDao(), db.habitDao(), DayLoader(activity, zone))
            runBlocking { block(data, db, activity) }
        } finally {
            activityDb.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun onlyTheTickedRecordsOfTheLastDaysAreWritten() = withData { data, db, activity ->
        activity.insertBlock(ProgramBlockEntity(startMs = at(today, 9), endMs = at(today, 10), process = "Code.exe", title = "secret-file.kt"))
        db.entryDao().insert(EntryEntity(date = today.toString(), startMinute = 600, endMinute = 660, category = "Study", title = "Polity", note = ""))
        db.entryDao().insert(EntryEntity(date = today.minusDays(7).toString(), startMinute = 600, endMinute = null, category = "Study", title = "Too old", note = ""))
        db.foodDao().upsertMeals(listOf(MealEntity("m1", today.toString(), 800, "Lunch", "Paneer", 200.0, 150.0, 5.0, 10.0, 8.0, "IFCT", "{}")))
        db.moneyDao().upsertEntry(MoneyEntryEntity("e1", today.toString(), 0, "", "Auto fare", 120.0, "", ""))
        val phone = mapOf(today.toString() to DeviceDay(today.toString(), 4200, 95, emptyList()))

        val text = data.write(AskPart.entries.filter { it.onAtFirst }.toSet(), today, 7, phone = phone, currency = "₹")
        assertContains(text, "2026-12-20 (sun)")
        assertContains(text, "Programs: Code 60 min")
        assertContains(text, "Logged 10:00-11:00 Study: Polity")
        assertContains(text, "Total 300 kcal, protein 16 g")
        assertContains(text, "Phone: 4200 steps, 95 min on screen")
        // Window titles never, money only when ticked, nothing older than the range.
        assertFalse("secret-file" in text)
        assertFalse("Auto fare" in text)
        assertFalse("Too old" in text)

        val money = data.write(setOf(AskPart.Money), today, 7, currency = "₹")
        assertContains(money, "Money spent: ₹120 Auto fare")
        assertFalse("Polity" in money)
    }

    @Test
    fun aLongHistoryIsCutAtTheOldEndAndSaysSo() = withData { data, db, _ ->
        repeat(90) { day ->
            repeat(10) {
                db.entryDao().insert(EntryEntity(date = today.minusDays(day.toLong()).toString(), startMinute = it, endMinute = null, category = "Study", title = "x".repeat(150), note = ""))
            }
        }
        val text = data.write(setOf(AskPart.Log), today, 90)
        assertTrue(text.length <= AskData.LIMIT + 100)
        assertContains(text, today.toString())
        assertContains(text, "Older days are left out")
    }

    @Test
    fun thePromptHoldsTheRecordsAndTheQuestion() {
        val prompt = AskData.prompt("  how long?  ", "RECORDS", today)
        assertContains(prompt, "----- records -----\nRECORDS\n")
        assertTrue(prompt.endsWith("Question: how long?"))
    }
}
