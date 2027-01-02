package com.lifetracker.app.habits

import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.data.FocusTimer
import com.lifetracker.app.data.HabitNotes
import com.lifetracker.app.data.HabitOrder
import com.lifetracker.app.data.HabitPauses
import com.lifetracker.app.data.NoteEntity
import org.json.JSONObject
import com.lifetracker.app.data.CategoryEntity
import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.FocusCredit
import com.lifetracker.app.data.HabitCalendar
import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitRules
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.HabitStep
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.HabitTicks
import com.lifetracker.app.data.PlanDao
import com.lifetracker.app.data.TodayProgress
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Everything one Classic card shows. */
data class HabitCard(
    val habit: HabitEntity,
    val rules: HabitRules,
    val streakText: String,
    val consistency: Int,
    val todayCount: Double,
    val doneToday: Boolean,
    val paused: Boolean,
    val lastCheck: String,
    val weekTotal: Double,
    val monthTotal: Double,
    val steps: List<HabitStep>,
    val tickedToday: Set<String>,
)

data class Board(val today: LocalDate, val cards: List<HabitCard>, val progress: TodayProgress, val archived: List<HabitEntity>)

/** One day of one habit as it was before a change, so the change can be taken back exactly. */
data class DayChange(val habit: HabitEntity, val date: LocalDate, val before: CompletionEntity?)

/** What a click on a day did: a [change] that can be undone, or a [refusal] in words. */
data class Tapped(val change: DayChange? = null, val refusal: String? = null)

