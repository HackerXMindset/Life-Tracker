package com.lifetracker.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifetracker.app.data.ActivityStats
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.RecapMath
import com.lifetracker.app.data.RecapMath.Metric
import com.lifetracker.app.data.TimelineSettings
import com.lifetracker.app.data.UsageDays
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Loads the 14 days up to [anchor] (a week to show and the week before it to compare with) for the Recap. */
class RecapViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val anchorDate = MutableStateFlow(LocalDate.now())
    private val tick = MutableStateFlow(0)

    /** The last day the recap covers (the day itself, or the last day of the week). */
    val anchor: StateFlow<LocalDate> = anchorDate

    fun setAnchor(date: LocalDate) {
        anchorDate.value = date
    }

    /** Called when the Recap is shown, so it picks up what was logged since. */
    fun reload() {
        tick.value = tick.value + 1
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val days: StateFlow<List<RecapMath.Day>> = combine(anchorDate, tick) { a, _ -> a }
        .flatMapLatest { a -> flow { emit(load(a)) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private suspend fun load(anchor: LocalDate): List<RecapMath.Day> {
        val zone = ZoneId.systemDefault()
        val first = anchor.minusDays(13)
        val from = first.toString()
        val to = anchor.toString()
        val startMs = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = anchor.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val steps = db.stepDao().daysBetween(from, to).first().associateBy { it.date }
        val sleeps = db.sleepDao().nightsBetween(from, to).first().associateBy { it.date }
        val calls = db.callDao().callsBetween(startMs, endMs).first()
            .groupBy { java.time.Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate().toString() }
        val money = db.moneyDao().entriesBetween(from, anchor.plusDays(1).toString()).first()
            .filter { it.kind == KIND_EXPENSE }.groupBy { it.date }
        val meals = db.foodDao().mealsBetweenOnce(from, to).groupBy { it.date }
        val entries = db.entryDao().between(from, to).groupBy { it.date }
        val sessions = db.usageDao().sessionsOnce(startMs, endMs)
        val apps = db.usageDao().allApps().associateBy { it.pkg }
        val combos = db.usageDao().allCombos().map { it.toCombo() }
        val idleGap = if (TimelineSettings(getApplication<Application>()).groupRepeatedOpens) UsageDays.IDLE_GAP_MS else 0L

        // A day with nothing logged is not a day of 0: these only count as 0 when something else of the kind was logged in the window.
        val anySpend = money.isNotEmpty()
        val anyCalls = calls.isNotEmpty()
        val anyStudy = sessions.isNotEmpty() || entries.isNotEmpty()

        return (0..13).map { i ->
            val date = first.plusDays(i.toLong())
            val key = date.toString()
            val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val usage = UsageDays.build(
                sessions.filter { it.endMs > dayStart && it.startMs < dayEnd }, apps, dayStart, dayEnd, idleGapMs = idleGap, combos = combos,
            )
            val values = mutableMapOf<Metric, Double>()
            if (anyStudy) {
                val study = (ActivityStats.minutesByActivity(entries[key].orEmpty())[STUDY_ID] ?: 0) + (usage.minutesByActivity[STUDY_ID] ?: 0)
                values[Metric.STUDIED] = study.toDouble()
            }
            val phone = (usage.totalMs / 60_000L).toDouble()
            if (phone > 0) values[Metric.PHONE] = phone
            sleeps[key]?.let { n -> ((n.endMs - n.startMs) / 60_000L).takeIf { it > 0 }?.let { values[Metric.SLEEP] = it.toDouble() } }
            steps[key]?.steps?.takeIf { it > 0 }?.let { values[Metric.STEPS] = it.toDouble() }
            if (anySpend) values[Metric.SPENT] = money[key].orEmpty().sumOf { it.amount }
            meals[key]?.sumOf { it.kcal }?.takeIf { it > 0 }?.let { values[Metric.FOOD] = it }
            if (anyCalls) values[Metric.CALLS] = (calls[key]?.size ?: 0).toDouble()
            RecapMath.Day(date, values)
        }
    }

    private companion object {
        const val STUDY_ID = "Study"
    }
}
