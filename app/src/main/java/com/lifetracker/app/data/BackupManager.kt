package com.lifetracker.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Writes backups to, and restores them from, the folder you chose.
 *
 * Ideas borrowed from how Streak does it: a file is written under a temporary
 * name and only renamed when complete (so a crash never leaves a broken
 * backup), only the newest few are kept, and a safety copy of your current
 * data is saved before any restore.
 */
object BackupManager {
    const val BACKUP_PREFIX = "life-tracker-backup_"
    const val SAFETY_PREFIX = "life-tracker-safety_"
    const val KEEP_BACKUPS = 5
    const val KEEP_SAFETY = 3

    /** Copies made before the PC sync changes anything, kept apart so they never push out the ones made before a restore. */
    private const val SYNC_PREFIX = SAFETY_PREFIX + "sync_"

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

    data class BackupFile(val name: String, val uri: Uri, val modified: Long) {
        val isSafety: Boolean get() = name.startsWith(SAFETY_PREFIX)
    }

    private fun tree(context: Context, uri: Uri): DocumentFile =
        DocumentFile.fromTreeUri(context, uri)?.takeIf { it.exists() }
            ?: throw IOException("That folder is not available. Choose it again.")

    /** Checks that files can really be created in the folder. */
    suspend fun probe(context: Context, folder: Uri) = withContext(Dispatchers.IO) {
        val dir = tree(context, folder)
        val file = dir.createFile("application/octet-stream", "life-tracker-write-test")
            ?: throw IOException("Android would not let the app write in that folder.")
        file.delete()
    }

    /** Backs up now into the chosen folder. Returns the new file's name. */
    suspend fun backupNow(context: Context, sources: DataSources): String = withContext(Dispatchers.IO) {
        val folder = sources.folder(DataSources.Slot.Backup)
            ?: throw IOException("Choose a backup folder first.")
        val name = write(context, folder, BACKUP_PREFIX, KEEP_BACKUPS)
        sources.lastBackupText = DISPLAY.format(LocalDateTime.now())
        AppLog.i("Backup", "Backup written: $name")
        name
    }

    /**
     * Makes one backup the first time the app is opened each day, if a backup
     * folder is set and there is something to save. Returns the file name, or
     * null if nothing was due.
     */
    suspend fun autoBackupIfDue(context: Context): String? = withContext(Dispatchers.IO) {
        val sources = DataSources(context)
        if (sources.folder(DataSources.Slot.Backup) == null) return@withContext null
        val today = LocalDate.now().toString()
        if (sources.lastAutoBackupDate == today) return@withContext null
        if (snapshot(AppDatabase.get(context)).isEmpty) return@withContext null
        val name = backupNow(context, sources)
        sources.lastAutoBackupDate = today
        name
    }

