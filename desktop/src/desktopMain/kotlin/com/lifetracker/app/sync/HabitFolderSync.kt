package com.lifetracker.app.sync

import com.lifetracker.app.data.CategoryEntity
import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitTombstones
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.data.PlanDao
import com.lifetracker.app.data.streak.StreakBackupWriter
import com.lifetracker.app.data.streak.StreakData
import com.lifetracker.app.data.streak.StreakMerge
import com.lifetracker.app.data.streak.StreakParser
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What one look at the folder did. */
data class SyncReport(val read: Int, val wrote: Boolean, val unreadable: List<String>) {
    fun describe(): String = buildString {
        append(
            when {
                read > 0 && wrote -> "Took in $read file(s) and sent your changes."
                read > 0 -> "Took in $read file(s)."
                wrote -> "Sent your changes."
                else -> "Up to date."
            },
        )
        if (unreadable.isNotEmpty()) append(" Could not read ${unreadable.joinToString()}.")
    }
}

/**
 * Habits, their ticked days, notes and categories, both ways through a shared folder (Syncthing), in the same files the
 * phone already reads and writes for Streak. Each device writes only its own files and never changes another's.
 */
class HabitFolderSync(
    private val dao: HabitDao,
    private val planDao: PlanDao,
    private val memory: SyncMemory,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val millis: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    suspend fun sync(folder: File): SyncReport = lock.withLock {
        require(folder.isDirectory) { "The folder is missing." }
        noticeLocal()
        memory.save()
        val (read, unreadable) = takeIn(folder)
        val wrote = send(folder)
        memory.save()
        SyncReport(read, wrote, unreadable)
    }

    /**
     * Runs [block], which brings in another device's rows (a backup). What was changed here before it is stamped as this
     * PC's; what it brings is not.
     */
    suspend fun <T> bringingIn(block: suspend () -> T): T = lock.withLock {
        if (!memory.started) return@withLock block()
        noticeLocal()
        val result = block()
        val all = dao.allCompletions()
        memory.days.accept(all)
        val days = all.groupBy { it.habitId }
        dao.allHabits().forEach {
            memory.marks[it.id] = mark(it, days[it.id].orEmpty())
            memory.editMarks[it.id] = StreakMerge.details(it)
            memory.edited.putIfAbsent(it.id, StreakMerge.BASELINE)
            if (it.deletedAt != 0L) memory.deleted[it.id] = it.deletedAt else memory.deleted.remove(it.id)
        }
        planDao.allNotes().forEach {
            memory.marks[it.id] = mark(it)
            if (it.deletedAt != 0L) memory.deleted[it.id] = it.deletedAt else memory.deleted.remove(it.id)
        }
        memory.save()
        result
    }

    // ---- what changed here ----

    private fun mark(habit: HabitEntity, days: List<CompletionEntity>): String =
        digest(habit.copy(deletedAt = 0L).toString() + days.sortedBy { it.date }.toString())

    private fun mark(note: NoteEntity): String = digest(note.copy(deletedAt = 0L).toString())

    /** Stamps what was changed or deleted here since the last look. */
    private suspend fun noticeLocal() {
        // The first time, everything here is stamped as old as can be: sent, but never over another device's copy.
        val at = if (memory.started) millis() else StreakMerge.BASELINE
        fun notice(id: String, deletedAt: Long, mark: String) {
            if (deletedAt != 0L) {
                if (memory.deleted[id] != deletedAt) {
                    memory.deleted[id] = deletedAt
                    memory.changes.remove(id)
                }
            } else {
                val restored = memory.deleted.remove(id) != null
                if (restored || memory.marks[id] != mark) memory.changes[id] = maxOf(memory.changes[id] ?: 0L, at)
            }
            memory.marks[id] = mark
        }
        val ticked = dao.allCompletions()
        memory.days.notice(ticked) { millis() }
        val days = ticked.groupBy { it.habitId }
        val all = dao.allHabits()
        all.forEach { notice(it.id, it.deletedAt, mark(it, days[it.id].orEmpty())) }
        StreakMerge.noteEdits(all, memory.editMarks, memory.edited) { at }
        planDao.allNotes().forEach { notice(it.id, it.deletedAt, mark(it)) }
        val kept = HabitTombstones.forgetOld(memory.deleted, millis())
        memory.deleted.keys.retainAll(kept.keys)
        memory.started = true
    }

    /** Remembers how [ids] look now, so what another device sent is not sent back as a change made here. */
    private suspend fun remember(ids: Set<String>) {
        val days = dao.allCompletions().groupBy { it.habitId }
        dao.allHabits().filter { it.id in ids }.forEach { memory.marks[it.id] = mark(it, days[it.id].orEmpty()) }
        planDao.allNotes().filter { it.id in ids }.forEach { memory.marks[it.id] = mark(it) }
    }

    // ---- reading ----

    /** The newest unread file of each other device. */
    private fun waiting(folder: File): List<Pair<String, File>> =
        folder.listFiles().orEmpty()
            .filter { f ->
                val name = f.name
                f.isFile && name.startsWith("streak_backup_") && (name.endsWith(".json") || name.endsWith(".zip")) &&
                    !name.contains("sync-conflict") && !StreakBackupWriter.isFromDevice(name, memory.device)
            }
            .sortedWith(compareByDescending<File> { it.name.substringBeforeLast('.') }.thenByDescending { it.extension == "json" })
            .distinctBy { StreakBackupWriter.deviceOf(it.name) }
            .map { StreakBackupWriter.deviceOf(it.name) to it }
            .filter { (device, f) -> memory.read[device] != f.name }
            .sortedBy { it.second.name.substringBeforeLast('.') }

    private suspend fun takeIn(folder: File): Pair<Int, List<String>> {
        var read = 0
        val unreadable = ArrayList<String>()
        for ((device, file) in waiting(folder)) {
            val data = try {
                StreakParser.parse(textOf(file))
            } catch (e: Exception) {
                unreadable += file.name
                continue
            }
            if (!data.isEmpty) {
                apply(data)
                read++
            }
            memory.read[device] = file.name
        }
        return read to unreadable
    }

    private fun textOf(file: File): String {
        require(file.length() <= MAX_BYTES) { "Too large." }
        if (!file.name.endsWith(".zip")) return file.readText()
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.name.substringAfterLast('/') == "backup.json") {
                    val bytes = zip.readNBytes(MAX_BYTES + 1)
                    require(bytes.size <= MAX_BYTES) { "Too large." }
                    return bytes.toString(Charsets.UTF_8)
                }
            }
        }
        throw IllegalArgumentException("No backup.json inside.")
    }

    /** The same rules as the phone: nothing is erased, the newer change wins and the bigger amount of a day wins. */
    private suspend fun apply(data: StreakData) {
        val mine = LinkedHashMap<String, Long>(memory.changes)
        memory.seen.forEach { (id, at) -> mine[id] = maxOf(mine[id] ?: 0L, at) }

        val here = dao.allCategories()
        dao.upsertCategories(
            data.categories.filter { c -> here.none { it.id == c.id || it.name.equals(c.name, ignoreCase = true) } }
                .map { CategoryEntity(it.id, it.name, it.color, it.order) },
        )

        val local = dao.allHabits().associateBy { it.id }
        // Kairos says when the details changed; Streak only says when anything did.
        val theirEdits = if (data.writer == StreakBackupWriter.KAIROS) data.edited else data.changes
        val habits = data.habits
            .filter { StreakMerge.takes(it.id in local, theirEdits[it.id], memory.edited[it.id]) }
            .map { h ->
                val old = local[h.id]
                val first = listOfNotNull(h.createdOn, h.completions.minOfOrNull { it.date }).minOrNull() ?: LocalDate.now()
                HabitEntity(
                    id = h.id, name = h.name, icon = h.icon, category = h.category, color = h.color, kind = h.kind,
                    quantKind = h.quantKind, unitLabel = h.unitLabel, target = h.target, step = h.step, anyAmount = h.anyAmount,
                    startMinute = h.startMinute, durationMinutes = h.durationMinutes,
                    startedOn = listOfNotNull(first.toString(), old?.startedOn).min(),
                    archived = h.archived, sortOrder = h.order, raw = h.raw,
                    deletedAt = old?.deletedAt ?: 0L, clearedAt = old?.clearedAt ?: 0L,
                )
            }
        dao.upsertHabits(habits)
        for (habit in habits) {
            memory.edited[habit.id] = theirEdits[habit.id] ?: StreakMerge.BASELINE
            memory.editMarks[habit.id] = StreakMerge.details(habit)
        }

        val known = local.keys + habits.map { it.id }
        val existing = dao.allCompletions().associateBy { it.habitId to it.date }
        if (data.writer == StreakBackupWriter.KAIROS) {
            // From Kairos the newer change to a day wins, so un-ticking arrives too.
            val mineDays = existing.values.groupBy { it.habitId }.mapValues { (_, list) -> list.associateBy { it.date } }
            for (h in data.habits.filter { it.id in known }) {
                val changes = memory.days.merge(h.id, h.completions, data.dayTimes[h.id].orEmpty(), mineDays[h.id].orEmpty())
                dao.upsertCompletions(changes.write)
                for ((habitId, date) in changes.remove) dao.deleteCompletion(habitId, date)
            }
        } else {
            dao.upsertCompletions(
                data.habits.filter { it.id in known }.flatMap { h ->
                    h.completions.mapNotNull { c -> StreakMerge.day(existing[h.id to c.date.toString()], h.id, c) }
                },
            )
        }

        val notes = planDao.allNotes().associateBy { it.id }
        planDao.upsertNotes(
            data.notes.filter { StreakMerge.takes(it.id in notes, data.changes[it.id], mine[it.id]) }.map {
                NoteEntity(it.id, it.habitId, it.date?.toString() ?: "", it.type, it.text, it.minutes, it.createdAt, deletedAt = notes[it.id]?.deletedAt ?: 0L)
            },
        )

        val plan = StreakMerge.plan(
            deleted = data.deleted,
            cleared = data.cleared,
            changes = data.changes,
            fileHabitIds = data.habits.map { it.id }.toSet(),
            fileNoteIds = data.notes.map { it.id }.toSet(),
            habits = dao.allHabits().map { StreakMerge.LocalHabit(it.id, it.deletedAt, it.clearedAt) },
            notes = planDao.allNotes().map { StreakMerge.LocalNote(it.id, it.habitId, it.deletedAt) },
            state = HabitTombstones.State(mine, memory.deleted),
        )
        for ((id, at) in plan.hideHabits) dao.setHabitDeleted(id, at)
        for ((id, at) in plan.hideNotes) planDao.setNoteDeleted(id, at)
        for (id in plan.showHabits) dao.setHabitDeleted(id, 0L)
        for (id in plan.showNotes) planDao.setNoteDeleted(id, 0L)
        for ((id, at) in plan.clears) dao.setHabitCleared(id, at)
        for ((id, at) in plan.remember) {
            memory.deleted[id] = at
            memory.changes.remove(id)
        }
        // A note hidden along with its habit counts as known too, so it is not stamped as deleted here.
        for ((id, at) in plan.hideHabits + plan.hideNotes) memory.deleted[id] = at
        (plan.showHabits + plan.showNotes).forEach { memory.deleted.remove(it) }

        data.changes.forEach { (id, at) -> memory.seen[id] = maxOf(memory.seen[id] ?: 0L, at) }
        remember(
            data.habits.map { it.id }.toSet() + data.notes.map { it.id } + plan.hideHabits.keys + plan.hideNotes.keys +
                plan.showHabits + plan.showNotes + plan.clears.keys,
        )
        memory.save()
    }

    // ---- writing ----

    /** Writes this PC's changes, unless the folder already holds them. */
    private suspend fun send(folder: File): Boolean {
        val habits = dao.allHabits()
        val days = dao.allCompletions()
        val notes = planDao.allNotes()
        val categories = dao.allCategories()
        fun build(at: LocalDateTime) =
            StreakBackupWriter.build(memory.device, at, habits, days, notes, categories, memory.changes, memory.deleted, edited = memory.edited, dayTimes = memory.days.times())

        val content = build(LocalDateTime.of(2000, 1, 1, 0, 0)) ?: return false
        val fingerprint = digest(content)
        val ours = { folder.listFiles().orEmpty().filter { it.isFile && StreakBackupWriter.isOurs(it.name, memory.device) } }
        if (fingerprint == memory.sent && ours().isNotEmpty()) return false

        val time = now()
        val text = build(time) ?: return false
        val name = StreakBackupWriter.fileName(time, memory.device)
        // Written whole under a name nobody reads, then renamed, so half a file is never taken in.
        val part = File(folder, "$name.part")
        part.writeText(text)
        Files.move(part.toPath(), File(folder, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
        ours().sortedByDescending { it.name }.drop(KEEP).forEach { it.delete() }
        memory.sent = fingerprint
        return true
    }

    private fun digest(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        /** How many of this PC's own files stay in the folder. */
        const val KEEP = 3
        private const val MAX_BYTES = 20 * 1024 * 1024

        /** Why [folder] cannot be the shared folder, or null when it can. */
        fun problem(folder: File, dataDir: File): String? {
            val chosen = runCatching { folder.canonicalFile }.getOrNull() ?: return "That folder cannot be used."
            val own = dataDir.canonicalFile
            return when {
                !chosen.isDirectory -> "That folder does not exist."
                // A live database copied while the app runs can break, so Kairos's own files are never shared.
                chosen.toPath().startsWith(own.toPath()) || own.toPath().startsWith(chosen.toPath()) ->
                    "Choose a separate folder, not one that holds Kairos's own data."
                !chosen.canWrite() -> "Kairos cannot write to that folder."
                else -> null
            }
        }
    }
}
