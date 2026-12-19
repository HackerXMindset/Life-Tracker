package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HabitMilestonesTest {
    @Test
    fun firstTimeAtAMilestoneNotifiesOnce() {
        val v = HabitMilestones.check(7, 0)
        assertEquals(7, v.notify)
        assertEquals(7, v.remembered)
        val again = HabitMilestones.check(8, 7)
        assertNull(again.notify)
        assertEquals(7, again.remembered)
    }

    @Test
    fun belowTheFirstMilestoneNothingHappens() {
        val v = HabitMilestones.check(6, 0)
        assertNull(v.notify)
        assertEquals(0, v.remembered)
    }

    @Test
    fun aBrokenStreakCanBeCelebratedAgain() {
        val broken = HabitMilestones.check(2, 30)
        assertNull(broken.notify)
        assertEquals(0, broken.remembered)
        assertEquals(7, HabitMilestones.check(7, broken.remembered).notify)
    }

    @Test
    fun jumpingPastSeveralGivesTheHighest() {
        assertEquals(30, HabitMilestones.check(35, 0).notify)
    }

    @Test
    fun messageNamesTheHabit() {
        assertEquals("30 days in a row. Read is on a roll.", HabitMilestones.message("Read", 30))
    }
}
