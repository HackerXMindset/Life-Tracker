package com.lifetracker.app.update

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class UpdateCheckTest {
    private fun release(body: String) = JSONObject().put("body", body).toString()

    @Test
    fun theVersionIsReadFromTheReleaseText() {
        assertEquals("0.1.43", UpdateCheck.latestIn(release("Built from commit 5a2f978 (run 43), version 0.1.43.\n\n## Install")))
        assertNull(UpdateCheck.latestIn(release("No number here")))
        assertNull(UpdateCheck.latestIn("not json"))
    }

    @Test
    fun versionsCompareNumberByNumber() {
        assertEquals(true, UpdateCheck.isNewer("0.1.100", "0.1.99"))
        assertEquals(false, UpdateCheck.isNewer("0.1.43", "0.1.43"))
        assertEquals(false, UpdateCheck.isNewer("0.1.9", "0.1.10"))
        assertEquals(true, UpdateCheck.isNewer("0.2", "0.1.500"))
        assertNull(UpdateCheck.isNewer("0.1.1", "dev"))
    }

    @Test
    fun theAnswersCoverEveryCase() {
        val page = { release("version 0.1.43.") }
        assertEquals(UpdateCheck.Result.Newer("0.1.43"), UpdateCheck.check("0.1.40", page))
        assertEquals(UpdateCheck.Result.UpToDate, UpdateCheck.check("0.1.43", page))
        assertEquals(UpdateCheck.Result.UpToDate, UpdateCheck.check("0.1.44", page))
        assertEquals(UpdateCheck.Result.NoOwnVersion("0.1.43"), UpdateCheck.check("dev", page))
        assertEquals(UpdateCheck.Result.Failed("no network"), UpdateCheck.check("0.1.1") { throw java.io.IOException("no network") })
        assertTrue(UpdateCheck.check("0.1.1") { release("") } is UpdateCheck.Result.Failed)
    }

    /** The check reads the version out of the release text the build writes, so that line must stay. */
    @Test
    fun theBuildStillWritesTheVersionLine() {
        val workflow = File("../.github/workflows/desktop.yml").readText()
        assertTrue("version 0.1.\${{ github.run_number }}" in workflow)
    }
}