/** The habits of the PC: the phone's tables and the phone's own rules (the mirrored `Habit*.kt` files). */
class HabitBoard(
    private val dao: HabitDao,
    private val planDao: PlanDao,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val newId: () -> String = HabitEditor::newId,
) {
    fun today(): LocalDate = now().toLocalDate()

    /** The cards, again after every change and when the date moves on. */
    fun watch(): Flow<Board> {
        val days = flow {
            while (true) {
                emit(today())
                delay(30_000)
            }
        }.distinctUntilChanged()
        return combine(days, dao.observeHabits(), dao.observeCompletions()) { day, habits, completions -> build(day, habits, completions) }
            .flowOn(Dispatchers.Default)
    }

    private fun build(today: LocalDate, habits: List<HabitEntity>, completions: List<CompletionEntity>): Board {
        val byHabit = completions.groupBy { it.habitId }
        val cards = habits.filter { !it.archived }.map { habit ->
            val record = HabitRecord.of(habit, byHabit[habit.id].orEmpty(), today)
            val rules = record.rules
            val counts = record.counts
            val steps = record.steps
            val ticked = record.ticked
            HabitCard(
                habit = habit,
                rules = rules,
                streakText = HabitCalendar.streakText(rules.currentStreak(), HabitPlan.fromRaw(habit.raw).interval),
                consistency = rules.consistency(),
                todayCount = counts[today] ?: 0.0,
                doneToday = !rules.tracking && (rules.isCompleted(today) || rules.isCovered(today)),
                paused = rules.isPaused(today),
                lastCheck = if (rules.tracking) HabitTicks.lastCheckText(rules.lastCheck(), today) else "",
                weekTotal = rules.weekTotal(),
                monthTotal = rules.monthTotal(),
                steps = steps,
                tickedToday = ticked[today].orEmpty(),
            )
        }
        val progress = HabitCalendar.todayProgress(cards.map { it.rules }, today)
        return Board(today, cards, progress, habits.filter { it.archived })
    }

    private fun minuteFor(date: LocalDate): Int? = if (date != today()) null else now().let { it.hour * 60 + it.minute }

    private fun stepOf(habit: HabitEntity): Double = if (habit.kind == HabitStats.KIND_COUNTED) habit.step else 1.0

    /**
     * A click on a day, as on the phone: counted and tracking habits add one step, a checklist ticks or clears all of it,
     * everything else is ticked or cleared. Days that have not come yet do nothing.
     */
    suspend fun tap(habit: HabitEntity, date: LocalDate): Tapped {
        if (date.isAfter(today())) return Tapped()
        val key = date.toString()
        val existing = dao.completion(habit.id, key)
        val steps = if (HabitSteps.isChecklist(habit)) HabitSteps.read(habit.raw) else emptyList()
        val next = when {
            steps.isNotEmpty() -> HabitSteps.toggleAll(existing, habit.id, key, habit, steps, minuteFor(date))
            habit.kind == HabitStats.KIND_COUNTED || HabitRules.isTracking(habit) ->
                HabitTicks.add(existing, habit.id, key, stepOf(habit), minuteFor(date))
            existing != null -> null
            FocusCredit.needsFocusSession(habit) ->
                return Tapped(refusal = "${habit.name} can only be completed with a focus session, so press Focus under More on its card.")
            else -> {
                val amount = if (habit.kind == HabitStats.KIND_RELAPSE) 1.0 else maxOf(1.0, habit.target)
                HabitTicks.add(null, habit.id, key, amount, minuteFor(date))
            }
        }
        write(habit.id, key, next)
        return Tapped(DayChange(habit, date, existing))
    }

    /** Ticks or unticks one step of a checklist habit today. */
    suspend fun tapStep(habit: HabitEntity, stepId: String): Tapped {
        val date = today()
        val key = date.toString()
        val existing = dao.completion(habit.id, key)
        write(habit.id, key, HabitSteps.toggle(existing, habit.id, key, stepId, HabitSteps.read(habit.raw), minuteFor(date)))
        return Tapped(DayChange(habit, date, existing))
    }

    suspend fun putBack(change: DayChange) = write(change.habit.id, change.date.toString(), change.before)

    private suspend fun write(habitId: String, date: String, day: CompletionEntity?) {
        if (day == null) dao.deleteCompletion(habitId, date) else dao.upsertCompletion(day)
    }

    /** Pauses from today with no end, or resumes. Returns the record as it was, for [undoRecord]. */
    suspend fun setPaused(habit: HabitEntity, on: Boolean): String = changeRecord(habit) { HabitPauses.setPaused(it, on, today()) }

    /** Pauses from today for [days] days. */
    suspend fun pauseFor(habit: HabitEntity, days: Int): String = changeRecord(habit) { HabitPauses.pauseFor(it, days, today()) }

    /** Pauses one day, or brings it back. */
    suspend fun togglePauseDay(habit: HabitEntity, date: LocalDate): String = changeRecord(habit) { HabitPauses.toggleDay(it, date, today()) }

    /** The weekdays (1 = Monday to 7 = Sunday) that never count. */
    suspend fun setRestDays(habit: HabitEntity, days: Collection<Int>): String = changeRecord(habit) { HabitPauses.setRestDays(it, days) }

    /** Why a day was missed. A blank reason removes it. */
    suspend fun setMissReason(habit: HabitEntity, date: LocalDate, reason: String?) {
        dao.upsertHabit(HabitEditor.withMissReason(dao.habit(habit.id) ?: habit, date, reason))
    }

    /** Puts one part of the record ([key]) back as it was in [before], leaving later changes to the rest alone. */
    suspend fun undoRecord(habitId: String, key: String, before: String) {
        val current = dao.habit(habitId) ?: return
        val now = JSONObject(current.raw)
        val was = JSONObject(before)
        if (was.has(key)) now.put(key, was.get(key)) else now.remove(key)
        dao.upsertHabit(current.copy(raw = now.toString()))
    }

    private suspend fun changeRecord(habit: HabitEntity, change: (String) -> String): String {
        val current = dao.habit(habit.id) ?: habit
        dao.upsertHabit(current.copy(raw = change(current.raw)))
        return current.raw
    }

    /** Replaces a day's total (counted habits). Zero or less clears the day. */
    suspend fun setAmount(habit: HabitEntity, date: LocalDate, amount: Double): Tapped {
        if (date.isAfter(today())) return Tapped()
        val key = date.toString()
        val existing = dao.completion(habit.id, key)
        write(habit.id, key, HabitTicks.withTotal(existing, habit.id, key, amount, minuteFor(date)))
        return Tapped(change = DayChange(habit, date, existing))
    }

    /** Removes what a day records. Nothing to undo when it records nothing. */
    suspend fun clearDay(habit: HabitEntity, date: LocalDate): Tapped {
        val key = date.toString()
        val existing = dao.completion(habit.id, key) ?: return Tapped()
        dao.deleteCompletion(habit.id, key)
        return Tapped(change = DayChange(habit, date, existing))
    }

    fun watchNotes(): Flow<List<NoteEntity>> = planDao.observeNotes()

    /** False when there is nothing written. */
    suspend fun addNote(habit: HabitEntity, date: LocalDate, text: String): Boolean {
        val note = HabitNotes.create(newId(), habit.id, date, text, now()) ?: return false
        planDao.upsertNote(note)
        return true
    }

    /** New words for a note. An edit never leaves a note empty. */
    suspend fun editNote(note: NoteEntity, text: String): Boolean {
        val changed = HabitNotes.edited(planDao.note(note.id) ?: note, text) ?: return false
        planDao.upsertNote(changed)
        return true
    }

    /** Remembers the lengths last used to focus on this habit, as the phone does. */
    suspend fun rememberFocus(habit: HabitEntity, minutes: Int, breakMinutes: Int) {
        dao.upsertHabit(FocusCredit.withSetup(dao.habit(habit.id) ?: habit, minutes, breakMinutes))
    }

    /** What a kept focus session does for its habit: ticks it, or adds the minutes. The rule is the phone's. */
    suspend fun credit(session: FocusSessionData) {
        if (session.habitId.isBlank()) return
        for (piece in FocusTimer.split(session)) {
            val habit = dao.habit(piece.habitId) ?: return
            val today = today()
            val done = habit.kind == HabitStats.KIND_YES_NO && HabitRecord.of(habit, dao.completionsOf(habit.id), today).rules.let {
                !it.tracking && (it.isCompleted(today) || it.isCovered(today))
            }
            when (val credit = FocusCredit.decide(habit, piece, alreadyCounted = false, doneToday = done)) {
                is FocusCredit.Credit.Tick -> {
                    val key = today.toString()
                    dao.upsertCompletion(HabitTicks.add(dao.completion(habit.id, key), habit.id, key, credit.amount, minuteFor(today)))
                }
                is FocusCredit.Credit.Minutes -> {
                    val key = FocusCredit.dayOf(piece).toString()
                    dao.upsertCompletion(HabitTicks.add(dao.completion(habit.id, key), habit.id, key, credit.minutes, null))
                }
                FocusCredit.Credit.None -> Unit
            }
        }
    }

    /** Saves a new habit ([existing] null) or the changes to one. Returns what is wrong with the form, or null. */
    suspend fun save(form: HabitForm, existing: HabitEntity?): String? {
        HabitEditor.validate(form)?.let { return it }
        // The newest stored record, so nothing changed since the form was opened is lost.
        val stored = existing?.let { dao.habit(it.id) ?: it }
        val id = stored?.id ?: newId()
        val order = stored?.sortOrder ?: (dao.maxHabitOrder() + 1)
        val habit = HabitEditor.build(form, stored, id, order, today(), now())
        val known = dao.allCategories()
        if (habit.category.isNotEmpty() && known.none { it.name == habit.category }) {
            dao.upsertCategories(listOf(CategoryEntity(newId(), habit.category, habit.color, (known.maxOfOrNull { it.sortOrder } ?: -1) + 1)))
        }
        dao.upsertHabit(habit)
        return null
    }

    suspend fun setArchived(habit: HabitEntity, archived: Boolean) =
        dao.upsertHabit(HabitEditor.withArchived(dao.habit(habit.id) ?: habit, archived, now()))

    /**
     * Puts a habit at place [to] (0 is the top) among the habits shown; archived ones keep theirs. The order is the
     * habits' own, as on the phone, so it syncs. Returns the place it had, for taking back, or null when nothing moved.
     */
    suspend fun place(habit: HabitEntity, to: Int): Int? {
        val live = dao.allHabits().filter { it.deletedAt == 0L }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
        val hidden = live.filter { it.archived }.map { it.id }.toSet()
        var ids = live.map { it.id }
        val shown = ids.filter { it !in hidden }
        val from = shown.indexOf(habit.id)
        if (from < 0) return null
        val want = to.coerceIn(0, shown.lastIndex)
        if (want == from) return null
        repeat(abs(want - from)) { ids = HabitOrder.move(ids, habit.id, want - from, hidden) }
        val byId = live.associateBy { it.id }
        dao.upsertHabits(
            ids.mapIndexedNotNull { index, id -> byId.getValue(id).takeIf { it.sortOrder != index }?.let { HabitOrder.withOrder(it, index) } },
        )
        return from
    }

    /** Hidden with its notes, never erased, as on the phone. Returns the time of the deletion, for [restore]. */
    suspend fun delete(habit: HabitEntity): Long {
        val at = now().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        dao.setHabitDeleted(habit.id, at)
        planDao.deleteNotesOfHabit(habit.id, at)
        return at
    }

    suspend fun restore(habit: HabitEntity, deletedAt: Long) {
        dao.setHabitDeleted(habit.id, 0L)
        planDao.restoreNotesOfHabit(habit.id, deletedAt)
    }
}
