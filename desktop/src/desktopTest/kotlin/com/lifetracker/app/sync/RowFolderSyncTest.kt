package com.lifetracker.app.sync

import com.lifetracker.app.data.ActivityTypeEntity
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.RowLook
import com.lifetracker.app.data.RowMemory
import com.lifetracker.app.data.RowStore
import com.lifetracker.app.data.RowSync
import com.lifetracker.app.data.SyncTable
import com.lifetracker.app.data.WaterEntity
import com.lifetracker.app.data.WeightEntity
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class RowFolderSyncTest {
    private val root = Files.createTempDirectory("rows").toFile()
    private val shared = File(root, "shared").apply { mkdirs() }
    private var clock = 1_000_000L
    private val devices = ArrayList<Device>()

    private inner class Device(name: String, phone: Boolean) {
        val db = KairosDb.open(File(root, "$name.db"))
        private val folder = RowFolderSync(
            db, File(root, name),
            now = { LocalDateTime.of(2026, 12, 30, 12, 0).plusSeconds(clock / 1000) },
            millis = { clock },
            phone = phone,
        )

        suspend fun sync(): RowReport {
            clock += 1000
            return folder.sync(shared)
        }

        suspend fun log(title: String) = db.entryDao().insert(EntryEntity(0, "2026-12-30", 780, 810, "Food", title, ""))
        suspend fun entry(title: String) = db.entryDao().all().single { it.title == title }
        suspend fun titles() = db.entryDao().all().map { it.title }.sorted()
        suspend fun water() = db.foodDao().allWater().single().ml
    }

    private fun device(name: String, phone: Boolean = false) = Device(name, phone).also { devices += it }

    @AfterTest
    fun close() {
        devices.forEach { it.db.close() }
        root.deleteRecursively()
    }

    @Test
    fun anActivityMadeOnThePhoneReachesThePc() = runBlocking<Unit> {
        val phone = device("phone", phone = true)
        val pc = device("pc")
        pc.sync()
        phone.db.activityDao().upsert(ActivityTypeEntity("a1", "Gardening", 0xFF2E7D32L, 30, 0, false, 200))
        phone.sync()
        pc.sync()
        assertEquals(listOf("Gardening"), pc.db.activityDao().all().map { it.name })
        assertEquals(30, pc.db.activityDao().all().single().goalMinutes)

        phone.db.activityDao().upsert(ActivityTypeEntity("a1", "Garden", 0xFF2E7D32L, 45, 0, true, 200))
        phone.sync()
        pc.sync()
        assertEquals("Garden" to true, pc.db.activityDao().all().single().let { it.name to it.archived })
    }

    @Test
    fun whatEachSideHasReachesTheOtherOnceAndThePhoneWinsAtTheStart() = runBlocking<Unit> {
        val phone = device("phone", phone = true)
        val pc = device("pc")
        phone.log("Dal")
        phone.log("Tea")
        pc.log("Tea")
        pc.log("Code")
        phone.db.foodDao().upsertWater(listOf(WaterEntity("2026-12-30", 500)))
        pc.db.foodDao().upsertWater(listOf(WaterEntity("2026-12-30", 750)))

        repeat(3) {
            phone.sync()
            pc.sync()
        }

        assertEquals(listOf("Code", "Dal", "Tea"), phone.titles())
        assertEquals(listOf("Code", "Dal", "Tea"), pc.titles())
        assertEquals(500, phone.water())
        assertEquals(500, pc.water())
        assertFalse(phone.sync().wrote)
        assertFalse(pc.sync().wrote)
    }

    @Test
    fun editsAndDeletionsTravelBothWays() = runBlocking<Unit> {
        val phone = device("phone", phone = true)
        val pc = device("pc")
        phone.log("Dal")
        phone.db.foodExtrasDao().upsertWeights(listOf(WeightEntity("2026-12-30", 70.5)))
        phone.sync()
        pc.sync()
        val number = pc.entry("Dal").id

        val dal = phone.entry("Dal")
        phone.db.entryDao().update(dal.copy(title = "Dal and rice"))
        phone.sync()
        pc.sync()
        assertEquals(listOf("Dal and rice"), pc.titles())
        assertEquals(number, pc.entry("Dal and rice").id)

        pc.db.entryDao().deleteById(number)
        pc.db.foodExtrasDao().deleteWeight("2026-12-30")
        pc.sync()
        assertEquals(2, phone.sync().rows.removed)
        assertEquals(emptyList(), phone.titles())
        assertEquals(emptyList(), phone.db.foodExtrasDao().allWeights())

        pc.sync()
        phone.sync()
        assertEquals(emptyList(), pc.titles())
        assertEquals(emptyList(), phone.titles())
    }

    @Test
    fun theLaterChangeWins() = runBlocking<Unit> {
        val phone = device("phone", phone = true)
        val pc = device("pc")
        phone.db.foodDao().upsertWater(listOf(WaterEntity("2026-12-30", 250)))
        phone.sync()
        pc.sync()

        phone.db.foodDao().upsertWater(listOf(WaterEntity("2026-12-30", 500)))
        phone.sync()
        pc.db.foodDao().upsertWater(listOf(WaterEntity("2026-12-30", 900)))
        pc.sync()
        phone.sync()

        assertEquals(900, phone.water())
        assertEquals(900, pc.water())
    }

    @Test
    fun aFileThatIsNotOursChangesNothing() = runBlocking<Unit> {
        val pc = device("pc")
        pc.log("Dal")
        File(shared, "kairos-rows_2026-12-30_other.kairos").writeText("{}")
        val report = pc.sync()
        assertEquals(listOf("kairos-rows_2026-12-30_other.kairos"), report.unreadable)
        assertEquals(listOf("Dal"), pc.titles())
    }

    @Test
    fun afterARestoreAMissingRowIsNotTakenToBeDeleted() = runBlocking<Unit> {
        val phone = device("phone", phone = true)
        phone.log("Dal")
        phone.log("Tea")
        val store = object : RowStore {
            override suspend fun inTransaction(block: suspend () -> Unit) {
                block()
            }

            override suspend fun delete(table: SyncTable<*>, row: JSONObject) {
                error("Nothing is deleted here")
            }
        }
        val engine = RowSync(phone.db, store, phone = true, now = { clock })
        val memory = RowMemory("a")
        engine.run(memory, emptyList())

        phone.db.entryDao().deleteById(phone.entry("Tea").id)
        engine.look(memory, RowLook.RESTORE)

        val entries = JSONObject(engine.run(memory, emptyList(), again = true).text!!).getJSONObject("tables").getJSONArray("entries")
        assertEquals(1, entries.length())
        assertEquals("Dal", entries.getJSONObject(0).getJSONObject("r").getString("title"))
    }
}
