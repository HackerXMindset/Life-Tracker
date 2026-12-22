package com.lifetracker.app.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionBuilderTest {
    private val sec = 1_000L
    private val min = 60_000L

    private fun at(program: String?, title: String? = null, idleMs: Long = 0, locked: Boolean = false) =
        Reading(program, title, idleMs, locked)

    /** Feeds a program every 2 seconds from [from] up to but not including [to], collecting finished blocks. */
    private fun SessionBuilder.run(from: Long, to: Long, reading: Reading): List<Block> {
        val out = ArrayList<Block>()
        var t = from
        while (t < to) { out += add(t, reading); t += 2 * sec }
        return out
    }

    @Test
    fun oneProgramForAWhileIsOneBlock() {
        val b = SessionBuilder()
        assertTrue(b.run(0, 60 * sec, at("Code.exe", "main.kt")).isEmpty())
        val done = b.flush(60 * sec)
        assertEquals(1, done.size)
        assertEquals("Code.exe", done[0].process)
        assertEquals(0L, done[0].startMs)
        assertEquals(58 * sec + 2 * sec, done[0].endMs)
        assertEquals("main.kt", done[0].title)
    }

    @Test
    fun aLongSwitchSplitsTheBlockWhereYouSwitched() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 60 * sec, at("Code.exe"))
        out += b.run(60 * sec, 120 * sec, at("brave.exe"))
        out += b.flush(120 * sec)
        assertEquals(listOf("Code.exe", "brave.exe"), out.map { it.process })
        assertEquals(60 * sec, out[0].endMs)
        assertEquals(60 * sec, out[1].startMs)
    }

    @Test
    fun aQuickLookAtAnotherWindowIsIgnored() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 60 * sec, at("Code.exe"))
        out += b.run(60 * sec, 66 * sec, at("Slack.exe")) // 6 seconds, under the 10 second limit
        out += b.run(66 * sec, 120 * sec, at("Code.exe"))
        out += b.flush(120 * sec)
        assertEquals(1, out.size)
        assertEquals("Code.exe", out[0].process)
        assertEquals(0L, out[0].startMs)
    }

    @Test
    fun theLimitForASwitchIsTenSeconds() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 60 * sec, at("Code.exe"))
        out += b.run(60 * sec, 72 * sec, at("Slack.exe")) // readings at 60..70: ten seconds
        out += b.run(72 * sec, 90 * sec, at("Code.exe"))
        out += b.flush(90 * sec)
        assertEquals(listOf("Code.exe", "Slack.exe", "Code.exe"), out.map { it.process })
        assertEquals(60 * sec, out[1].startMs)
        assertEquals(72 * sec, out[1].endMs)
    }

    @Test
    fun programNamesCompareWithoutCase() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 30 * sec, at("Brave.exe"))
        out += b.run(30 * sec, 60 * sec, at("brave.exe"))
        out += b.flush(60 * sec)
        assertEquals(1, out.size)
    }

    @Test
    fun goingIdleEndsTheBlockWhenTheLimitWasCrossed() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        // Typing until 60 s; then nothing. The reading at 60+180 = 240 s sees 180 s idle.
        out += b.run(0, 60 * sec, at("Code.exe", idleMs = 0))
        var t = 60 * sec
        while (t <= 300 * sec) { out += b.add(t, at("Code.exe", idleMs = t - 58 * sec)); t += 2 * sec }
        out += b.flush(300 * sec)
        assertEquals(1, out.size)
        // Last input at 58 s, plus the 3 minute limit.
        assertEquals(58 * sec + 3 * min, out[0].endMs)
    }

    @Test
    fun comingBackFromIdleStartsANewBlock() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 60 * sec, at("Code.exe"))
        // Last input at 58 s; readings carry on every 2 s while the user is away, and the limit is crossed at 58 + 180 = 238 s.
        var t = 60 * sec
        while (t <= 300 * sec) { out += b.add(t, at("Code.exe", idleMs = t - 58 * sec)); t += 2 * sec }
        out += b.add(500 * sec, at("Code.exe", idleMs = 0))
        out += b.flush(510 * sec)
        assertEquals(2, out.size)
        assertEquals(238 * sec, out[0].endMs)
        assertEquals(500 * sec, out[1].startMs)
    }

    @Test
    fun watchingIsNotIdle() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        var t = 0L
        while (t < 20 * min) { out += b.add(t, Reading("brave.exe", null, t, false, watching = true)); t += 2 * sec }
        assertTrue(out.isEmpty())
        assertEquals(20 * min, b.flush(20 * min).single().endMs)
    }

    @Test
    fun whenTheVideoEndsTheWatchedTimeIsKept() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        var t = 0L
        while (t < 20 * min) { out += b.add(t, Reading("brave.exe", null, t, false, watching = true)); t += 2 * sec }
        // The sound stops; still no input for the whole 20 minutes.
        out += b.add(t, at("brave.exe", idleMs = t))
        assertEquals(20 * min - 2 * sec, out.single().endMs)
        assertEquals(0L, out.single().startMs)
    }

    @Test
    fun aLockedScreenEndsAWatchedBlockToo() {
        val b = SessionBuilder()
        b.add(0, Reading("brave.exe", null, 0, false, watching = true))
        val out = b.add(10 * sec, Reading("LockApp.exe", null, 10 * sec, true, watching = true))
        assertEquals(10 * sec, out.single().endMs)
    }

    @Test
    fun aLockedScreenEndsTheBlockAtOnce() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 40 * sec, at("Code.exe"))
        out += b.add(40 * sec, at("LockApp.exe", locked = true))
        assertEquals(1, out.size)
        assertEquals(40 * sec, out[0].endMs)
        assertTrue(b.run(42 * sec, 100 * sec, at("LockApp.exe", locked = true)).isEmpty())
        assertNull(b.peek(100 * sec))
    }

    @Test
    fun noWindowInFrontIsNotCounted() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 20 * sec, at("Code.exe"))
        out += b.run(20 * sec, 40 * sec, at(null))
        assertEquals(1, out.size)
        assertEquals(20 * sec, out[0].endMs)
    }

    @Test
    fun aGapInTheReadingsMeansTheComputerSlept() {
        val b = SessionBuilder()
        val out = ArrayList<Block>()
        out += b.run(0, 20 * sec, at("Code.exe")) // last reading at 18 s
        // Woke an hour later, and the user was typing at once.
        out += b.add(3600 * sec, at("Code.exe"))
        out += b.flush(3620 * sec)
        assertEquals(2, out.size)
        assertEquals(20 * sec, out[0].endMs) // last reading plus one interval, not an hour of "use"
        assertEquals(3600 * sec, out[1].startMs)
    }

    @Test
    fun ignoredProgramsLeaveNoTrace() {
        val b = SessionBuilder(ignore = IgnoreList(listOf("KeePass", "1Password.exe")))
        val out = ArrayList<Block>()
        out += b.run(0, 20 * sec, at("Code.exe"))
        out += b.run(20 * sec, 60 * sec, at("KeePass.exe"))
        out += b.run(60 * sec, 80 * sec, at("Code.exe"))
        out += b.flush(80 * sec)
        assertEquals(listOf("Code.exe", "Code.exe"), out.map { it.process })
        assertEquals(20 * sec, out[0].endMs)
        assertEquals(60 * sec, out[1].startMs)
    }

    @Test
    fun titlesCanBeSwitchedOff() {
        val b = SessionBuilder(SessionBuilder.Config(recordTitles = false))
        b.run(0, 20 * sec, at("Code.exe", "secret plans.txt"))
        val out = b.flush(20 * sec)
        assertNull(out.single().title)
    }

    @Test
    fun aBlockKeepsTheTitleItStartedWith() {
        val b = SessionBuilder()
        b.add(0, at("Code.exe", "a.kt"))
        b.add(2 * sec, at("Code.exe", "b.kt"))
        b.add(4 * sec, at("Code.exe", "c.kt"))
        assertEquals("a.kt", b.flush(6 * sec).single().title)
    }

    @Test
    fun blocksUnderASecondAreDropped() {
        val b = SessionBuilder(SessionBuilder.Config(minBlockMs = 5 * sec))
        b.add(0, at("Code.exe"))
        assertTrue(b.flush(2 * sec).isEmpty())
    }

    @Test
    fun peekShowsTheOpenBlockWithoutEndingIt() {
        val b = SessionBuilder()
        b.run(0, 20 * sec, at("Code.exe"))
        val now = b.peek(30 * sec)!!
        assertEquals(30 * sec, now.endMs)
        assertEquals(1, b.flush(30 * sec).size)
    }

    @Test
    fun theIgnoreListIgnoresCaseAndExe() {
        val ignore = IgnoreList(listOf(" KeePass.EXE ", "", "Signal"))
        assertTrue(ignore.matches("keepass.exe"))
        assertTrue(ignore.matches("Signal.exe"))
        assertTrue(!ignore.matches("Code.exe"))
        assertTrue(!ignore.matches(null))
        assertTrue(IgnoreList(listOf("", "  ")).isEmpty)
    }
}
