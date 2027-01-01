package com.lifetracker.app.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateWatchTest {
    @Test
    fun aNewVersionIsAnnouncedOnce() {
        val newer = UpdateCheck.Result.Newer("0.1.9")
        assertEquals("0.1.9", UpdateWatch.toAnnounce(newer, ""))
        assertNull(UpdateWatch.toAnnounce(newer, "0.1.9"))
        assertNull(UpdateWatch.toAnnounce(UpdateCheck.Result.UpToDate, ""))
        assertNull(UpdateWatch.toAnnounce(UpdateCheck.Result.Failed("offline"), ""))
    }
}
