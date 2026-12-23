package com.lifetracker.app.desktop

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SingleInstanceTest {
    private fun withDir(body: (File) -> Unit) {
        val dir = Files.createTempDirectory("kairos-one").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    private fun claim(dir: File): SingleInstance = (SingleInstance.claim(dir) as SingleInstance.Claim.Mine).instance

    @Test
    fun theSecondCopyIsTurnedAway() = withDir { dir ->
        val first = claim(dir)
        try {
            assertIs<SingleInstance.Claim.Taken>(SingleInstance.claim(dir))
        } finally {
            first.release()
        }
    }

    @Test
    fun theClaimIsFreeAgainAfterTheFirstCopyEnds() = withDir { dir ->
        claim(dir).release()
        claim(dir).release()
    }

    @Test
    fun aRequestToShowTheWindowIsSeenOnce() = withDir { dir ->
        val first = claim(dir)
        try {
            assertFalse(first.takeShowRequest())
            SingleInstance.askToShow(dir)
            assertTrue(first.takeShowRequest())
            assertFalse(first.takeShowRequest())
        } finally {
            first.release()
        }
    }

    @Test
    fun theInstallersRequestToQuitIsSeenOnceAndAnOldOneIgnored() = withDir { dir ->
        File(dir, SingleInstance.QUIT).createNewFile()
        val first = claim(dir)
        try {
            assertFalse(first.takeQuitRequest())
            File(dir, SingleInstance.QUIT).createNewFile()
            assertTrue(first.takeQuitRequest())
            assertFalse(first.takeQuitRequest())
        } finally {
            first.release()
        }
    }

    @Test
    fun anOldRequestIsForgotten() = withDir { dir ->
        SingleInstance.askToShow(dir)
        val first = claim(dir)
        try { assertFalse(first.takeShowRequest()) } finally { first.release() }
    }

    @Test
    fun aFolderThatCannotBeUsedDoesNotStopTheApp() = withDir { dir ->
        val notAFolder = File(dir, "file").apply { writeText("x") }
        assertIs<SingleInstance.Claim.Unknown>(SingleInstance.claim(notAFolder))
    }
}
