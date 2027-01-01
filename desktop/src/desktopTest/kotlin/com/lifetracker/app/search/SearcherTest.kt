package com.lifetracker.app.search

import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.data.SiteVisitEntity
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayLoader
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class SearcherTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 20)
    private val all = HitKind.entries.toSet()

    private fun at(date: LocalDate, hour: Int, minute: Int = 0) = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private class World(val searcher: Searcher, val db: com.lifetracker.app.data.KairosDatabase, val activity: com.lifetracker.app.data.ActivityDao)

    private fun withWorld(block: suspend World.() -> Unit) {
        val dir = File.createTempFile("search", "").apply { delete(); mkdirs() }
        val db = KairosDb.open(File(dir, "kairos.db"))
        val activityDb = ActivityDb.open(File(dir, "activity.db"))
        try {
            val activity = activityDb.activityDao()
            val searcher = Searcher(db.entryDao(), db.planDao(), db.foodDao(), db.moneyDao(), db.habitDao(), activity,
                DayLoader(activity, zone), zone = zone)
            runBlocking { World(searcher, db, activity).block() }
        } finally {
            activityDb.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    private fun note(id: String, text: String, habit: String = "", deletedAt: Long = 0) =
        NoteEntity(id, habit, day.toString(), 0, text, null, "2026-12-20T10:00:00", deletedAt)

    @Test
    fun everyWordHasToBeThereInAnyOrder() = withWorld {
        db.entryDao().insert(EntryEntity(date = day.toString(), startMinute = 540, endMinute = 600, category = "Study", title = "Polity revision", note = "chapter 3"))
        db.entryDao().insert(EntryEntity(date = day.toString(), startMinute = 700, endMinute = null, category = "Study", title = "Maths", note = ""))

        val hit = searcher.find("chapter POLITY", all).hits.single()
        assertEquals(HitKind.Log, hit.kind)
        assertEquals(day, hit.date)
        assertEquals("09:00–10:00 · Study · chapter 3", hit.detail)
        assertTrue(searcher.find("polity maths", all).hits.isEmpty())
        // One letter finds too much to mean anything.
        assertTrue(searcher.find("p", all).hits.isEmpty())
    }

    @Test
    fun aPercentSignIsOnlyItself() {
        assertEquals("%50\\%\\_a%", SearchText.like("50%_a"))
    }

    @Test
    fun foodMoneyAndNotesAreFoundAndDeletedNotesAreNot() = withWorld {
        db.foodDao().upsertMeals(listOf(MealEntity("m1", day.toString(), 800, "Lunch", "Paneer curry", 200.0, 150.0, 5.0, 10.0, 8.0, "IFCT", "{}")))
        db.moneyDao().upsertEntry(MoneyEntryEntity("e1", day.toString(), 0, "", "Paneer", 120.0, "from the shop", ""))
        db.planDao().upsertNote(note("n1", "buy paneer"))
        db.planDao().upsertNote(note("n2", "paneer was old", deletedAt = 5))

        val hits = searcher.find("paneer", all, currency = "₹").hits
        assertEquals(listOf(HitKind.Note, HitKind.Food, HitKind.Money), hits.map { it.kind })
        assertEquals("Lunch · 200 g · 300 kcal", hits[1].detail)
        assertEquals("₹120 · from the shop", hits[2].detail)
        // A part that is switched off is not searched.
        assertEquals(listOf(HitKind.Food), searcher.find("paneer", setOf(HitKind.Food)).hits.map { it.kind })
    }

    @Test
    fun programsAndWebsitesAreFoundByNameAndTitleAndHiddenTimeIsNot() = withWorld {
        activity.insertBlock(ProgramBlockEntity(startMs = at(day, 9), endMs = at(day, 10), process = "Code.exe", title = "Search.kt"))
        activity.insertBlock(ProgramBlockEntity(startMs = at(day, 11), endMs = at(day, 12), process = "brave.exe", title = "Brave"))
        activity.insertVisit(SiteVisitEntity(startMs = at(day, 11), endMs = at(day, 11, 30), site = "github.com", page = null, title = "Pull requests", isPrivate = false, audibleMs = 0))
        activity.insertBlock(ProgramBlockEntity(startMs = at(day.minusDays(3), 9), endMs = at(day.minusDays(3), 9, 5), process = "Code.exe", title = null))

        val code = searcher.find("code", all).hits
        assertEquals(listOf(day, day.minusDays(3)), code.map { it.date })
        assertEquals("1 h 0 min · Search.kt", code.first().detail)
        assertEquals("github.com", searcher.find("pull requests", all).hits.single().title)

        val hide = DayEdit(id = 1, kind = DayEdit.Kind.Hide, startMs = at(day, 11), endMs = at(day, 12))
        assertTrue(searcher.find("github", all, edits = listOf(hide)).hits.isEmpty())
    }

    @Test
    fun onlyTheNewestAreShownAndItSaysSo() = withWorld {
        repeat(Searcher.PER_KIND + 5) {
            db.entryDao().insert(EntryEntity(date = day.minusDays(it.toLong()).toString(), startMinute = 0, endMinute = null, category = "Study", title = "walk", note = ""))
        }
        val found = searcher.find("walk", all)
        assertEquals(Searcher.PER_KIND, found.hits.size)
        assertEquals(day, found.hits.first().date)
        assertEquals(setOf(HitKind.Log), found.more)
    }
}
