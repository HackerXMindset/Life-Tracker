package com.lifetracker.app.browser

import com.lifetracker.app.data.ActivityDatabase
import com.lifetracker.app.data.ActivityDb
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class BrowserLinkTest {
    private class Rig {
        val dir: File = Files.createTempDirectory("kairos-link").toFile()
        val db: ActivityDatabase = ActivityDb.open(File(dir, "a.db"))
        var now = 1_700_000_000_000L
        val link = BrowserLink(db.activityDao(), File(dir, "pairing.txt"), port = 0, clock = { now }, gapMs = 75_000, checkpointMs = 30_000)
        suspend fun saved() = db.activityDao().visitsBetween(0, Long.MAX_VALUE)
        fun beat(secondsFromNow: Long, site: String, title: String? = "T", url: String? = "https://$site/p") =
            Heartbeat(now + secondsFromNow * 1000, site, false, false, url, title)
        fun close() { db.close(); dir.deleteRecursively() }
    }

    private fun rig(body: suspend Rig.() -> Unit) {
        val r = Rig()
        try { runBlocking { r.body() } } finally { r.close() }
    }

    @Test
    fun aSwitchOfSiteSavesTheFirstVisit() = rig {
        link.handle(beat(0, "a.com")); link.handle(beat(20, "a.com")); link.handle(beat(40, "b.com"))
        val rows = saved()
        assertEquals(1, rows.size)
        assertEquals("a.com", rows[0].site)
        assertEquals(40_000L, rows[0].endMs - rows[0].startMs)
        assertEquals("T", rows[0].title)
        assertEquals("b.com", link.state.value.currentSite)
    }

    @Test
    fun soundIsBelievedOnlyWhileBeatsKeepComing() = rig {
        assertFalse(link.isPlaying())
        link.handle(beat(0, "a.com").copy(audible = true))
        assertTrue(link.isPlaying())
        now += 80_000
        assertFalse(link.isPlaying())
        link.handle(beat(0, "a.com").copy(audible = true))
        link.handle(beat(10, "a.com"))
        assertFalse(link.isPlaying())
        link.handle(beat(20, "a.com").copy(audible = true))
        link.apply(BrowserLink.Settings(paused = true))
        assertFalse(link.isPlaying())
    }

    @Test
    fun stopSavesTheOpenVisit() = rig {
        link.handle(beat(0, "a.com")); link.handle(beat(20, "a.com"))
        assertTrue(saved().isEmpty())
        link.stop()
        assertEquals(20_000L, saved().single().let { it.endMs - it.startMs })
    }

    @Test
    fun silenceEndsAVisitAtItsLastBeat() = rig {
        link.handle(beat(0, "a.com")); link.handle(beat(20, "a.com"))
        now += 60_000
        link.watch()
        assertTrue(saved().isEmpty()) // 40 s of quiet so far: still on
        now += 60_000
        link.watch()
        assertEquals(20_000L, saved().single().let { it.endMs - it.startMs })
        assertNull(link.state.value.currentSite)
    }

    @Test
    fun aLongVisitIsSavedWhileItGoesOnWithoutDuplicates() = rig {
        for (s in 0..120 step 15) link.handle(beat(s.toLong(), "a.com"))
        val during = saved()
        assertEquals(1, during.size)
        link.handle(beat(135, "a.com"))
        link.stop()
        val after = saved()
        assertEquals(1, after.size)
        assertEquals(during[0].id, after[0].id)
        assertTrue(after[0].endMs > during[0].endMs)
    }

    @Test
    fun pausedDropsBeatsAndEndsTheOpenVisit() = rig {
        link.handle(beat(0, "a.com")); link.handle(beat(20, "a.com"))
        link.apply(BrowserLink.Settings(paused = true))
        assertEquals(1, saved().size)
        link.handle(beat(40, "b.com"))
        link.stop()
        assertEquals(1, saved().size)
    }

    @Test
    fun withTitlesOffNeitherTitleNorAddressIsKept() = rig {
        link.apply(BrowserLink.Settings(recordTitles = false))
        link.handle(beat(0, "a.com")); link.handle(beat(20, "b.com"))
        val v = saved().single()
        assertNull(v.title)
        assertNull(v.page)
        assertEquals("a.com", v.site)
    }

    @Test
    fun turningTitlesOffEndsTheExistingVisitBeforeMetadataIsDisabled() = rig {
        link.handle(beat(0, "a.com")); link.handle(beat(20, "a.com"))
        link.apply(BrowserLink.Settings(recordTitles = false))
        link.handle(beat(40, "a.com")); link.handle(beat(60, "a.com"))
        link.stop()

        val rows = saved()
        assertEquals(2, rows.size)
        assertEquals("T", rows[0].title)
        assertEquals("https://a.com/p", rows[0].page)
        assertNull(rows[1].title)
        assertNull(rows[1].page)
    }

    @Test
    fun endToEndOverRealHttp() = rig {
        link.start()
        try {
            val st = link.state.value
            assertTrue(st.listening)
            assertTrue(PairingCode.isValid(st.code))
            val client = HttpClient.newHttpClient()
            fun post(site: String, ts: Long): Int = client.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:${st.port}/v1/heartbeat"))
                    .header("Authorization", "Bearer ${st.code}")
                    .POST(HttpRequest.BodyPublishers.ofString("""{"v":1,"ts":$ts,"site":"$site","audible":true}"""))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            ).statusCode()
            assertEquals(204, post("a.com", now))
            assertEquals(204, post("a.com", now + 15_000))
            assertEquals(204, post("b.com", now + 30_000))
        } finally {
            link.stop()
        }
        val rows = saved()
        assertEquals(1, rows.size)
        assertEquals("a.com", rows[0].site)
        assertFalse(link.state.value.listening)
    }

    @Test
    fun aNewCodeLocksOutTheOldOne() = rig {
        link.start()
        try {
            val old = link.state.value
            link.renewCode()
            val new = link.state.value
            assertNotEquals(old.code, new.code)
            assertTrue(new.listening)
            assertEquals(new.code, File(dir, "pairing.txt").readText().trim())
            val client = HttpClient.newHttpClient()
            fun ping(code: String) = client.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:${new.port}/v1/ping")).header("Authorization", "Bearer $code").build(),
                HttpResponse.BodyHandlers.ofString(),
            ).statusCode()
            assertEquals(401, ping(old.code))
            assertEquals(200, ping(new.code))
        } finally {
            link.stop()
        }
    }

    @Test
    fun theCodeSurvivesARestart() = rig {
        link.start()
        val first = link.state.value.code
        link.stop()
        val again = BrowserLink(db.activityDao(), File(dir, "pairing.txt"), port = 0)
        again.start()
        try { assertEquals(first, again.state.value.code) } finally { again.stop() }
        assertNotNull(first)
    }
}
