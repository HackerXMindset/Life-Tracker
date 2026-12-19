package com.lifetracker.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutReplayTest {
    @Test
    fun aShortWorkoutPlaysSlowAndALongOneFast() {
        assertEquals(10, autoRate(10 * 60_000L))
        assertEquals(30, autoRate(30 * 60_000L))
        assertEquals(60, autoRate(90 * 60_000L))
        assertEquals(300, autoRate(10 * 3_600_000L))
    }
}
