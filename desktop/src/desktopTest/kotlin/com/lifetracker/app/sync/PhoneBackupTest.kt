package com.lifetracker.app.sync

import androidx.room.useWriterConnection
import com.lifetracker.app.data.ActivityTypeEntity
import com.lifetracker.app.data.BackupRows
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.WaterEntity
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

class PhoneBackupTest {
    private val root = Files.createTempDirectory("backup").toFile()
    private val db: KairosDatabase = KairosDb.open(File(root, "pc.db"))
    private val backup = PhoneBackup(db, File(root, "app"), now = { LocalDateTime.of(2026, 12, 29, 12, 0) })
    private var files = 0

    @AfterTest
    fun close() {
        db.close()
        root.deleteRecursively()
    }

    private fun lunch(id: Long, title: String) = EntryEntity(id, "2026-12-29", 780, 810, "Food", title, "")

    /** A phone backup holding these, plus something the PC knows nothing about. */
    private fun file(day: Int, entries: List<EntryEntity>, water: Int, version: Int = BackupRows.FORMAT_VERSION): File {
        val o = JSONObject().put("app", "life-tracker").put("version", version).put("exportedAt", "2026-12-%02dT10:00".format(day))
            .put("entries", JSONArray(entries.map(BackupRows::entryJson)))
            .put("water", JSONArray(listOf(BackupRows.waterJson(WaterEntity("2026-12-29", water)))))
            .put("places", JSONArray(listOf(JSONObject().put("name", "Home"))))
        return File(root, "phone-${files++}.json").apply { writeText(o.toString()) }
    }

    private suspend fun titles() = db.entryDao().all().map { it.title }.sorted()

    @Test
    fun openingAgainAddsNothingAndKeepsWhatWasChangedOnEitherSide() = runBlocking<Unit> {
        db.entryDao().insert(lunch(0, "Written on the PC"))
        val first = file(20, listOf(lunch(1, "Dal"), lunch(2, "Tea")), water = 500)
        assertEquals(3, backup.open(first).added)
        assertEquals(0, backup.open(first).added)
        assertEquals(listOf("Dal", "Tea", "Written on the PC"), titles())

        // The PC adds water and deletes the tea; the phone then changes the dal and logs a meal.
        db.foodDao().upsertWater(listOf(WaterEntity("2026-12-29", 900)))
        db.entryDao().deleteAll()
        db.entryDao().insertAll(listOf(lunch(0, "Dal"), lunch(0, "Written on the PC")))
        val second = file(21, listOf(lunch(1, "Dal and rice"), lunch(2, "Tea"), lunch(3, "Roti")), water = 500)
        backup.open(second)
        assertEquals(listOf("Dal and rice", "Roti", "Written on the PC"), titles())
        assertEquals(900, db.foodDao().allWater().single().ml)

        // An older file removes and changes nothing; it only puts back what is missing.
        val again = backup.open(first)
        assertEquals(true, again.older)
        assertEquals(0, again.removed)
        assertEquals(listOf("Dal", "Dal and rice", "Roti", "Written on the PC"), titles())
        assertEquals(900, db.foodDao().allWater().single().ml)
    }

    @Test
    fun aSavedBackupNeverDropsThePhonesActivities() = runBlocking<Unit> {
        val mine = ActivityTypeEntity("a1", "Gardening", 0xFF2E7D32L, 30, 0, false, 200)
        val first = file(20, listOf(lunch(1, "Dal")), water = 500)
        first.writeText(JSONObject(first.readText()).put("activityTypes", JSONArray(listOf(BackupRows.activityJson(mine)))).toString())
        backup.open(first)
        assertEquals(listOf("Gardening"), db.activityDao().all().map { it.name })
        // A PC database from before activities were kept here has none.
        db.useWriterConnection { connection -> connection.usePrepared("DELETE FROM activity_types") { it.step() } }
        val saved = JSONObject(backup.save(root).readText())
        assertEquals("Gardening", saved.getJSONArray("activityTypes").getJSONObject(0).getString("name"))
    }

    @Test
    fun anOpenScreenSeesAnEntryThePhoneRemoved() = runBlocking<Unit> {
        backup.open(file(20, listOf(lunch(1, "Dal"), lunch(2, "Tea")), water = 500))
        val shown = MutableStateFlow(-1)
        val watching = launch { db.entryDao().forDate("2026-12-29").collect { shown.value = it.size } }
        withTimeout(5_000) { shown.first { it == 2 } }
        backup.open(file(21, listOf(lunch(1, "Dal")), water = 500))
        withTimeout(5_000) { shown.first { it == 1 } }
        watching.cancel()
    }

    @Test
    fun theSavedBackupKeepsWhatThePcDoesNotHoldAndThePhonesNumbers() = runBlocking<Unit> {
        backup.open(file(20, listOf(lunch(7, "Dal")), water = 500))
        db.entryDao().insert(lunch(0, "Written on the PC"))
        val saved = JSONObject(backup.save(root).readText())
        assertEquals("Home", saved.getJSONArray("places").getJSONObject(0).getString("name"))
        val rows = (0 until saved.getJSONArray("entries").length()).map { saved.getJSONArray("entries").getJSONObject(it) }
        assertEquals(mapOf("Dal" to 7L, "Written on the PC" to 8L), rows.associate { it.getString("title") to it.getLong("id") })
        assertEquals(500, saved.getJSONArray("water").getJSONObject(0).getInt("ml"))
    }

    @Test
    fun anOtherFileOrANewerVersionChangesNothingAndAnOldOneCannotBeSavedFrom() = runBlocking<Unit> {
        val other = File(root, "other.json").apply { writeText("{}") }
        assertFailsWith<IllegalArgumentException> { backup.open(other) }
        assertFailsWith<IllegalArgumentException> { backup.open(file(20, emptyList(), 0, BackupRows.FORMAT_VERSION + 1)) }
        backup.open(file(20, listOf(lunch(1, "Dal")), water = 1, version = 30))
        assertNull(backup.baseDate())
        assertFailsWith<IllegalArgumentException> { backup.save(root) }
    }
}
