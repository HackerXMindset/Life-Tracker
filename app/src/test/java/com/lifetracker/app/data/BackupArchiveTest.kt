package com.lifetracker.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveTest {
    private val record = HcRecordEntity("r1", "HeartRateRecord", 1_000L, 2_000L, "com.huawei.health", 3_000L, byteArrayOf(31, -117, 8, 0, 5, 127, -128))
    private val route = HcRouteEntity("w1", 42, byteArrayOf(1, 2, 3, 4), 9_000L)

    @Test
    fun healthRecordsAndRoutesSurviveTheRoundTrip() {
        val back = BackupCodec.decode(BackupCodec.encode(BackupData(BackupCodec.FORMAT_VERSION, "x", emptyList(), hcRecords = listOf(record), hcRoutes = listOf(route))))
        assertEquals(1, back.hcRecords.size)
        val r = back.hcRecords.single()
        assertEquals(listOf(record.id, record.type, record.startMs, record.endMs, record.source, record.modifiedMs), listOf(r.id, r.type, r.startMs, r.endMs, r.source, r.modifiedMs))
        assertArrayEquals(record.data, r.data)
        val w = back.hcRoutes.single()
        assertEquals(listOf("w1", 42, 9_000L), listOf(w.sessionId, w.points, w.savedMs))
        assertArrayEquals(route.data, w.data)
    }

    @Test
    fun aBackupWithOnlyArchiveDataIsNotEmpty() {
        assertFalse(BackupData(BackupCodec.FORMAT_VERSION, "x", emptyList(), hcRecords = listOf(record)).isEmpty)
        assertTrue(BackupData(BackupCodec.FORMAT_VERSION, "x", emptyList()).isEmpty)
    }

    @Test
    fun olderBackupsHaveNoArchive() {
        val back = BackupCodec.decode("""{"app":"life-tracker","version":41,"entries":[]}""")
        assertTrue(back.hcRecords.isEmpty() && back.hcRoutes.isEmpty())
    }

    @Test
    fun summaryCountsTheArchive() {
        val lines = BackupSummary.lines(BackupData(BackupCodec.FORMAT_VERSION, "x", emptyList(), hcRecords = listOf(record), hcRoutes = listOf(route)))
        assertTrue(lines.any { it.label == "Health Connect records" && it.count == 1 })
        assertTrue(lines.any { it.label == "Workout routes" && it.count == 1 })
    }
}
