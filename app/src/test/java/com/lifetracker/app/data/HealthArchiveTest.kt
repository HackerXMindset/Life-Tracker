package com.lifetracker.app.data

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthArchiveTest {
    class Sample(val bpm: Long, val time: Instant, val offset: ZoneOffset?, val length: Duration, val tags: List<String>, val ok: Boolean) {
        fun getBpm2(): Long = bpm * 2
        fun getSecret(): String = throw IllegalStateException("skipped")
        fun getMetadata(): String = "not kept"
    }

    @Test
    fun recordBecomesPlainJson() {
        val json = HcJson.toJson(Sample(64, Instant.parse("2026-12-16T05:00:00Z"), ZoneOffset.ofHoursMinutes(5, 30), Duration.ofMinutes(2), listOf("a", "b"), true)) as JSONObject
        assertEquals(64L, json.getLong("bpm"))
        assertEquals(128L, json.getLong("bpm2"))
        assertEquals("2026-12-16T05:00:00Z", json.getString("time"))
        assertEquals(19800, json.getInt("offset"))
        assertEquals(120L, json.getLong("length"))
        assertEquals(2, (json.get("tags") as JSONArray).length())
        assertTrue(json.getBoolean("ok"))
        assertTrue(!json.has("secret"))
        assertTrue(!json.has("metadata"))
        assertTrue(!json.has("class"))
    }

    @Test
    fun missingValueIsNull() {
        val json = HcJson.toJson(Sample(1, Instant.EPOCH, null, Duration.ZERO, emptyList(), false)) as JSONObject
        assertTrue(json.isNull("offset"))
    }

    @Test
    fun gzipRoundTrips() {
        val text = (1..2000).joinToString(",") { """{"t":$it,"bpm":${60 + it % 40}}""" }
        val packed = HcJson.gzip(text)
        assertTrue(packed.size < text.length / 3)
        assertEquals(text, HcJson.gunzip(packed))
    }

    @Test
    fun labelsReadWell() {
        assertEquals("Heart rate", HealthArchive.label("HeartRateRecord"))
        assertEquals("Oxygen saturation", HealthArchive.label("OxygenSaturationRecord"))
        assertEquals("Steps", HealthArchive.label("StepsRecord"))
        assertEquals("Heart rate variability rmssd", HealthArchive.label("HeartRateVariabilityRmssdRecord"))
    }

    @Test
    fun typeListHasNoDuplicates() {
        assertEquals(HealthArchive.TYPES.size, HealthArchive.TYPES.toSet().size)
        assertTrue("ExerciseSessionRecord" in HealthArchive.TYPES)
    }
}
