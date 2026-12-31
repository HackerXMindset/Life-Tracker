package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/**
 * Works out a day of [DeviceDay] the way the Timeline does: your changes (moved, hidden, joined) are applied, and what you
 * keep off the Timeline or switched off is left out. What you log by hand is not here: it travels with [RowSync].
 */
object PhoneDays {
    /** What the Timeline shows, from your settings. */
    data class Show(
        val usage: Boolean = true,
        val calls: Boolean = true,
        val charging: Boolean = true,
        val health: Boolean = true,
        val places: Boolean = true,
        val trips: Boolean = true,
        val minBlockMs: Long = 0,
        val minTalkMinutes: Int = CallStats.DEFAULT_MIN_TALK_MINUTES,
        val idleGapMs: Long = UsageDays.IDLE_GAP_MS,
    )

    /** The phone's records of one day. */
    class Records(
        val blocks: List<UsageDays.Block> = emptyList(),
        val usageMs: Long = 0,
        val visits: List<PlaceVisitEntity> = emptyList(),
        val placeNames: Map<String, String> = emptyMap(),
        val trips: List<TripEntity> = emptyList(),
        val calls: List<CallEntity> = emptyList(),
        val charges: List<ChargeSessionEntity> = emptyList(),
        val sleep: SleepNightEntity? = null,
        val naps: List<HcTimeline.Nap> = emptyList(),
        val workouts: List<HcTimeline.Workout> = emptyList(),
        val steps: Int = 0,
        val focus: List<FocusSessionEntity> = emptyList(),
        val edits: Map<String, TimelineEditEntity> = emptyMap(),
        val activityNames: Map<String, String> = emptyMap(),
    )

    fun show(context: Context): Show {
        fun on(f: Feature) = Features.isOn(context, f)
        val usage = UsageSettings(context)
        val places = PlacesSettings(context)
        val calls = CallsSettings(context)
        return Show(
            usage = on(Feature.PHONE_USAGE) && usage.showOnTimeline,
            calls = on(Feature.CALLS) && calls.showOnTimeline,
            charging = on(Feature.CHARGING) && ChargeSettings(context).showOnTimeline,
            health = on(Feature.STEPS_SLEEP) && HealthSettings(context).showOnTimeline,
            places = on(Feature.PLACES) && places.showOnTimeline,
            trips = on(Feature.PLACES) && places.showTripsOnTimeline,
            minBlockMs = usage.minBlockMinutes * 60_000L,
            minTalkMinutes = calls.minTalkMinutes,
            idleGapMs = if (TimelineSettings(context).groupRepeatedOpens) UsageDays.IDLE_GAP_MS else 0L,
        )
    }

    suspend fun read(db: AppDatabase, date: LocalDate, zone: ZoneId, show: Show, nowMs: Long): Records {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val usage = if (!show.usage) null else {
            val dao = db.usageDao()
            UsageDays.build(
                dao.sessionsBetween(start, end).first(), dao.observeApps().first().associateBy { it.pkg }, start, end,
                idleGapMs = show.idleGapMs, combos = dao.observeCombos().first().map { it.toCombo() },
            )
        }
        val health = if (show.health) db.hcDao() else null
        val kinds = health?.summary()?.first()?.map { it.type }?.toSet().orEmpty()
        return Records(
            blocks = usage?.blocks.orEmpty(),
            usageMs = usage?.totalMs ?: 0L,
            visits = if (!show.places) emptyList() else db.placeDao().visitsBetween(start, end).first()
                .filter { !it.ignored && PlaceRules.lengthMs(it, nowMs) >= PlaceRules.MIN_STAY_MS },
            placeNames = db.placeDao().observePlaces().first().associate { it.id to it.name },
            trips = if (!show.trips) emptyList() else db.tripDao().tripsBetween(start, end).first().filter { it.startMs in start until end },
            calls = if (!show.calls) emptyList() else db.callDao().callsBetween(start, end).first(),
            charges = if (!show.charging) emptyList() else db.chargeDao().sessionsBetween(start, end).first().filter { it.startMs in start until end },
            sleep = if (health == null) null else db.sleepDao().observeNight(date.toString()).first(),
            naps = if (health == null || "SleepSessionRecord" !in kinds) emptyList() else HcTimeline.napsBetween(health, start, end),
            workouts = if (health == null || "ExerciseSessionRecord" !in kinds) emptyList() else HcTimeline.workoutsBetween(health, start, end),
            steps = if (health == null) 0 else db.stepDao().observeDay(date.toString()).first()?.steps ?: 0,
            focus = db.focusDao().observeAll().first().filter { it.startedAtMs in start until end },
            edits = db.timelineEditDao().observeAll().first().associateBy { it.key },
            activityNames = db.activityDao().observeAll().first().associate { it.id to it.name },
        )
    }