    /** Every backup and safety copy in the folder (and the safety copies kept inside the app), newest first. */
    suspend fun list(context: Context, folder: Uri?): List<BackupFile> = withContext(Dispatchers.IO) {
        val inFolder = if (folder == null) emptyList() else tree(context, folder).listFiles()
            .mapNotNull { f ->
                val name = f.name ?: return@mapNotNull null
                if (f.isFile && name.startsWith("life-tracker-") && name.endsWith(".json")) {
                    BackupFile(name, f.uri, f.lastModified())
                } else {
                    null
                }
            }
        val inApp = safetyDir(context).listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith(SAFETY_PREFIX) && it.name.endsWith(".json") }
            .map { BackupFile(it.name, Uri.fromFile(it), it.lastModified()) }
        (inFolder + inApp).sortedByDescending { it.name.substringAfter('_').removePrefix("sync_") }
    }

    /** What a restore did: how many settings were put back (the app restarts to use them). */
    class RestoreResult(val settings: Int, val data: BackupData)

    /** Reads and checks a backup without changing anything, so its contents can be shown before it replaces anything. */
    suspend fun peek(context: Context, uri: Uri): BackupData = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Could not open that backup.")
        BackupCodec.decode(bytes.toString(Charsets.UTF_8))
    }

    /**
     * Replaces everything with the chosen backup. The file is read and checked
     * first, and the current data is saved as a safety copy before anything is
     * removed, so a bad file or a wrong tap changes nothing or can be undone.
     */
    suspend fun restore(context: Context, file: BackupFile): RestoreResult = restoreData(context, peek(context, file.uri), file.name)

    /** Same, from a file you picked anywhere on the phone. */
    suspend fun restoreFromFile(context: Context, uri: Uri): RestoreResult = restoreData(context, peek(context, uri), uri.lastPathSegment ?: "a file")

    private suspend fun restoreData(context: Context, data: BackupData, label: String): RestoreResult = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        saveSafetyCopy(context)
        replaceAll(db, data)
        val settings = if (data.version >= 33) SettingsBackup.apply(context, data.settings) else 0
        runCatching { HabitSyncState(context).forgetDays() }
        runCatching { RowSyncPhone.restored(context) }.onFailure { AppLog.e("Backup", "PC sync did not note the restore", it) }
        AppLog.w("Backup", "Restored everything from $label ($settings settings)")
        // Let the next open import the newest Streak backup again, to catch up on anything newer.
        DataSources(context).apply {
            streakSeenExportedAt = null
            ontSeenKey = null
            gymSeenKey = null
        }
        RestoreResult(settings, data)
    }

    /** Saves the current data (and settings) before a restore: in the backup folder if there is one, otherwise inside the app. */
    private suspend fun saveSafetyCopy(context: Context) {
        val db = AppDatabase.get(context)
        if (snapshot(db).isEmpty) return
        val folder = DataSources(context).folder(DataSources.Slot.Backup)
        if (folder != null) write(context, folder, SAFETY_PREFIX, KEEP_SAFETY) else writeInApp(context)
    }

    private fun safetyDir(context: Context): File = File(context.filesDir, "safety-copies").also { it.mkdirs() }

    /** The first change from the PC each day is preceded by a copy inside the app, shown with the other safety copies. */
    suspend fun copyBeforeSync(context: Context) {
        val dir = safetyDir(context)
        val today = SYNC_PREFIX + LocalDate.now()
        if (dir.listFiles().orEmpty().any { it.name.startsWith(today) }) return
        val data = snapshot(AppDatabase.get(context), context)
        if (data.isEmpty) return
        val base = SYNC_PREFIX + STAMP.format(LocalDateTime.now())
        val part = File(dir, "$base.json.part")
        part.writeText(BackupCodec.encode(data), Charsets.UTF_8)
        if (!part.renameTo(File(dir, "$base.json"))) throw IOException("Could not save a copy before syncing.")
        dir.listFiles().orEmpty().filter { it.name.startsWith(SYNC_PREFIX) && it.name.endsWith(".json") }
            .sortedByDescending { it.name }.drop(KEEP_SAFETY).forEach { runCatching { it.delete() } }
    }

    private suspend fun writeInApp(context: Context) {
        val dir = safetyDir(context)
        val text = BackupCodec.encode(snapshot(AppDatabase.get(context), context))
        val base = SAFETY_PREFIX + STAMP.format(LocalDateTime.now())
        val part = File(dir, "$base.json.part")
        part.writeText(text, Charsets.UTF_8)
        if (!part.renameTo(File(dir, "$base.json"))) throw IOException("Could not save the safety copy.")
        dir.listFiles().orEmpty().filter { it.name.endsWith(".part") }.forEach { runCatching { it.delete() } }
        dir.listFiles().orEmpty().filter { it.name.endsWith(".json") && !it.name.startsWith(SYNC_PREFIX) }
            .sortedByDescending { it.name }.drop(KEEP_SAFETY).forEach { runCatching { it.delete() } }
    }

    /** Saves the one backup file to a place you picked (a file Android made for you). Returns what it holds. */
    suspend fun exportTo(context: Context, uri: Uri): BackupData = withContext(Dispatchers.IO) {
        val data = snapshot(AppDatabase.get(context), context)
        val text = BackupCodec.encode(data)
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Android would not open that file for writing.")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        AppLog.i("Backup", "Backup saved to a chosen file")
        data
    }

    /** The name a backup saved by hand gets. */
    fun fileName(): String = BACKUP_PREFIX + STAMP.format(LocalDateTime.now()) + ".json"

    /** All of the app's data as it is right now, and with a [context] every setting too. */
    suspend fun snapshot(db: AppDatabase, context: Context? = null): BackupData = BackupData(
        version = BackupCodec.FORMAT_VERSION,
        exportedAt = LocalDateTime.now().toString(),
        entries = db.entryDao().all(),
        habits = db.habitDao().allHabits(),
        completions = db.habitDao().allCompletions(),
        categories = db.habitDao().allCategories(),
        todoTags = db.planDao().allTodoTags(),
        todos = db.planDao().allTodos(),
        notes = db.planDao().allNotes(),
        imported = db.importDao().all(),
        meals = db.foodDao().allMeals(),
        foodGoals = db.foodDao().allGoals(),
        water = db.foodDao().allWater(),
        activityTypes = db.activityDao().all(),
        moneyCategories = db.moneyDao().allCategories(),
        moneyItems = db.moneyDao().allItems(),
        moneyEntries = db.moneyDao().allEntries(),
        moneyAccounts = db.moneyDao().allAccounts(),
        moneyTags = db.moneyDao().allTags(),
        moneyBudgets = db.moneyDao().allBudgets(),
        moneyLedgers = db.moneyDao().allLedgers(),
        usageSessions = db.usageDao().allSessions(),
        usageApps = db.usageDao().allApps(),
        usageCombos = db.usageDao().allCombos(),
        usageStates = db.usageDao().allStates(),
        calls = db.callDao().allCalls(),
        chargeSessions = db.chargeDao().allSessions(),
        stepDays = db.stepDao().allDays(),
        sleepNights = db.sleepDao().allNights(),
        places = db.placeDao().allPlaces(),
        placeCategories = db.placeCategoryDao().all(),
        placeVisits = db.placeDao().allVisits(),
        trips = db.tripDao().allTrips(),
        tripPoints = db.tripDao().allPoints(),
        rawFixes = db.rawDao().all(),
        timelineEdits = db.timelineEditDao().all(),
        focusSessions = db.focusDao().all(),
        tripEdits = db.tripEditDao().all(),
        pointNotes = db.pointNoteDao().all(),
        trackingProfiles = db.trackingProfileDao().all(),
        mapStyles = db.mapDao().styles(),
        rules = db.ruleDao().all(),
        goals = db.goalDao().all(),
        mapAreas = db.mapDao().areas(),
        foods = db.foodDao().allFoods(),
        foodFavourites = db.foodDao().allFavourites(),
        savedMeals = db.foodDao().allSavedMeals(),
        nutrients = db.foodDao().allNutrients(),
        foodNutrients = db.foodDao().allFoodNutrients(),
        supplements = db.foodExtrasDao().allSupplements(),
        supplementTaken = db.foodExtrasDao().allTaken(),
        weights = db.foodExtrasDao().allWeights(),
        fasts = db.foodExtrasDao().allFasts(),
        batches = db.foodExtrasDao().allBatches(),
        mealPlans = db.foodExtrasDao().allPlans(),
        foodTrackers = db.foodExtrasDao().allTrackers(),
        trackerEvents = db.foodExtrasDao().allEvents(),
        hcRecords = db.hcDao().allRecords(),
        hcRoutes = db.hcDao().allRoutes(),
        settings = context?.let { SettingsBackup.collect(it) } ?: emptyMap(),
    )

    /**
     * A version 18 backup replaces everything except the phone usage, call, charging, step, sleep, place, trip and position-reading history, your Timeline edits, the app combinations you named and the times the phone was off, which are only ever added to. Older backups never held some of
     * the data (version 1: only Timeline entries; version 2: no food or water),
     * so they replace only what they hold and leave the rest alone; the import record is cleared so the next Streak import can
     * bring back any focus sessions the old backup did not have.
     */
    private suspend fun replaceAll(db: AppDatabase, data: BackupData) {
        db.withTransaction {
            db.entryDao().deleteAll()
            db.entryDao().insertAll(data.entries)
            db.importDao().deleteAll()
            if (data.version >= 2) {
                db.habitDao().deleteAllHabits()
                db.habitDao().deleteAllCompletions()
                db.habitDao().deleteAllCategories()
                db.planDao().deleteAllTodos()
                db.planDao().deleteAllTodoTags()
                db.planDao().deleteAllNotes()
                db.habitDao().upsertHabits(data.habits)
                db.habitDao().upsertCompletions(data.completions)
                db.habitDao().upsertCategories(data.categories)
                db.planDao().upsertTodoTags(data.todoTags)
                db.planDao().upsertTodos(data.todos)
                db.planDao().upsertNotes(data.notes)
                db.importDao().insertAll(data.imported)
            }
            if (data.version >= 3) {
                db.foodDao().deleteAllMeals()
                db.foodDao().deleteAllGoals()
                db.foodDao().deleteAllWater()
                db.foodDao().upsertMeals(data.meals)
                db.foodDao().upsertGoals(data.foodGoals)
                db.foodDao().upsertWater(data.water)
            }
            if (data.version >= 4) {
                db.activityDao().deleteAll()
                db.activityDao().upsertAll(data.activityTypes)
            }
            if (data.version >= 5) {
                db.moneyDao().deleteAllEntries()
                db.moneyDao().deleteAllItems()
                db.moneyDao().deleteAllCategories()
                db.moneyDao().upsertCategories(data.moneyCategories)
                db.moneyDao().upsertItems(data.moneyItems)
                db.moneyDao().upsertEntries(data.moneyEntries)
            }
            if (data.version >= 38) {
                db.moneyDao().deleteAllAccounts()
                db.moneyDao().upsertAccounts(data.moneyAccounts)
            }
            if (data.version >= 41) {
                db.moneyDao().deleteAllLedgers()
                db.moneyDao().upsertLedgers(data.moneyLedgers)
            }
            if (data.version >= 40) {
                db.moneyDao().deleteAllBudgets()
                db.moneyDao().upsertBudgets(data.moneyBudgets)
            }
            if (data.version >= 39) {
                db.moneyDao().deleteAllTags()
                db.moneyDao().upsertTags(data.moneyTags)
            }
            if (data.version >= 6) {
                // Phone usage is a history that only grows: restoring adds to it and never removes
                // sessions copied after the backup was made.
                db.usageDao().upsertApps(data.usageApps)
                db.usageDao().upsertSessions(data.usageSessions)
            }
            if (data.version >= 7) {
                // Same for calls: add the backup's calls to the ones already here.
                db.callDao().upsertCalls(data.calls)
            }
            if (data.version >= 8) {
                // Charging history also only grows: restoring adds to it.
                db.chargeDao().upsertAll(data.chargeSessions)
            }
            if (data.version >= 9) {
                // Steps and sleep only grow too: a day keeps its larger step count, and nights you edited are kept.
                val steps = db.stepDao()
                steps.upsertAll(data.stepDays.map { StepStats.merge(steps.day(it.date), it.date, it.steps, it.source) })
                db.sleepDao().insertMissing(data.sleepNights)
            }
            if (data.version >= 42) {
                // What was saved from Health Connect only grows: restoring adds what is missing and never overwrites a saved record or route.
                db.hcDao().insertMissingRecords(data.hcRecords)
                db.hcDao().insertMissingRoutes(data.hcRoutes)
            }
            if (data.version >= 10) {
                // Places are never removed, and visits only grow: restoring adds to them and keeps what you decided about a stop.
                // A file from before version 27 knows nothing of pause zones, so a place that exists here keeps its own pause settings.
                db.placeDao().upsertPlaces(
                    if (data.version >= 27) data.places else data.places.map { p ->
                        val mine = db.placeDao().place(p.id) ?: return@map p
                        p.copy(
                            pauseHere = mine.pauseHere, pauseWifi = mine.pauseWifi, pauseMotionless = mine.pauseMotionless,
                            heartbeatMin = mine.heartbeatMin, entryDelaySec = mine.entryDelaySec,
                        )
                    },
                )
                // Place categories only ever grow: restoring adds or updates them and never removes one you made since.
                db.placeCategoryDao().upsertAll(data.placeCategories)
                db.placeDao().insertMissingVisits(data.placeVisits)
            }
            if (data.version >= 11) {
                // Trips only grow too: a trip you already corrected keeps your choice.
                db.tripDao().insertMissingTrips(data.trips)
                db.tripDao().insertMissingPoints(data.tripPoints)
            }
            if (data.version >= 12) {
                // Every position reading is kept: restoring only adds the ones that are missing.
                db.rawDao().insertMissing(data.rawFixes)
            }
            if (data.version >= 15) {
                // Your Timeline edits are only added: one you already made on this phone is kept as it is.
                db.timelineEditDao().insertMissing(data.timelineEdits)
            }
            if (data.version >= 16) {
                // The combinations you named are only added too.
                db.usageDao().insertMissingCombos(data.usageCombos)
            }
            if (data.version >= 17) {
                db.usageDao().insertMissingStates(data.usageStates)
            }
            if (data.version >= 26) {
                // Focus sessions only grow: restoring adds the ones that are missing.
                db.focusDao().insertMissing(data.focusSessions)
            }
            if (data.version >= 27) {
                // Edits, notes and profiles only grow: restoring adds the ones that are missing and keeps what you did since.
                db.tripEditDao().insertMissing(data.tripEdits)
                db.pointNoteDao().insertMissing(data.pointNotes)
                db.trackingProfileDao().insertMissing(data.trackingProfiles)
            }
            if (data.version >= 28) {
                // Map styles you added only grow: restoring adds the ones that are missing. Downloaded map tiles are not in a backup.
                data.mapStyles.forEach { db.mapDao().addStyleIfMissing(it) }
            }
            if (data.version >= 29) {
                // Rules only grow: restoring adds the ones that are missing and keeps what you changed since.
                db.ruleDao().insertMissing(data.rules)
            }
            if (data.version >= 30) {
                // Goals only grow too.
                db.goalDao().insertMissing(data.goals)
            }
            if (data.version >= 33) {
                // The offline areas are remembered (their tiles are not in a backup): one that is already here is left as it is.
                data.mapAreas.forEach { if (db.mapDao().area(it.id) == null) db.mapDao().upsertArea(it) }
            }
            if (data.version >= 34) {
                // Your own foods, stars and saved meals are replaced by the backup's, like meals.
                db.foodDao().deleteAllFoods()
                db.foodDao().deleteAllFavourites()
                db.foodDao().deleteAllSavedMeals()
                db.foodDao().upsertFoods(data.foods)
                db.foodDao().upsertFavourites(data.foodFavourites)
                db.foodDao().upsertSavedMeals(data.savedMeals)
            }
            if (data.version >= 35) {
                // Your nutrient list and the numbers you typed replace this phone's, like your foods.
                db.foodDao().deleteAllNutrients()
                db.foodDao().deleteAllFoodNutrients()
                db.foodDao().upsertNutrients(data.nutrients)
                db.foodDao().upsertFoodNutrients(data.foodNutrients)
            }
            if (data.version >= 36) {
                // Supplements, weigh-ins, fasts, batches and plans are replaced by the backup's, like your foods.
                val extras = db.foodExtrasDao()
                extras.deleteAllSupplements()
                extras.deleteAllTaken()
                extras.deleteAllWeights()
                extras.deleteAllFasts()
                extras.deleteAllBatches()
                extras.deleteAllPlans()
                extras.upsertSupplements(data.supplements)
                extras.upsertTaken(data.supplementTaken)
                extras.upsertWeights(data.weights)
                extras.upsertFasts(data.fasts)
                extras.upsertBatches(data.batches)
                extras.upsertPlans(data.mealPlans)
            }
            if (data.version >= 37) {
                // Your trackers and every tap replace this phone's.
                val extras = db.foodExtrasDao()
                extras.deleteAllTrackers()
                extras.deleteAllEvents()
                extras.upsertTrackers(data.foodTrackers)
                extras.upsertEvents(data.trackerEvents)
            }
        }
    }

    private suspend fun write(context: Context, folder: Uri, prefix: String, keep: Int): String {
        val dir = tree(context, folder)
        val text = BackupCodec.encode(snapshot(AppDatabase.get(context), context))
        val base = prefix + STAMP.format(LocalDateTime.now())

        val part = dir.createFile("application/octet-stream", "$base.json.part")
            ?: throw IOException("Android would not let the app write in that folder.")
        try {
            val out = context.contentResolver.openOutputStream(part.uri, "wt")
                ?: throw IOException("Could not open the backup file for writing.")
            out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            if (!part.renameTo("$base.json")) throw IOException("Could not finish the backup file.")
        } catch (e: Exception) {
            runCatching { part.delete() }
            throw e
        }
        prune(dir, prefix, keep)
        return "$base.json"
    }

    private fun prune(dir: DocumentFile, prefix: String, keep: Int) {
        val mine = dir.listFiles().filter { it.isFile && it.name?.startsWith(prefix) == true }
        mine.filter { it.name?.endsWith(".part") == true }.forEach { runCatching { it.delete() } }
        mine.filter { it.name?.endsWith(".json") == true }
            .sortedByDescending { it.name }
            .drop(keep)
            .forEach { runCatching { it.delete() } }
    }

    private val DISPLAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a")
}
