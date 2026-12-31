package com.lifetracker.app.data.streak

import com.lifetracker.app.data.CompletionEntity
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakDaysTest {
    private val date = LocalDate.of(2026, 12, 30)
    private val day = date.toString()
    private fun row(count: Double) = CompletionEntity("h1", day, count, 480)
    private fun sent(count: Double) = listOf(StreakCompletion(date, count, 480))

    @Test
    fun theFirstLookStampsNothingAsAChange() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(1.0))) { 500L }
        assertTrue(marks.times().isEmpty())
    }

    @Test
    fun anUnTickIsNewerThanTheOtherSidesOldTick() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(1.0))) { 500L }
        marks.notice(emptyList()) { 900L }
        assertEquals(900L, marks.times().getValue("h1").getValue(date))
        // The other device still has the tick, stamped older or not at all.
        for (times in listOf(mapOf(date to 800L), emptyMap())) {
            val changes = marks.merge("h1", sent(1.0), times, emptyMap())
            assertTrue(changes.write.isEmpty())
            assertTrue(changes.remove.isEmpty())
        }
    }

    @Test
    fun aNewerUnTickRemovesAndANewerTickComesBack() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(2.0))) { 500L }
        val gone = marks.merge("h1", emptyList(), mapOf(date to 700L), mapOf(day to row(2.0)))
        assertEquals(listOf("h1" to day), gone.remove)
        // What was taken in is not seen as a change made here.
        marks.notice(emptyList()) { 5_000L }
        assertEquals(700L, marks.times().getValue("h1").getValue(date))
        val back = marks.merge("h1", sent(1.0), mapOf(date to 800L), emptyMap())
        assertEquals(1.0, back.write.single().count, 0.0)
    }

    @Test
    fun daysNobodyChangedStillKeepTheBiggerAmount() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(2.0))) { 500L }
        assertTrue(marks.merge("h1", sent(1.0), emptyMap(), mapOf(day to row(2.0))).write.isEmpty())
        assertEquals(3.0, marks.merge("h1", sent(3.0), emptyMap(), mapOf(day to row(2.0))).write.single().count, 0.0)
    }

    @Test
    fun whatABackupBroughtAndTookIsNotAChangeMadeHere() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(1.0))) { 500L }
        marks.accept(emptyList())
        marks.notice(emptyList()) { 900L }
        assertTrue(marks.times().isEmpty())
    }

    @Test
    fun theStampsSurviveARestartAndTravelInTheFile() {
        val marks = HabitDayMarks()
        marks.notice(listOf(row(1.0))) { 500L }
        marks.notice(emptyList()) { 900L }
        assertEquals(marks.times(), HabitDayMarks.parse(marks.toText()).times())

        val habit = com.lifetracker.app.data.HabitEntity(
            id = "h1", name = "Read", icon = "", category = "", color = 1L, kind = 0, quantKind = 0, unitLabel = "", target = 1.0,
            step = 1.0, anyAmount = false, startMinute = -1, durationMinutes = 0, startedOn = day, archived = false, sortOrder = 0,
            raw = "{}",
        )
        val text = StreakBackupWriter.build(
            "abcd1234", LocalDateTime.of(2026, 12, 30, 12, 0), listOf(habit), emptyList(), emptyList(), emptyList(),
            changes = mapOf("h1" to 900L), dayTimes = marks.times(),
        )!!
        assertEquals(marks.times(), StreakParser.parse(text).dayTimes)
    }
}
