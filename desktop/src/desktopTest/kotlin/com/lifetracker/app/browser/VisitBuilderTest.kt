package com.lifetracker.app.browser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisitBuilderTest {
    private fun beat(t: Long, site: String, audible: Boolean = false, priv: Boolean = false) =
        Heartbeat(ts = t * 1000, site = site, audible = audible, isPrivate = priv, url = null, title = null)

    @Test
    fun nothingEndsUntilSomethingChanges() {
        val b = VisitBuilder()
        assertTrue(b.add(beat(0, "a.com")).isEmpty())
        assertTrue(b.add(beat(30, "a.com")).isEmpty())
        assertEquals("a.com", b.peek()?.site)
    }

    @Test
    fun aSwitchEndsTheVisitAtTheMomentOfTheNewBeat() {
        val b = VisitBuilder()
        b.add(beat(0, "a.com")); b.add(beat(30, "a.com"))
        val done = b.add(beat(50, "b.com"))
        assertEquals(1, done.size)
        assertEquals(0L, done[0].startMs)
        assertEquals(50_000L, done[0].endMs)
        assertEquals("a.com", done[0].site)
        assertEquals("b.com", b.peek()?.site)
    }

    @Test
    fun silenceEndsTheVisitAtTheLastBeat() {
        val b = VisitBuilder()
        b.add(beat(0, "a.com")); b.add(beat(30, "a.com"))
        val done = b.add(beat(1000, "a.com"))
        assertEquals(1, done.size)
        assertEquals(30_000L, done[0].endMs)
        assertEquals(1_000_000L, b.peek()?.startMs)
    }

    @Test
    fun flushEndsAtTheLastBeat() {
        val b = VisitBuilder()
        b.add(beat(10, "a.com")); b.add(beat(40, "a.com"))
        val done = b.flush()
        assertEquals(30_000L, done[0].durationMs)
        assertNull(b.peek())
        assertTrue(b.flush().isEmpty())
    }

    @Test
    fun aVisitUnderTheMinimumIsDropped() {
        val b = VisitBuilder(VisitBuilder.Config(minVisitMs = 5_000))
        b.add(beat(0, "a.com"))
        assertTrue(b.add(beat(3, "b.com")).isEmpty())
    }

    @Test
    fun aLoneBeatMakesNoVisit() {
        val b = VisitBuilder()
        b.add(beat(0, "a.com"))
        assertTrue(b.flush().isEmpty())
    }

    @Test
    fun privateAndNormalAreSeparateVisitsEvenOnTheSameSite() {
        val b = VisitBuilder()
        b.add(beat(0, "a.com")); b.add(beat(20, "a.com"))
        val done = b.add(beat(40, "a.com", priv = true))
        assertEquals(1, done.size)
        assertEquals(false, done[0].isPrivate)
        assertEquals(true, b.peek()?.isPrivate)
    }

    @Test
    fun soundTimeCountsBetweenAudibleBeats() {
        val b = VisitBuilder()
        b.add(beat(0, "a.com", audible = true))
        b.add(beat(30, "a.com", audible = true))
        b.add(beat(60, "a.com", audible = false))
        val done = b.add(beat(80, "b.com"))
        assertEquals(60_000L, done[0].audibleMs)
    }

    @Test
    fun aBeatThatArrivesLateIsIgnored() {
        val b = VisitBuilder()
        b.add(beat(30, "a.com"))
        assertTrue(b.add(beat(10, "b.com")).isEmpty())
        assertEquals("a.com", b.peek()?.site)
    }
}
