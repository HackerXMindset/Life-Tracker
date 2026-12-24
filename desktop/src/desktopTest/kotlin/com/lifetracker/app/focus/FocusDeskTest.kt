package com.lifetracker.app.focus

import com.lifetracker.app.data.PhaseEnd
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FocusDeskTest {
    private var now = 1_700_000_000_000L
    private val start = now
    private var ids = 0

    private fun minutes(n: Long) = n * 60_000

    private fun withDir(body: (File) -> Unit) {
        val dir = Files.createTempDirectory("kairos-focus").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    private fun desk(dir: File) = FocusDesk(FocusStore(dir), { now }) { "id${++ids}" }

    @Test
    fun aCountdownEndsByItselfAndIsKeptWithoutItsPause() = withDir { dir ->
        val desk = desk(dir)
        desk.start(" Physics ", 25, 0)
        now += minutes(10)
        desk.pause()
        now += minutes(5)
        desk.resume()
        now += minutes(14)
        assertEquals(PhaseEnd.Alert.None, desk.tick())
        now += minutes(3)
        assertEquals(PhaseEnd.Alert.CountdownDone, desk.tick())

        val kept = desk.state.value.kept.single()
        assertNull(desk.state.value.running)
        assertEquals("Physics", kept.session.label)
        assertEquals(25 * 60, kept.session.seconds)
        assertTrue(kept.session.completed)
        // It ended at the 30th minute, even though nobody looked until the 32nd.
        assertEquals(listOf(Span(start, start + minutes(10)), Span(start + minutes(15), start + minutes(30))), kept.spans)
    }

    @Test
    fun theRunningTimerAndTheHistorySurviveARestart() = withDir { dir ->
        desk(dir).start("Essay", 50, 0)
        now += minutes(20)
        val again = desk(dir)
        assertEquals("Essay", assertNotNull(again.state.value.running).state.label)
        again.end()
        val kept = desk(dir).state.value.kept.single()
        assertEquals(20 * 60, kept.session.seconds)
        assertEquals(false, kept.session.completed)
        assertEquals(listOf(Span(start, start + minutes(20))), kept.spans)
    }

    @Test
    fun aPomodoroKeepsEachRoundAndWaitsAfterTheBreak() = withDir { dir ->
        val desk = desk(dir)
        desk.start("", 25, 5)
        now += minutes(25)
        assertEquals(PhaseEnd.Alert.BreakStarts, desk.tick())
        assertEquals(true, desk.state.value.running?.state?.isBreak)
        now += minutes(5)
        assertEquals(PhaseEnd.Alert.BreakOver, desk.tick())
        assertEquals(true, desk.state.value.running?.state?.awaiting)
        now += minutes(2)
        desk.advance()
        assertEquals(2, desk.state.value.running?.state?.round)
        now += minutes(1)
        desk.end()
        assertEquals(listOf(60, 25 * 60), desk.state.value.kept.map { it.session.seconds })
    }

    @Test
    fun aSessionUnderHalfAMinuteIsNotKept() = withDir { dir ->
        val desk = desk(dir)
        desk.start("", 0, 0)
        now += 10_000
        desk.end()
        assertTrue(desk.state.value.kept.isEmpty())
        assertNotNull(desk.state.value.message)
    }

    @Test
    fun deletingDaysForgetsTheirSessions() = withDir { dir ->
        val desk = desk(dir)
        desk.start("", 25, 0)
        now += minutes(3)
        desk.end()
        assertEquals(0, desk.erase(0L..1L))
        assertEquals(1, desk.erase(start..now))
        assertTrue(desk(dir).state.value.kept.isEmpty())
    }

    @Test
    fun anUnreadableHistoryIsSetAsideNotWrittenOver() = withDir { dir ->
        File(dir, "focus_sessions.json").writeText("not json")
        assertTrue(FocusStore(dir).loadKept().isEmpty())
        assertEquals("not json", File(dir, "focus_sessions.json.bad").readText())
    }
}
