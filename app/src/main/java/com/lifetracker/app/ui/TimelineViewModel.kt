package com.lifetracker.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifetracker.app.data.ActivityStats
import com.lifetracker.app.data.ActivityTypeEntity
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.CallEntity
import com.lifetracker.app.data.ChargeSessionEntity
import com.lifetracker.app.data.DayLayout
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.data.PlaceTrail
import com.lifetracker.app.data.TimelineEditEntity
import com.lifetracker.app.data.TimelineSettings
import com.lifetracker.app.data.PlaceVisitEntity
import com.lifetracker.app.data.SleepNightEntity
import com.lifetracker.app.data.InsideWalk
import com.lifetracker.app.data.StepDayEntity
import com.lifetracker.app.data.TodoEntity
import com.lifetracker.app.data.PlacesSettings
import com.lifetracker.app.data.PhoneJoin
import com.lifetracker.app.data.StayJoin
import com.lifetracker.app.data.TripAdjust
import com.lifetracker.app.data.TripEntity
import com.lifetracker.app.data.PlaceLook
import com.lifetracker.app.data.PlaceLooks
import com.lifetracker.app.data.UsageAppEntity
import com.lifetracker.app.data.UsageComboEntity
import com.lifetracker.app.data.UsageDays
import com.lifetracker.app.data.UsageStateEntity
import java.time.ZoneId
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TimelineViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val dao = db.entryDao()
    private val plan = db.planDao()

    private val selectedDate = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = selectedDate

    private fun <T> share(initial: T, flow: kotlinx.coroutines.flow.Flow<T>): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @OptIn(ExperimentalCoroutinesApi::class)
    val entries: StateFlow<List<EntryEntity>> =
        share(emptyList(), selectedDate.flatMapLatest { dao.forDate(it.toString()) })

    /** Every activity (including hidden ones, so old entries still get their colour). */
    val activityTypes: StateFlow<List<ActivityTypeEntity>> =
        share(emptyList(), db.activityDao().observeAll())

    /** Saves a new activity made from the Log pop-up and hands it back so it can be selected. */
    fun createActivity(type: ActivityTypeEntity, onSaved: (ActivityTypeEntity) -> Unit) {
        viewModelScope.launch {
            val placed = type.copy(sortOrder = db.activityDao().maxSortOrder() + 1)
            db.activityDao().upsert(placed)
            onSaved(placed)
        }
    }

    private val settingsTick = MutableStateFlow(0)

    /** Called when the Timeline is shown, so the switches on the Timeline settings page take effect at once. */
    fun reloadSettings() {
        settingsTick.value = settingsTick.value + 1
    }

    /** App use on the selected day: blocks for the Timeline, the total, and time per linked activity. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val usageDay: StateFlow<UsageDays.Day> = share(
        UsageDays.Day(emptyList(), 0L, emptyList(), emptyMap()),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            combine(db.usageDao().sessionsBetween(start, end), db.usageDao().observeApps(), db.usageDao().observeCombos(), settingsTick) { sessions, apps, combos, _ ->
                // With "Group repeated opens" off, every stretch of app use is its own row.
                val idleGap = if (TimelineSettings(getApplication<android.app.Application>()).groupRepeatedOpens) UsageDays.IDLE_GAP_MS else 0L
                UsageDays.build(sessions, apps.associateBy { it.pkg }, start, end, idleGapMs = idleGap, combos = combos.map { it.toCombo() })
            }
        },
    )

    /** The stretches of the selected day when the phone was off or its screen stayed off. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val usageOffs: StateFlow<List<UsageStateEntity>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.usageDao().statesBetween(start, end)
        },
    )

    /** Phone calls that started on the selected day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val calls: StateFlow<List<CallEntity>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.callDao().callsBetween(start, end)
        },
    )

    /** Charging sessions that began on the selected day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val charges: StateFlow<List<ChargeSessionEntity>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.chargeDao().sessionsBetween(start, end).map { list -> list.filter { it.startMs in start until end } }
        },
    )

    /** Steps on the selected day, if any were recorded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val steps: StateFlow<StepDayEntity?> =
        share(null, selectedDate.flatMapLatest { db.stepDao().observeDay(it.toString()) })

    /** The night's sleep that ended on the selected day, if known. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val sleep: StateFlow<SleepNightEntity?> =
        share(null, selectedDate.flatMapLatest { db.sleepDao().observeNight(it.toString()) })

    /** Visits to places that overlap the selected day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val placeVisits: StateFlow<List<PlaceVisitEntity>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.placeDao().visitsBetween(start, end)
        },
    )

    /** Trips that overlap the selected day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val trips: StateFlow<List<TripEntity>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.tripDao().tripsBetween(start, end).map { list -> list.filter { it.startMs in start until end } }
        },
    )

    /** Trips of the day that never left the place they began at; the Timeline shows them as a walk inside the stay. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val insideTrips: StateFlow<Set<String>> = share(
        emptySet(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            combine(
                db.tripDao().tripsBetween(start, end),
                db.tripDao().observePointsBetween(start - 3_600_000L, end),
                db.placeDao().observePlaces(),
            ) { trips, points, places ->
                val same = trips.filter { it.fromPlaceId.isNotEmpty() && it.fromPlaceId == it.toPlaceId }
                if (same.isEmpty()) emptySet() else InsideWalk.insideTrips(same, points.groupBy { it.tripId }, places)
            }
        },
    )

    /** The stretches of the day in which the readings say you were walking (for the "Walked about" line of a place). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val walks: StateFlow<List<Pair<Long, Long>>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            kotlinx.coroutines.flow.flow {
                val zone = ZoneId.systemDefault()
                val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                emit(InsideWalk.spans(db.rawDao().between(start, end)))
            }.flowOn(kotlinx.coroutines.Dispatchers.IO)
        },
    )

    /** The band's workouts that began on the selected day. They are worked out again whenever something new is saved from Health Connect. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val workouts: StateFlow<List<com.lifetracker.app.data.HcTimeline.Workout>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.hcDao().summary().map { list ->
                if (list.none { it.type == "ExerciseSessionRecord" }) emptyList()
                else com.lifetracker.app.data.HcTimeline.workoutsBetween(db.hcDao(), start, end)
            }
        },
    )

    /** The naps (short sleeps from the band) that began on the selected day. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val naps: StateFlow<List<com.lifetracker.app.data.HcTimeline.Nap>> = share(
        emptyList(),
        selectedDate.flatMapLatest { d ->
            val zone = ZoneId.systemDefault()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            db.hcDao().summary().map { list ->
                if (list.none { it.type == "SleepSessionRecord" }) emptyList()
                else com.lifetracker.app.data.HcTimeline.napsBetween(db.hcDao(), start, end)
            }
        },
    )

    /** Place name by id, for labelling visits. */
    val placeNames: StateFlow<Map<String, String>> =
        share(emptyMap(), db.placeDao().observePlaces().map { list -> list.associate { it.id to it.name } })

    /** How each place looks (its category's colour and icon), by place id. */
    val placeLooks: StateFlow<Map<String, PlaceLook>> =
        share(
            emptyMap(),
            combine(db.placeDao().observePlaces(), db.placeCategoryDao().observeAll()) { places, cats -> PlaceLooks.resolve(places, cats) },
        )

    /** To-dos planned for the selected day (only to-dos with a date ever appear on the Timeline). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val todos: StateFlow<List<TodoEntity>> =
        share(emptyList(), selectedDate.flatMapLatest { plan.todosOn(it.toString()) })

    @OptIn(ExperimentalCoroutinesApi::class)
    val notes: StateFlow<List<NoteEntity>> =
        share(emptyList(), selectedDate.flatMapLatest { plan.notesOn(it.toString()) })

    /** Meals eaten on the selected day (read-only here; they are edited on the Food tab). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val meals: StateFlow<List<MealEntity>> =
        share(emptyList(), selectedDate.flatMapLatest { db.foodDao().mealsOn(it.toString()) })

    /** Project name by id, for labelling to-dos. */
    val projectNames: StateFlow<Map<String, String>> =
        share(emptyMap(), plan.observeTodoTags().map { tags -> tags.associate { it.id to it.name } })

    /** Habit name by id, for labelling notes. */
    val habitNames: StateFlow<Map<String, String>> =
        share(emptyMap(), db.habitDao().observeHabits().map { list -> list.associate { it.id to it.name } })

    /** Days that have anything on them: entries, planned to-dos, notes or meals. */
    val datesWithEntries: StateFlow<Set<String>> = share(
        emptySet(),
        combine(
            dao.datesWithEntries(),
            plan.datesWithTodos(),
            plan.datesWithNotes(),
            db.foodDao().datesWithMeals(),
        ) { a, b, c, d ->
            val all = HashSet<String>()
            all.addAll(a)
            all.addAll(b)
            all.addAll(c)
            all.addAll(d)
            all
        },
    )

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
    }

    fun add(entry: EntryEntity) {
        viewModelScope.launch { dao.insert(entry) }
    }

    fun update(entry: EntryEntity) {
        viewModelScope.launch { dao.update(entry) }
    }

    /** Every app the phone-usage copy has seen, by package name, so a block on the Timeline can be edited. */
    val usageApps: StateFlow<Map<String, UsageAppEntity>> =
        share(emptyMap(), db.usageDao().observeApps().map { list -> list.associateBy { it.pkg } })

    /** The combinations of apps you named. */
    val usageCombos: StateFlow<List<UsageComboEntity>> = share(emptyList(), db.usageDao().observeCombos())

    /** Saves a combination (a new one, or a changed one with the same id). It applies to every day. */
    fun saveCombo(combo: UsageComboEntity) {
        viewModelScope.launch { db.usageDao().upsertCombo(combo.copy(updatedMs = System.currentTimeMillis())) }
    }

    /** Stops counting apps together; only the rule goes, every saved session stays. */
    fun deleteCombo(id: String) {
        viewModelScope.launch { db.usageDao().deleteCombo(id) }
    }

    /** Files an app under a category ("" for none); it applies to every day, past and future. */
    fun linkApp(app: UsageAppEntity, activityId: String) {
        viewModelScope.launch { db.usageDao().upsertApp(app.copy(activityId = activityId)) }
    }

    fun saveApp(app: UsageAppEntity, activityId: String, icon: String) {
        viewModelScope.launch { db.usageDao().upsertApp(app.copy(activityId = activityId, icon = icon)) }
    }

    fun setAppIgnored(app: UsageAppEntity, ignored: Boolean) {
        viewModelScope.launch { db.usageDao().upsertApp(app.copy(ignored = ignored)) }
    }

    /** Sets how a trip was made; it counts as your own answer, so later guesses learn from it. */
    fun setTripMode(trip: TripEntity, mode: String) {
        viewModelScope.launch {
            db.tripDao().setMode(trip.id, mode, "you")
            TripAdjust.refresh(db, trip.id, PlacesSettings(getApplication<android.app.Application>()).strideM())
        }
    }

    /** The trips you deleted that can still be brought back. */
    val deletedTrips: StateFlow<List<TripEntity>> = share(emptyList(), db.tripDao().observeDeleted())

    /** Deletes a trip: it leaves the Timeline, the totals and the goals, and waits in the Deleted list. */
    /** Joins the stay [dropId] into [keepId]: one stay on the Timeline (see [StayJoin]). */
    fun joinStays(keepId: String, dropId: String, keepTimes: Pair<Long, Long>, dropTimes: Pair<Long, Long>, trips: List<TripEntity>) {
        viewModelScope.launch { StayJoin.join(db, keepId, dropId, keepTimes, dropTimes, trips) }
    }

    /** Joins the phone period [dropRef] into the one before it, [keepRef] (see [PhoneJoin]). */
    fun joinPhone(keepRef: String, dropRef: String, edits: Collection<TimelineEditEntity>) {
        viewModelScope.launch {
            for (e in PhoneJoin.join(keepRef, dropRef, edits, System.currentTimeMillis())) db.timelineEditDao().upsert(e)
        }
    }

    /** Brings back every phone period that was joined into [keepRef]. */
    fun separatePhone(keepRef: String, edits: Collection<TimelineEditEntity>) {
        viewModelScope.launch {
            for (e in PhoneJoin.separate(keepRef, edits, System.currentTimeMillis())) db.timelineEditDao().upsert(e)
        }
    }

    /** Takes a join apart again (Undo). */
    fun separateStays(dropId: String) {
        viewModelScope.launch { StayJoin.separate(db, dropId) }
    }

    fun deleteTrip(id: String) {
        viewModelScope.launch { db.tripDao().setDeleted(id, System.currentTimeMillis()) }
    }

    fun restoreTrip(id: String) {
        viewModelScope.launch { db.tripDao().setDeleted(id, 0L) }
    }

    /** Removes a deleted trip for good (its route readings go too). */
    fun removeTripForGood(id: String) {
        viewModelScope.launch {
            db.tripDao().removeRoute(id)
            db.tripDao().setDeleted(id, -1L)
        }
    }

    /** What you changed about things on the Timeline, by [TimelineEdits.key]. */
    val edits: StateFlow<Map<String, TimelineEditEntity>> =
        share(emptyMap(), db.timelineEditDao().observeAll().map { list -> list.associateBy { it.key } })

    fun saveEdit(edit: TimelineEditEntity) {
        viewModelScope.launch { db.timelineEditDao().upsert(edit) }
    }

    /** Removes only your change; the record underneath was never touched. */
    fun resetEdit(kind: String, refId: String) {
        viewModelScope.launch { db.timelineEditDao().remove(kind, refId) }
    }

    /** You say how you went on a journey the phone has no trip for; that is saved as a new trip record. */
    fun setUnknownJourney(journey: DayLayout.Travel, mode: String) {
        val from = journey.from ?: return
        val to = journey.to ?: return
        val made = PlaceTrail.journeyTrip(from, to, journey.startMs, journey.endMs, journey.straightLineM, mode)
        viewModelScope.launch { db.tripDao().upsertTrip(made) }
    }

    fun delete(entry: EntryEntity) {
        viewModelScope.launch { dao.delete(entry) }
    }

    fun toggleTodo(todo: TodoEntity) {
        viewModelScope.launch {
            val done = !todo.done
            plan.setTodoDone(todo.id, done, if (done) LocalDateTime.now().toString() else null)
        }
    }
}
