package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WritePlanTest {
    @Test
    fun newAndChangedAreSentUnchangedAreNot() {
        val plan = WritePlan.plan(
            desired = mapOf("kairos-meal-a" to "1", "kairos-meal-b" to "2", "kairos-water-2026-12-01" to "9"),
            written = mapOf("kairos-meal-a" to "1", "kairos-meal-b" to "old"),
        )
        assertEquals(listOf("kairos-meal-b", "kairos-water-2026-12-01"), plan.send)
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun deletedThingsAreRemoved() {
        val plan = WritePlan.plan(desired = mapOf("kairos-meal-a" to "1"), written = mapOf("kairos-meal-a" to "1", "kairos-weight-2026-12-01" to "x"))
        assertTrue(plan.send.isEmpty())
        assertEquals(listOf("kairos-weight-2026-12-01"), plan.remove)
    }

    @Test
    fun nothingToDoWhenInSync() {
        val same = mapOf("kairos-meal-a" to "1")
        val plan = WritePlan.plan(same, same)
        assertTrue(plan.send.isEmpty() && plan.remove.isEmpty())
    }

    @Test
    fun fingerprintChangesWithAnyPart() {
        assertEquals(WritePlan.fingerprint("a", 1, 2.5), WritePlan.fingerprint("a", 1, 2.5))
        assertNotEquals(WritePlan.fingerprint("a", 1, 2.5), WritePlan.fingerprint("a", 1, 2.6))
    }

    @Test
    fun idsBelongToTheirKind() {
        assertEquals("meal", WritePlan.kindOf(WritePlan.MEAL + "x"))
        assertEquals("water", WritePlan.kindOf(WritePlan.WATER + "2026-12-01"))
        assertEquals("weight", WritePlan.kindOf(WritePlan.WEIGHT + "2026-12-01"))
        assertEquals("", WritePlan.kindOf("other"))
    }

    @Test
    fun mealKindsAndWorth() {
        assertEquals("lunch", WritePlan.mealKind("Lunch"))
        assertEquals("", WritePlan.mealKind("brunch"))
        assertTrue(WritePlan.worthSending(1.0))
        assertTrue(!WritePlan.worthSending(0.0))
    }
}
