package com.lifetracker.app.habits

import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitReminders
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class ReminderClockTest {
    private val day = LocalDate.of(2026, 12, 23)
    private var time = LocalDateTime.of(2026, 12, 23, 7, 0)

    private fun withHabit(vararg reminders: HabitReminders.Reminder, block: suspend (ReminderClock, HabitBoard, KairosDatabase) -> Unit) {
        val file = File.createTempFile("remind", ".db")
        val db = KairosDb.open(file)
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { time }, newId = { "h1" })
            val clock = ReminderClock(db.habitDao()) { time }
            runBlocking {
                assertNull(board.save(HabitForm(name = "Read", reminders = reminders.toList()), null))
                block(clock, board, db)
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute)
    private val eight = HabitReminders.Reminder("r1", 8, 0, message = "Ten pages")

    @Test
    fun ringsOnceWhenItsTimeComes() = withHabit(eight) { clock, _, _ ->
        time = at(7, 59)
        assertEquals(emptyList(), clock.due(true))
        time = at(8, 0)
        assertEquals(listOf(Nudge("Read", "Ten pages")), clock.due(true))
        time = at(8, 1)
        assertEquals(emptyList(), clock.due(true))
    }

    @Test
    fun aHabitDoneTodayStaysQuiet() = withHabit(eight) { clock, board, db ->
        board.tap(db.habitDao().allHabits().single(), day)
        time = at(8, 0)
        assertEquals(emptyList(), clock.due(true))
    }

    @Test
    fun switchedOffNothingRingsAndNothingIsSavedUp() = withHabit(eight) { clock, _, _ ->
        time = at(8, 0)
        assertEquals(emptyList(), clock.due(false))
        time = at(8, 1)
        assertEquals(emptyList(), clock.due(true))
    }

    @Test
    fun afterSleepOnlyTheLastHourStillRings() = withHabit(eight) { clock, _, _ ->
        time = at(12, 0)
        assertEquals(emptyList(), clock.due(true))
    }

    @Test
    fun aReminderMissedByMinutesStillRings() = withHabit(eight) { clock, _, _ ->
        time = at(8, 40)
        assertEquals(1, clock.due(true).size)
    }

    @Test
    fun notOnADayLeftOut() = withHabit(eight.copy(days = listOf(1))) { clock, _, _ ->
        time = at(8, 0) // a Wednesday
        assertEquals(emptyList(), clock.due(true))
    }

    @Test
    fun anHourlyOneRingsAgainAndTwoTogetherAreOne() = withHabit(eight.copy(everyHours = 2, untilMinute = 12 * 60), eight.copy(id = "r2", message = "")) { clock, _, _ ->
        time = at(8, 0)
        assertEquals(1, clock.due(true).size)
        time = at(9, 59)
        assertEquals(emptyList(), clock.due(true))
        time = at(10, 0)
        assertEquals(1, clock.due(true).size)
    }
}
