package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRulesTest {
    @Test
    fun modesAndStrictnessAreFoundByKey() {
        assertEquals(LockMode.OFF, LockMode.of(null))
        assertEquals(LockMode.OFF, LockMode.of("nonsense"))
        assertEquals(LockMode.FACE, LockMode.of("face"))
        assertEquals(Strictness.NORMAL, Strictness.of(null))
        assertEquals(Strictness.STRICT, Strictness.of("strict"))
        assertTrue(Strictness.RELAXED.threshold < Strictness.NORMAL.threshold && Strictness.NORMAL.threshold < Strictness.STRICT.threshold)
    }

    @Test
    fun theStayTimesAreTheOnesOffered() {
        assertEquals(listOf(0, 1, 5, 15, 30, 60), LockRules.STAY_OPTIONS.map { it.first })
        assertEquals("Every time", LockRules.stayLabel(0))
        assertEquals("1 hour", LockRules.stayLabel(60))
        assertEquals(5, LockRules.cleanStay(7))
        assertEquals(15, LockRules.cleanStay(15))
    }

    @Test
    fun aScreenLocksAgainAfterTheChosenTime() {
        assertEquals(1_000L, LockRules.lockedAgainAt(1_000L, 0))
        assertEquals(1_000L + 15 * 60_000L, LockRules.lockedAgainAt(1_000L, 15))
        assertEquals(1_000L + 5 * 60_000L, LockRules.lockedAgainAt(1_000L, 99))
    }

    @Test
    fun theTimerDecidesWhetherAScreenIsStillOpen() {
        assertTrue(LockRules.isOpen(LockRules.OPEN, 5_000L))
        assertFalse(LockRules.isOpen(0L, 5_000L))
        assertFalse(LockRules.isOpen(5_000L, 5_000L))
        assertTrue(LockRules.isOpen(5_001L, 5_000L))
        assertEquals(LockRules.OPEN, LockRules.onReturn(10_000L, 5_000L))
        assertEquals(0L, LockRules.onReturn(4_000L, 5_000L))
        // "Every time": left at 5,000 and back at 5,000 or later is locked.
        assertEquals(0L, LockRules.onReturn(LockRules.lockedAgainAt(5_000L, 0), 5_000L))
    }

    @Test
    fun faceScanWithNoFaceFallsBackToThePhoneLock() {
        assertEquals(LockMode.PHONE, LockRules.effectiveMode(LockMode.FACE, false))
        assertEquals(LockMode.FACE, LockRules.effectiveMode(LockMode.FACE, true))
        assertEquals(LockMode.OFF, LockRules.effectiveMode(LockMode.OFF, false))
        assertEquals(LockMode.PHONE, LockRules.effectiveMode(LockMode.PHONE, true))
    }

    @Test
    fun theThirdMissedScanAsksForThePin() {
        assertFalse(LockRules.needsPin(2))
        assertTrue(LockRules.needsPin(3))
        assertTrue(LockRules.needsPin(4))
    }

    @Test
    fun settingsLeftOpenIsNoticed() {
        val food = mapOf("Food" to LockMode.PHONE, "Settings" to LockMode.OFF)
        assertTrue(LockRules.settingsLeftOpen(food, "Settings"))
        assertFalse(LockRules.settingsLeftOpen(food + ("Settings" to LockMode.FACE), "Settings"))
        assertFalse(LockRules.settingsLeftOpen(mapOf("Food" to LockMode.OFF, "Settings" to LockMode.OFF), "Settings"))
        assertFalse(LockRules.settingsLeftOpen(mapOf("Settings" to LockMode.PHONE), "Settings"))
    }

    private fun open(placeId: String, startMs: Long = 1L, ignored: Boolean = false) =
        PlaceVisitEntity("v$startMs", placeId, startMs, startMs, 0.0, 0.0, "auto", true, ignored)

    @Test
    fun placeNowReadsTheLatestOpenStay() {
        assertEquals(PlaceNow.Unknown, LockRules.placeNow(null))
        assertEquals(PlaceNow.Unknown, LockRules.placeNow(emptyList()))
        assertEquals(PlaceNow.Unknown, LockRules.placeNow(listOf(open("home", ignored = true))))
        assertEquals(PlaceNow.Elsewhere, LockRules.placeNow(listOf(open(""))))
        assertEquals(PlaceNow.At("work"), LockRules.placeNow(listOf(open("home", 1), open("work", 5))))
    }

    @Test
    fun everywhereAlwaysLocks() {
        assertTrue(LockRules.lockApplies(LockWhere.ALWAYS, setOf("home"), true, PlaceNow.At("home")))
    }

    @Test
    fun exceptSkipsTheLockOnlyAtAChosenPlace() {
        val chosen = setOf("home")
        assertFalse(LockRules.lockApplies(LockWhere.EXCEPT, chosen, true, PlaceNow.At("home")))
        assertTrue(LockRules.lockApplies(LockWhere.EXCEPT, chosen, true, PlaceNow.At("shop")))
        assertTrue(LockRules.lockApplies(LockWhere.EXCEPT, chosen, true, PlaceNow.Elsewhere))
        assertTrue(LockRules.lockApplies(LockWhere.EXCEPT, chosen, true, PlaceNow.Unknown))
    }

    @Test
    fun onlyLocksAtChosenPlacesAndWhenUnknown() {
        val chosen = setOf("office")
        assertTrue(LockRules.lockApplies(LockWhere.ONLY, chosen, true, PlaceNow.At("office")))
        assertFalse(LockRules.lockApplies(LockWhere.ONLY, chosen, true, PlaceNow.At("home")))
        assertFalse(LockRules.lockApplies(LockWhere.ONLY, chosen, true, PlaceNow.Elsewhere))
        assertTrue(LockRules.lockApplies(LockWhere.ONLY, chosen, true, PlaceNow.Unknown))
    }

    @Test
    fun placesRuleIsIgnoredWhenPlacesIsOffOrNothingIsChosen() {
        assertTrue(LockRules.lockApplies(LockWhere.EXCEPT, setOf("home"), false, PlaceNow.At("home")))
        assertTrue(LockRules.lockApplies(LockWhere.EXCEPT, emptySet(), true, PlaceNow.At("home")))
        assertTrue(LockRules.lockApplies(LockWhere.ONLY, emptySet(), true, PlaceNow.Elsewhere))
    }

    @Test
    fun whereKeysRoundTripAndDefaultToEverywhere() {
        LockWhere.entries.forEach { assertEquals(it, LockWhere.of(it.key)) }
        assertEquals(LockWhere.ALWAYS, LockWhere.of(null))
        assertEquals(LockWhere.ALWAYS, LockWhere.of("nonsense"))
    }

    private fun frame(faces: Int = 1, big: Boolean = true, live: Boolean = true, sim: Float = 0.9f) = FrameCheck(faces, big, live, sim)

    @Test
    fun watchStaysOpenWhileItIsYou() {
        val w = FaceWatch(0.70f, 3_000L, 0L)
        for (t in 1..20) assertEquals(WatchResult.Fine, w.onFrame(frame(), t * 1000L))
    }

    @Test
    fun watchLocksAtOnceOnAClearlyDifferentFace() {
        val w = FaceWatch(0.70f, 3_000L, 0L)
        val r = w.onFrame(frame(sim = 0.30f), 1_000L)
        assertTrue(r is WatchResult.Lock)
        assertEquals("A different face was in front of the camera", (r as WatchResult.Lock).reason)
    }

    @Test
    fun watchForgivesAnUnsureMatchForTheGraceTime() {
        val w = FaceWatch(0.70f, 3_000L, 0L)
        assertEquals(WatchResult.Fine, w.onFrame(frame(sim = 0.60f), 1_000L))
        assertEquals(WatchResult.Fine, w.onFrame(frame(sim = 0.60f), 2_000L))
        assertTrue(w.onFrame(frame(sim = 0.60f), 3_000L) is WatchResult.Lock)
    }

    @Test
    fun watchLocksWhenNobodyIsThereForTheGraceTimeAndAClearMatchResetsIt() {
        val w = FaceWatch(0.70f, 3_000L, 0L)
        assertEquals(WatchResult.Fine, w.onFrame(frame(faces = 0, big = false, sim = -1f), 2_000L))
        assertEquals(WatchResult.Fine, w.onFrame(frame(), 2_500L))
        assertEquals(WatchResult.Fine, w.onFrame(frame(faces = 0, big = false, sim = -1f), 5_000L))
        val r = w.onFrame(frame(faces = 0, big = false, sim = -1f), 5_500L)
        assertEquals("No face was seen for 3 seconds", (r as WatchResult.Lock).reason)
    }

    @Test
    fun watchSeveralFacesAndPhotosOnlyLockAfterTheGraceTime() {
        val w = FaceWatch(0.70f, 3_000L, 0L)
        assertEquals(WatchResult.Fine, w.onFrame(frame(faces = 2, big = false, sim = -1f), 1_000L))
        val r = w.onFrame(frame(faces = 2, big = false, sim = -1f), 3_000L)
        assertEquals("More than one face was in view", (r as WatchResult.Lock).reason)
        val w2 = FaceWatch(0.70f, 3_000L, 0L)
        assertEquals(WatchResult.Fine, w2.onFrame(frame(live = false, sim = 0.1f), 1_000L))
    }

    @Test
    fun watchTimerRunsOutEvenWithoutPictures() {
        val w = FaceWatch(0.70f, 3_000L, 10_000L)
        assertEquals(WatchResult.Fine, w.expire(12_000L))
        assertTrue(w.expire(13_000L) is WatchResult.Lock)
    }

    @Test
    fun watchGraceOptionsFallBackToThreeSeconds() {
        assertEquals(3, LockRules.cleanWatchGrace(7))
        assertEquals(10, LockRules.cleanWatchGrace(10))
    }
}