    fun build(date: LocalDate, zone: ZoneId, r: Records, show: Show, nowMs: Long): DeviceDay {
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rows = ArrayList<DayRow>()

        // What you changed is laid over the record; what you hid is not sent. A row is cut to the day.
        fun add(kind: String, editKind: String?, ref: String, from: Long, to: Long, title: String, detail: String) {
            val edit = editKind?.let { r.edits[TimelineEdits.key(it, ref)] }
            if (TimelineEdits.isHidden(edit)) return
            val (s, e) = TimelineEdits.times(from, to, edit)
            val start = maxOf(s, dayStart)
            val end = minOf(e, dayEnd)
            if (start >= dayEnd || end < start) return
            val category = TimelineEdits.category(edit)?.let { r.activityNames[it] }
            rows += DayRow(start, end, kind, title, listOfNotNull(category, detail.takeIf { it.isNotBlank() }).joinToString(" · "))
        }

        if (show.places) for (v in r.visits) {
            val name = r.placeNames[v.placeId]?.takeIf { it.isNotBlank() } ?: "Unnamed place"
            add("place", TimelineEdits.VISIT, v.id, v.startMs, if (v.ongoing) maxOf(nowMs, v.startMs) else v.endMs, name, "")
        }
        val overlay = HcTimeline.overlay(r.trips, r.workouts)
        if (show.trips) for (t in overlay.trips) {
            add("trip", TimelineEdits.TRIP, t.id, t.startMs, t.endMs, TripModes.title(t), if (t.distanceM > 0) TripRules.distanceText(t.distanceM) else "")
        }
        if (show.calls) for (c in r.calls.filter { CallStats.shownOnTimeline(it, show.minTalkMinutes) }) {
            add("call", TimelineEdits.CALL, c.id, c.startMs, c.startMs + c.durationSec * 1000L, CallStats.title(c), CallStats.detail(c))
        }
        if (show.charging) for (c in r.charges) {
            add("charge", TimelineEdits.CHARGE, c.id, c.startMs, if (c.ongoing) maxOf(nowMs, c.startMs) else c.endMs, "Charging", "${c.startLevel}% to ${c.endLevel}%")
        }
        if (show.health) {
            r.sleep?.takeIf { it.source != SleepStats.SKIPPED }?.let {
                add("sleep", TimelineEdits.SLEEP, it.date, it.startMs, it.endMs, "Sleep", it.detail)
            }
            for (n in r.naps) add("nap", null, "", n.startMs, n.endMs, "Nap", "${n.asleepMin} min asleep")
            for (w in overlay.shown) {
                add("workout", null, "", w.startMs, w.endMs, w.title, w.distanceM?.let { TripRules.distanceText(it.toInt()) }.orEmpty())
            }
        }
        for (f in r.focus) {
            add("focus", null, "", f.startedAtMs, f.startedAtMs + f.seconds * 1000L, f.label.ifBlank { "Focus session" }, "${f.seconds / 60} min")
        }
        var usageShown = 0L
        if (show.usage) {
            // Periods you joined into the one before are folded into it, as on the Timeline.
            val joined = HashMap<String, MutableList<UsageDays.Block>>()
            val own = r.blocks.filter { b ->
                val keeper = PhoneJoin.keeperOf(r.edits[TimelineEdits.key(TimelineEdits.APP, TimelineEdits.appRef(b.pkg, b.refStartMs))])
                if (keeper != null) joined.getOrPut(keeper) { ArrayList() } += b
                keeper == null
            }
            val refs = own.map { TimelineEdits.appRef(it.pkg, it.refStartMs) }.toSet()
            val blocks = own.map { b ->
                val folded = joined[TimelineEdits.appRef(b.pkg, b.refStartMs)]
                if (folded == null) b else PhoneJoin.merge(b, folded.sortedBy { it.startMs })
            } + joined.filterKeys { it !in refs }.values.flatten()
            usageShown = r.usageMs
            for (b in blocks) {
                if (b.activeMs < show.minBlockMs) continue
                val minutes = b.activeMs / 60_000L
                val linked = r.activityNames[b.activityId]
                val used = listOfNotNull(linked, if (minutes < 1) "under a minute on screen" else "$minutes min on screen").joinToString(" · ")
                val edit = r.edits[TimelineEdits.key(TimelineEdits.APP, TimelineEdits.appRef(b.pkg, b.refStartMs))]
                // A category you chose for this period replaces the app's own.
                add("app", TimelineEdits.APP, TimelineEdits.appRef(b.pkg, b.refStartMs), b.startMs, b.endMs, b.label,
                    if (TimelineEdits.category(edit) != null) "${minutes} min on screen" else used)
            }
        }
        rows.sortWith(compareBy({ it.startMs }, { it.endMs }, { it.kind }, { it.title }))
        return DeviceDay(date.toString(), if (show.health) r.steps else 0, (usageShown / 60_000L).toInt(), rows)
    }
}
