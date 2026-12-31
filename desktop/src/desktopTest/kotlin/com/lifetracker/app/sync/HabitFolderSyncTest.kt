package com.lifetracker.app.sync

import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.KairosDatabase
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class HabitFolderSyncTest {
    private val root = Files.createTempDirectory("sync").toFile()
    private val shared = File(root, "shared").apply { mkdirs() }
    private val today = LocalDate.of(2026, 12, 29)
    private var time = LocalDateTime.of(2026, 12, 29, 10, 0)
    private var millis = 1_000_000_000_000L
    private val open = ArrayList<KairosDatabase>()

    private inner class Device(name: String) {
        val db = KairosDb.open(File(root, "$name.db")).also { open += it }
        val sync = HabitFolderSync(db.habitDao(), db.planDao(), SyncMemory(File(root, "$name.json")), { time }, { millis })

        suspend fun look(): SyncReport {
            millis += 1000
            time = time.plusSeconds(1)
            return sync.sync(shared)
        }

        suspend fun add(id: String, name: String) =
            db.habitDao().upsertHabit(HabitEditor.build(HabitForm(name = name), null, id, 0, today, time))

        suspend fun rename(id: String, name: String) {
            val old = db.habitDao().habit(id)!!
            db.habitDao().upsertHabit(HabitEditor.build(HabitEditor.formFrom(old).copy(name = name), old, id, old.sortOrder, today, time))
        }

        suspend fun tick(id: String, count: Double = 1.0) =
            db.habitDao().upsertCompletion(CompletionEntity(id, today.toString(), count, null, "", ""))

        suspend fun name(id: String) = db.habitDao().habit(id)?.name
    }

    @AfterTest
    fun close() {
        open.forEach { it.close() }
        root.deleteRecursively()
    }

    @Test
    fun aHabitItsTicksRenamesAndDeletionTravelBothWays() = runBlocking {
        val pc = Device("pc")
        val phone = Device("phone")
        pc.add("h1", "Read")
        pc.look()
        phone.look()
        assertEquals("Read", phone.name("h1"))

        phone.tick("h1")
        phone.rename("h1", "Read books")
        phone.look()
        pc.look()
        assertEquals("Read books", pc.name("h1"))
        assertEquals(1, pc.db.habitDao().allCompletions().size)

        pc.db.habitDao().setHabitDeleted("h1", millis + 5)
        pc.look()
        phone.look()
        assertTrue(phone.db.habitDao().habit("h1")!!.deletedAt > 0)

        // Restored on the phone, it comes back on the PC.
        phone.db.habitDao().setHabitDeleted("h1", 0)
        millis += 10
        phone.look()
        pc.look()
        assertEquals(0L, pc.db.habitDao().habit("h1")!!.deletedAt)
    }

    @Test
    fun unTickingADayTravelsAndTheOlderTickStaysGone() = runBlocking<Unit> {
        val pc = Device("pc")
        val phone = Device("phone")
        phone.add("h1", "Read")
        phone.look()
        pc.look()
        phone.tick("h1")
        phone.look()
        pc.look()
        assertEquals(1, pc.db.habitDao().allCompletions().size)

        pc.db.habitDao().deleteCompletion("h1", today.toString())
        repeat(2) {
            pc.look()
            phone.look()
        }
        assertTrue(phone.db.habitDao().allCompletions().isEmpty())
        assertTrue(pc.db.habitDao().allCompletions().isEmpty())

        // Ticked again on the phone, and lowered on the PC: the newer change wins each time.
        phone.tick("h1", 3.0)
        phone.look()
        pc.look()
        assertEquals(3.0, pc.db.habitDao().allCompletions().single().count)
        pc.tick("h1", 1.0)
        pc.look()
        phone.look()
        assertEquals(1.0, phone.db.habitDao().allCompletions().single().count)
    }

    @Test
    fun whatWasJustTakenInIsNotSentBackAndNothingIsWrittenTwice() = runBlocking {
        val pc = Device("pc")
        val phone = Device("phone")
        phone.add("h1", "Gym")
        assertTrue(phone.look().wrote)
        val first = pc.look()
        assertEquals(1, first.read)
        assertFalse(first.wrote)
        assertFalse(phone.look().wrote)
        assertEquals(1, shared.listFiles()!!.size)
    }

    @Test
    fun anOlderCopyNeverReplacesANewerName() = runBlocking {
        val pc = Device("pc")
        val phone = Device("phone")
        pc.add("h1", "Walk")
        phone.add("h1", "Walk")
        pc.look()
        phone.look()
        pc.look()
        phone.rename("h1", "Evening walk")
        millis += 100
        phone.look()
        // The PC has not heard of the rename yet; its file must not undo it on the phone.
        pc.tick("h1")
        pc.look()
        phone.look()
        assertEquals("Evening walk", phone.name("h1"))
    }

    @Test
    fun aBrokenFileIsReportedAndOurOwnAreKeptToThree() = runBlocking {
        val pc = Device("pc")
        File(shared, "streak_backup_2026-12-29_09-00-00_ffffffff.json").writeText("half a fi")
        pc.add("h1", "Read")
        val report = pc.look()
        assertEquals(1, report.unreadable.size)
        repeat(5) {
            pc.rename("h1", "Read $it")
            pc.look()
        }
        val ours = shared.listFiles()!!.count { !it.name.endsWith("ffffffff.json") }
        assertEquals(HabitFolderSync.KEEP, ours)
        assertNull(shared.listFiles()!!.firstOrNull { it.name.endsWith(".part") })
    }

    @Test
    fun theAppsOwnFolderCannotBeShared() {
        val data = File(root, "Kairos").apply { mkdirs() }
        assertNotNull(HabitFolderSync.problem(data, data))
        assertNotNull(HabitFolderSync.problem(root, data))
        assertNotNull(HabitFolderSync.problem(File(data, "x").apply { mkdirs() }, data))
        assertNotNull(HabitFolderSync.problem(File(root, "missing"), data))
        assertNull(HabitFolderSync.problem(shared, data))
    }
}
