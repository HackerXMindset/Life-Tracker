package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.first

/**
 * What the assistant can read beyond its small snapshot: steps, sleep, phone use, calls, charging, places, trips, Rules, place goals, body,
 * focus, a whole day, and the analysis of any metrics together. Every report is worked out here from the app's own tables.
 */
object AgentSenses {
    val KINDS = setOf("steps", "sleep", "phone", "calls", "charging", "places", "trips", "rules", "goals", "body", "focus", "health", "series", "day")

    /** The metrics a "series" lookup (analysis) can take, for the prompt. */
    const val METRIC_HELP =
        "steps, sleep_h, screen_h, app:<app name>, calls, call_min, charge_h, spent, earned, category:<expense category>, kcal, protein, carbs, fat, " +
            "water_ml, weight_kg, focus_min, habit:<habit name>, activity:<timeline activity>, place:<place name>, trip_km, trips, " +
            "hr_avg, hr_resting, hrv, spo2, workout_min, active_kcal (the last six come from your band)"

    private fun zone(): ZoneId = ZoneId.systemDefault()
    private fun hours(ms: Long): Double = ms / 3_600_000.0
    private fun f(n: Double): String = AgentAnalysis.fmt(n)

    private class Period(val from: LocalDate, val to: LocalDate, val fromMs: Long, val toMs: Long) {
        /** The last day that can have data (not in the future). */
        val last: LocalDate get() = if (to.isAfter(LocalDate.now())) LocalDate.now() else to
    }

    private fun period(from: String, to: String): Period {
        val a = LocalDate.parse(from)
        val b = LocalDate.parse(to)
        val z = zone()
        return Period(a, b, a.atStartOfDay(z).toInstant().toEpochMilli(), b.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli())
    }

    /** The area a metric belongs to (so a switched-off area stays closed to analysis too). */
    fun areaOfMetric(key: String): AgentArea? {
        val k = key.trim().lowercase(Locale.ROOT)
        return when {
            k in setOf("steps", "sleep_h", "screen_h", "calls", "call_min", "charge_h") || k in AgentHealth.SERIES || k.startsWith("app:") -> AgentArea.DEVICE
            k in setOf("trip_km", "trips") || k.startsWith("place:") -> AgentArea.PLACES
            k in setOf("spent", "earned") || k.startsWith("category:") -> AgentArea.MONEY
            k in setOf("kcal", "protein", "carbs", "fat", "water_ml", "weight_kg") -> AgentArea.FOOD
            k == "focus_min" || k.startsWith("habit:") -> AgentArea.HABITS
            k.startsWith("activity:") -> AgentArea.TIMELINE
            else -> null
        }
    }

    private fun arg(key: String) = key.substringAfter(':', "").trim()

    private fun inDays(date: String, p: Period) = date >= p.from.toString() && date <= p.to.toString()

    /** One metric as a daily series, or a sentence saying why not. */
    private suspend fun metric(context: Context, key: String, p: Period): Pair<AgentAnalysis.Series?, String?> {
        val k = key.trim().lowercase(Locale.ROOT)
        val area = areaOfMetric(k) ?: return null to "\"$key\" is not a metric I know. The ones I know: $METRIC_HELP."
        if (!AgentVisibility.isOn(context, area)) return null to AgentVisibility.offMessage(area)
        val db = AppDatabase.get(context)
        val z = zone()
        fun series(name: String, unit: String, values: Map<String, Double>, zero: Boolean = false) =
            AgentAnalysis.Series(name, unit, if (zero) AgentAnalysis.zeroFill(values, p.from, p.last) else values) to null

        return when {
            k in AgentHealth.SERIES -> series(k, AgentHealth.SERIES.getValue(k).unit, AgentHealth.series(context, k, p.from, p.to))
            k == "steps" -> series("steps", "steps", db.stepDao().allDays().filter { inDays(it.date, p) && it.steps > 0 }.associate { it.date to it.steps.toDouble() })
            k == "sleep_h" -> series(
                "sleep_h", "h",
                db.sleepDao().allNights().filter { inDays(it.date, p) && it.source != SleepStats.SKIPPED && SleepStats.minutes(it) > 0 }.associate { it.date to SleepStats.minutes(it) / 60.0 },
            )
            k == "screen_h" || k.startsWith("app:") -> {
                val sessions = db.usageDao().sessionsOnce(p.fromMs, p.toMs)
                val apps = db.usageDao().allApps()
                val ignored = apps.filter { it.ignored }.map { it.pkg }.toSet()
                val shown = sessions.filter { it.pkg !in ignored }
                val tracked = HashSet<String>()
                val all = HashMap<String, Double>()
                val mine = HashMap<String, Double>()
                val wanted = if (k.startsWith("app:")) {
                    val name = key.trim().substringAfter(':').trim()
                    (AgentRules.match(apps.filter { !it.ignored }, name) { it.label } ?: return null to "There is no app called \"$name\" in the phone usage data.")
                } else null
                for (s in shown) for ((d, ms) in AgentAnalysis.splitByDay(s.startMs, s.endMs, z)) {
                    tracked += d
                    AgentAnalysis.add(all, d, hours(ms))
                    if (wanted != null && s.pkg == wanted.pkg) AgentAnalysis.add(mine, d, hours(ms))
                }
                if (wanted == null) series("screen_h", "h", all.filterKeys { inDays(it, p) })
                else series("app:" + wanted.label, "h", tracked.filter { inDays(it, p) }.associateWith { mine[it] ?: 0.0 })
            }
            k == "calls" || k == "call_min" -> {
                val calls = db.callDao().allCalls().filter { it.startMs >= p.fromMs && it.startMs < p.toMs }
                val m = HashMap<String, Double>()
                for (c in calls) {
                    if (k == "calls") AgentAnalysis.add(m, AgentAnalysis.dateOf(c.startMs, z), 1.0)
                    else if (CallStats.connected(c)) AgentAnalysis.add(m, AgentAnalysis.dateOf(c.startMs, z), c.durationSec / 60.0)
                }
                if (k == "calls") series("calls", "calls", m, zero = true) else series("call_min", "min", m, zero = true)
            }
            k == "charge_h" -> {
                val m = HashMap<String, Double>()
                for (c in db.chargeDao().allSessions()) {
                    if (c.endMs <= p.fromMs || c.startMs >= p.toMs) continue
                    for ((d, ms) in AgentAnalysis.splitByDay(c.startMs, maxOf(c.endMs, c.startMs), z)) AgentAnalysis.add(m, d, hours(ms))
                }
                series("charge_h", "h", m.filterKeys { inDays(it, p) }, zero = true)
            }
            k == "spent" || k == "earned" || k.startsWith("category:") -> {
                val dao = db.moneyDao()
                val cats = dao.allCategories().associateBy { it.id }
                val ledger = MoneySettings(context).currentLedger
                val want = if (k.startsWith("category:")) TrackerMigration.fold(arg(key)) else ""
                val m = HashMap<String, Double>()
                for (e in dao.allEntries()) {
                    if (e.ledgerId != ledger || !inDays(e.date, p) || e.kind == KIND_TRANSFER) continue
                    if (k == "earned" && e.kind != KIND_INCOME) continue
                    if (k != "earned" && e.kind != KIND_EXPENSE) continue
                    if (want.isNotEmpty()) {
                        val c = cats[e.categoryId]
                        val parent = c?.parentId?.let { cats[it]?.name }.orEmpty()
                        if (TrackerMigration.fold(c?.name.orEmpty()) != want && TrackerMigration.fold(parent) != want) continue
                    }
                    AgentAnalysis.add(m, e.date, e.amount)
                }
                series(if (want.isEmpty()) k else "spent on " + arg(key), "", m, zero = true)
            }
            k in setOf("kcal", "protein", "carbs", "fat") -> {
                val m = HashMap<String, Double>()
                for (meal in db.foodDao().mealsBetweenOnce(p.from.toString(), p.to.toString())) {
                    AgentAnalysis.add(m, meal.date, when (k) { "kcal" -> meal.kcal; "protein" -> meal.protein; "carbs" -> meal.carbs; else -> meal.fat })
                }
                series(k, if (k == "kcal") "kcal" else "g", m)
            }
            k == "water_ml" -> series("water_ml", "ml", db.foodDao().allWater().filter { inDays(it.date, p) && it.ml > 0 }.associate { it.date to it.ml.toDouble() })
            k == "weight_kg" -> series("weight_kg", "kg", db.foodExtrasDao().allWeights().filter { inDays(it.date, p) }.associate { it.date to it.kg })
            k == "focus_min" -> {
                val m = HashMap<String, Double>()
                for (s in db.focusDao().all()) {
                    if (s.startedAtMs < p.fromMs || s.startedAtMs >= p.toMs) continue
                    AgentAnalysis.add(m, AgentAnalysis.dateOf(s.startedAtMs, z), s.seconds / 60.0)
                }
                series("focus_min", "min", m, zero = true)
            }
            k.startsWith("habit:") -> {
                val name = arg(key)
                val habits = db.habitDao().allHabits().filter { it.deletedAt == 0L && !it.archived }
                val h = AgentRules.match(habits, name) { it.name } ?: return null to "There is no habit called \"$name\"."
                val m = HashMap<String, Double>()
                for (c in db.habitDao().allCompletions()) if (c.habitId == h.id && inDays(c.date, p) && c.count > 0) m[c.date] = c.count
                series("habit:" + h.name, h.unitLabel, m, zero = true)
            }
            k.startsWith("activity:") -> {
                val name = arg(key)
                val types = db.activityDao().all().filter { !it.archived }
                val t = AgentRules.match(types, name) { it.name } ?: return null to "There is no Timeline activity called \"$name\"."
                val m = HashMap<String, Double>()
                for (e in db.entryDao().between(p.from.toString(), p.to.toString())) {
                    if (e.category == t.id && e.endMinute != null) AgentAnalysis.add(m, e.date, (e.endMinute!! - e.startMinute) / 60.0)
                }
                series("activity:" + t.name, "h", m, zero = true)
            }
            k.startsWith("place:") -> {
                val name = arg(key)
                val places = db.placeDao().allPlaces().filter { it.deletedMs == 0L }
                val place = AgentRules.match(places, name) { it.name } ?: return null to "There is no place called \"$name\"."
                val now = System.currentTimeMillis()
                val m = HashMap<String, Double>()
                for (v in db.placeDao().visitsAround(p.fromMs, p.toMs)) {
                    if (v.placeId != place.id || !PlaceRules.isShown(v, now)) continue
                    for ((d, ms) in AgentAnalysis.splitByDay(v.startMs, v.startMs + PlaceRules.lengthMs(v, now), z)) AgentAnalysis.add(m, d, hours(ms))
                }
                series("place:" + place.name, "h", m.filterKeys { inDays(it, p) }, zero = true)
            }
            k == "trip_km" || k == "trips" -> {
                val m = HashMap<String, Double>()
                for (t in db.tripDao().tripsIn(p.fromMs, p.toMs)) AgentAnalysis.add(m, AgentAnalysis.dateOf(t.startMs, z), if (k == "trips") 1.0 else t.distanceM / 1000.0)
                series(k, if (k == "trips") "trips" else "km", m, zero = true)
            }
            else -> null to "\"$key\" is not a metric I know. The ones I know: $METRIC_HELP."
        }
    }

    /** The analysis of the metrics a "series" lookup named. */
    private suspend fun seriesReport(context: Context, l: AgentLookup): String {
        val keys = l.metrics.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (keys.isEmpty()) return "SERIES: no metrics were named. The ones I know: $METRIC_HELP."
        val p = period(l.from, l.to)
        val got = ArrayList<AgentAnalysis.Series>()
        val notes = ArrayList<String>()
        for (key in keys.take(AgentAnalysis.MAX_METRICS)) {
            val (s, why) = metric(context, key, p)
            if (s != null) got += s else if (why != null) notes += why
        }
        val out = StringBuilder()
        if (got.isNotEmpty()) out.append(AgentAnalysis.report(got, l.from, l.to))
        if (keys.size > AgentAnalysis.MAX_METRICS) notes += "Only the first ${AgentAnalysis.MAX_METRICS} metrics were used."
        notes.forEach { out.append('\n').append(it) }
        return out.toString().trim()
    }

    private suspend fun single(context: Context, key: String, l: AgentLookup): String {
        val (s, why) = metric(context, key, period(l.from, l.to))
        return if (s != null) AgentAnalysis.report(listOf(s), l.from, l.to) else why.orEmpty()
    }

    private fun clock(minuteOfDay: Int): String = LocalTime.of(((minuteOfDay % 1440) + 1440) % 1440 / 60, ((minuteOfDay % 1440) + 1440) % 1440 % 60).toString()

    /** The average of times that wrap midnight (bedtimes), as a clock time: measured from [origin] minutes after midnight. */
    fun averageClock(minutes: List<Int>, origin: Int): Int {
        if (minutes.isEmpty()) return 0
        val shifted = minutes.map { ((it - origin) % 1440 + 1440) % 1440 }
        return ((shifted.average().toInt() + origin) % 1440 + 1440) % 1440
    }

    private suspend fun sleepReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val z = zone()
        val nights = AppDatabase.get(context).sleepDao().allNights().filter { inDays(it.date, p) && it.source != SleepStats.SKIPPED && SleepStats.minutes(it) > 0 }
        val out = StringBuilder(single(context, "sleep_h", l))
        if (nights.isNotEmpty()) {
            val bed = nights.map { java.time.Instant.ofEpochMilli(it.startMs).atZone(z).toLocalTime().let { t -> t.hour * 60 + t.minute } }
            val wake = nights.map { java.time.Instant.ofEpochMilli(it.endMs).atZone(z).toLocalTime().let { t -> t.hour * 60 + t.minute } }
            out.append("\nUsual bedtime ${clock(averageClock(bed, 12 * 60))}, usual wake-up ${clock(averageClock(wake, 0))}.")
            val bySource = nights.groupBy { SleepStats.label(it.source).ifEmpty { it.source } }.entries.joinToString(", ") { "${it.key} ${it.value.size}" }
            out.append(" Nights by source: $bySource.")
        }
        return out.toString()
    }

    private suspend fun phoneReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val db = AppDatabase.get(context)
        val apps = db.usageDao().allApps()
        val ignored = apps.filter { it.ignored }.map { it.pkg }.toSet()
        val label = apps.associate { it.pkg to it.label.ifBlank { it.pkg } }
        val sessions = db.usageDao().sessionsOnce(p.fromMs, p.toMs).filter { it.pkg !in ignored }
        val out = StringBuilder(single(context, "screen_h", l))
        if (sessions.isNotEmpty()) {
            val byApp = HashMap<String, Long>()
            val opens = HashMap<String, Int>()
            for (s in sessions) {
                val ms = (minOf(s.endMs, p.toMs) - maxOf(s.startMs, p.fromMs)).coerceAtLeast(0)
                byApp[s.pkg] = (byApp[s.pkg] ?: 0L) + ms
                opens[s.pkg] = (opens[s.pkg] ?: 0) + 1
            }
            out.append("\nTop apps (hours, sessions): ").append(byApp.entries.sortedByDescending { it.value }.take(15).joinToString(", ") { "${label[it.key] ?: it.key} ${f(hours(it.value))} h (${opens[it.key]})" })
            val longest = sessions.maxByOrNull { it.endMs - it.startMs }!!
            out.append("\nLongest single stretch: ${label[longest.pkg] ?: longest.pkg}, ${f((longest.endMs - longest.startMs) / 60_000.0)} min on ${EntryFilter.shortDate(AgentAnalysis.dateOf(longest.startMs, zone()))}.")
        }
        return out.toString()
    }

    private fun callType(t: Int): String = when (t) {
        CallStats.INCOMING -> "incoming"; CallStats.OUTGOING -> "outgoing"; CallStats.MISSED -> "missed"; CallStats.VOICEMAIL -> "voicemail"
        CallStats.DECLINED -> "declined"; CallStats.BLOCKED -> "blocked"; else -> "answered elsewhere"
    }

    private suspend fun callsReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val calls = AppDatabase.get(context).callDao().allCalls().filter { it.startMs >= p.fromMs && it.startMs < p.toMs }
        if (calls.isEmpty()) return "CALLS ${l.from} to ${l.to}: none."
        val talked = calls.filter { CallStats.connected(it) }
        val out = StringBuilder("CALLS ${l.from} to ${l.to}: ${calls.size} calls, ${talked.size} talked on for ${f(talked.sumOf { it.durationSec } / 60.0)} min in total.\n")
        out.append("By type: ").append(calls.groupBy { callType(it.type) }.entries.sortedByDescending { it.value.size }.joinToString(", ") { "${it.key} ${it.value.size}" }).append('\n')
        val people = calls.groupBy { CallStats.who(it) }.entries.sortedByDescending { it.value.size }.take(10)
        out.append("Most calls with: ").append(people.joinToString("; ") { (who, list) -> "$who ${list.size} calls, ${f(list.filter { CallStats.connected(it) }.sumOf { it.durationSec } / 60.0)} min" }).append('\n')
        val missed = calls.filter { it.type == CallStats.MISSED }.groupBy { CallStats.who(it) }.entries.sortedByDescending { it.value.size }.take(5)
        if (missed.isNotEmpty()) out.append("Missed most from: ").append(missed.joinToString(", ") { "${it.key} ${it.value.size}" }).append('\n')
        out.append(single(context, "calls", l))
        return out.toString().trim()
    }

    private suspend fun chargingReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val z = zone()
        val list = AppDatabase.get(context).chargeDao().allSessions().filter { it.endMs > p.fromMs && it.startMs < p.toMs }
        if (list.isEmpty()) return "CHARGING ${l.from} to ${l.to}: no sessions."
        val done = list.filter { !it.ongoing }
        val out = StringBuilder("CHARGING ${l.from} to ${l.to}: ${list.size} sessions")
        if (done.isNotEmpty()) {
            out.append(", average ${f(done.map { (it.endMs - it.startMs) / 3_600_000.0 }.average())} h, from ${f(done.map { it.startLevel.toDouble() }.average())}% to ${f(done.map { it.endLevel.toDouble() }.average())}% on average")
        }
        out.append(".\n")
        val bySource = list.groupBy { ChargeStats.sourceLabel(it.source).ifEmpty { "not said" } }.entries.joinToString(", ") { "${it.key} ${it.value.size}" }
        out.append("By charger: $bySource\nLatest: ")
        out.append(list.sortedByDescending { it.startMs }.take(8).joinToString("; ") { s ->
            val st = java.time.Instant.ofEpochMilli(s.startMs).atZone(z)
            "${EntryFilter.shortDate(st.toLocalDate().toString())} ${st.toLocalTime().withSecond(0).withNano(0)} ${s.startLevel}%→${s.endLevel}%"
        })
        return out.toString()
    }

    private suspend fun placesReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val db = AppDatabase.get(context)
        val z = zone()
        val now = System.currentTimeMillis()
        val places = db.placeDao().allPlaces().associateBy { it.id }
        val visits = db.placeDao().visitsAround(p.fromMs, p.toMs)
        val totals = PlaceRules.totals(visits, p.fromMs, p.toMs, now)
        if (totals.isEmpty()) return "PLACES ${l.from} to ${l.to}: no visits to named places."
        val out = StringBuilder("PLACES ${l.from} to ${l.to}: time at your places (hours, visits)\n")
        totals.take(15).forEach { out.append("- ${places[it.placeId]?.name ?: "A deleted place"}: ${f(hours(it.ms))} h, ${it.visits} visits\n") }
        out.append("Latest visits:\n")
        visits.filter { PlaceRules.isShown(it, now) }.sortedByDescending { it.startMs }.take(15).forEach { v ->
            val s = java.time.Instant.ofEpochMilli(v.startMs).atZone(z)
            out.append("- ${places[v.placeId]?.name ?: "A deleted place"} ${EntryFilter.shortDate(s.toLocalDate().toString())} ${s.toLocalTime().withSecond(0).withNano(0)}, ${f(PlaceRules.lengthMs(v, now) / 60_000.0)} min${if (v.ongoing) " (still there)" else ""}\n")
        }
        return out.toString().trim()
    }

    private suspend fun tripsReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val db = AppDatabase.get(context)
        val z = zone()
        val places = db.placeDao().allPlaces().associate { it.id to it.name }
        val trips = db.tripDao().tripsIn(p.fromMs, p.toMs)
        if (trips.isEmpty()) return "TRIPS ${l.from} to ${l.to}: none."
        val out = StringBuilder("TRIPS ${l.from} to ${l.to}: ${trips.size} trips, ${f(trips.sumOf { it.distanceM } / 1000.0)} km, ${f(hours(trips.sumOf { it.endMs - it.startMs }))} h on the move\n")
        out.append("By way of travel: ").append(trips.groupBy { it.mode.ifEmpty { "not set" } }.entries.sortedByDescending { it.value.sumOf { t -> t.distanceM } }.joinToString(", ") { (m, list) -> "$m ${list.size} trips, ${f(list.sumOf { it.distanceM } / 1000.0)} km" }).append('\n')
        out.append("Longest: ").append(trips.sortedByDescending { it.distanceM }.take(5).joinToString("; ") { t -> "${EntryFilter.shortDate(AgentAnalysis.dateOf(t.startMs, z))} ${f(t.distanceM / 1000.0)} km ${t.mode}" }).append('\n')
        out.append("Latest:\n")
        trips.sortedByDescending { it.startMs }.take(12).forEach { t ->
            val s = java.time.Instant.ofEpochMilli(t.startMs).atZone(z)
            out.append("- ${EntryFilter.shortDate(s.toLocalDate().toString())} ${s.toLocalTime().withSecond(0).withNano(0)} ${places[t.fromPlaceId] ?: "?"} → ${places[t.toPlaceId] ?: "?"}, ${f(t.distanceM / 1000.0)} km, ${f((t.endMs - t.startMs) / 60_000.0)} min, ${t.mode.ifEmpty { "mode not set" }}\n")
        }
        return out.toString().trim()
    }

    private suspend fun rulesReport(context: Context, l: AgentLookup): String {
        val db = AppDatabase.get(context)
        val z = zone()
        val rules = db.ruleDao().all()
        if (rules.isEmpty()) return "RULES: none made yet."
        val places = db.placeDao().allPlaces().associate { it.id to it.name }
        val cats = db.placeCategoryDao().all().associate { it.id to it.name }
        val habits = db.habitDao().allHabits().associate { it.id to it.name }
        val acts = db.activityDao().all().associate { it.id to it.name }
        val names = rules.associate { it.id to it.name }
        val out = StringBuilder("RULES (${rules.size}; what happens by itself):\n")
        rules.forEach { e ->
            val r = RuleCodec.toRule(e)
            val trig = RuleSummary.trigger(r.trigger, { places[it] ?: "a place" }, { cats[it] ?: it }, { habits[it] ?: "a habit" })
            val cond = r.conditions.joinToString(", ") { RuleSummary.condition(it, { id -> places[id] ?: "a place" }, { id -> cats[id] ?: id }, { id -> habits[id] ?: "a habit" }) }
            val act = r.actions.joinToString(", then ") { RuleSummary.action(it, { id -> habits[id] ?: "a habit" }, { id -> acts[id] ?: id }, { id -> names[id] ?: "another rule" }) }
            out.append("- ${r.name} [${if (r.enabled) "on" else "off"}]: when $trig${if (cond.isEmpty()) "" else " ($cond)"} → $act. Ran ${r.runs} times")
            if (r.lastRunMs > 0) out.append(", last ${EntryFilter.shortDate(AgentAnalysis.dateOf(r.lastRunMs, z))}")
            out.append('\n')
        }
        val p = period(l.from, l.to)
        val log = db.ruleDao().observeLog(300).first().filter { it.atMs >= p.fromMs && it.atMs < p.toMs }.take(20)
        if (log.isNotEmpty()) {
            out.append("What ran ${l.from} to ${l.to} (newest first):\n")
            log.forEach { out.append("- ${EntryFilter.shortDate(AgentAnalysis.dateOf(it.atMs, z))} ${it.ruleName}: ${it.event} → ${it.result}${if (it.detail.isBlank()) "" else " (" + it.detail + ")"}\n") }
        }
        return out.toString().trim()
    }

    private suspend fun goalsReport(context: Context): String {
        val db = AppDatabase.get(context)
        val goals = db.goalDao().all()
        if (goals.isEmpty()) return "PLACE GOALS: none made yet."
        val places = db.placeDao().allPlaces()
        val visits = db.placeDao().allVisits()
        val trips = db.tripDao().allTrips().filter { it.deletedMs == 0L }
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val out = StringBuilder("PLACE GOALS:\n")
        goals.forEach { g ->
            val v = GoalStats.value(g, visits, trips, places, now, today, zone())
            val pr = GoalStats.progress(g, v)
            out.append("- ${g.name} [${if (g.enabled) "on" else "off"}]: ${GoalStats.lineText(g, pr)} (${GoalStats.stateText(g, pr)})\n")
        }
        return out.toString().trim()
    }

    private suspend fun bodyReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val db = AppDatabase.get(context)
        val out = StringBuilder()
        val w = db.foodExtrasDao().allWeights().filter { inDays(it.date, p) }.sortedBy { it.date }
        if (w.isEmpty()) out.append("WEIGHT ${l.from} to ${l.to}: no weigh-ins.\n")
        else {
            out.append("WEIGHT ${l.from} to ${l.to}: ${w.size} weigh-ins, first ${f(w.first().kg)} kg (${EntryFilter.shortDate(w.first().date)}), latest ${f(w.last().kg)} kg (${EntryFilter.shortDate(w.last().date)}), change ${if (w.last().kg >= w.first().kg) "+" else ""}${f(w.last().kg - w.first().kg)} kg, lowest ${f(w.minOf { it.kg })}, highest ${f(w.maxOf { it.kg })}\n")
            out.append("Weigh-ins: ").append(w.takeLast(20).joinToString(", ") { "${EntryFilter.shortDate(it.date)} ${f(it.kg)}" }).append('\n')
        }
        val fasts = db.foodExtrasDao().allFasts().filter { it.endMs >= p.fromMs && it.startMs < p.toMs }
        if (fasts.isNotEmpty()) {
            out.append("FASTS: ${fasts.size}, average ${f(fasts.map { (it.endMs - it.startMs) / 3_600_000.0 }.average())} h, longest ${f(fasts.maxOf { (it.endMs - it.startMs) / 3_600_000.0 })} h; goal reached ${fasts.count { (it.endMs - it.startMs) >= it.goalHours * 3_600_000L }} times.\n")
        }
        val supplements = db.foodExtrasDao().allSupplements()
        if (supplements.isNotEmpty()) {
            val taken = db.foodExtrasDao().allTaken().filter { inDays(it.date, p) }
            out.append("SUPPLEMENTS: " + supplements.joinToString(", ") { s -> "${s.name}${if (s.dose.isBlank()) "" else " " + s.dose} taken on ${taken.count { it.supplementId == s.id }} days" } + ".\n")
        }
        val goal = db.foodDao().allGoals().filter { it.date <= p.to.toString() }.maxByOrNull { it.date }
        if (goal != null) out.append("FOOD GOAL (from ${EntryFilter.shortDate(goal.date)}): ${f(goal.kcal)} kcal, protein ${f(goal.protein)} g, carbs ${f(goal.carbs)} g, fat ${f(goal.fat)} g; water goal ${FoodSettings.waterGoalMl(context)} ml.\n")
        return out.toString().trim()
    }

    private suspend fun focusReport(context: Context, l: AgentLookup): String {
        val p = period(l.from, l.to)
        val db = AppDatabase.get(context)
        val habits = db.habitDao().allHabits().associate { it.id to it.name }
        val list = db.focusDao().all().filter { it.startedAtMs >= p.fromMs && it.startedAtMs < p.toMs }
        if (list.isEmpty()) return "FOCUS ${l.from} to ${l.to}: no focus sessions."
        val out = StringBuilder("FOCUS ${l.from} to ${l.to}: ${list.size} sessions, ${f(list.sumOf { it.seconds } / 60.0)} min in total, ${list.count { it.completed }} finished as planned.\n")
        out.append("By habit: ").append(list.groupBy { habits[it.habitId] ?: "?" }.entries.sortedByDescending { it.value.sumOf { s -> s.seconds } }.joinToString(", ") { (n, l2) -> "$n ${f(l2.sumOf { it.seconds } / 60.0)} min" })
        val labels = list.filter { it.label.isNotBlank() }.groupBy { it.label }.entries.sortedByDescending { it.value.size }.take(8)
        if (labels.isNotEmpty()) out.append("\nLabels: ").append(labels.joinToString(", ") { "${it.key} x${it.value.size}" })
        out.append('\n').append(single(context, "focus_min", l))
        return out.toString()
    }

    /** Everything about one day, in a few lines. Parts that are switched off or have nothing are left out. */
    private suspend fun dayReport(context: Context, date: String): String {
        val p = period(date, date)
        val db = AppDatabase.get(context)
        val z = zone()
        val d = LocalDate.parse(date)
        val out = StringBuilder("DAY $date (${d.dayOfWeek.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }})\n")
        suspend fun value(key: String): Double? = metric(context, key, p).first?.values?.get(date)
        fun line(label: String, text: String?) { if (!text.isNullOrBlank()) out.append(label).append(": ").append(text).append('\n') }
        if (AgentVisibility.isOn(context, AgentArea.DEVICE)) {
            line("Steps", value("steps")?.let { f(it) })
            val night = db.sleepDao().night(date)
            if (night != null && night.source != SleepStats.SKIPPED && SleepStats.minutes(night) > 0) {
                val s = java.time.Instant.ofEpochMilli(night.startMs).atZone(z).toLocalTime()
                val e = java.time.Instant.ofEpochMilli(night.endMs).atZone(z).toLocalTime()
                line("Sleep (the night before)", "${f(SleepStats.minutes(night) / 60.0)} h, ${s.withSecond(0).withNano(0)} to ${e.withSecond(0).withNano(0)}")
            }
            val apps = db.usageDao().allApps()
            val ignored = apps.filter { it.ignored }.map { it.pkg }.toSet()
            val label = apps.associate { it.pkg to it.label.ifBlank { it.pkg } }
            val perApp = HashMap<String, Long>()
            db.usageDao().sessionsOnce(p.fromMs, p.toMs).filter { it.pkg !in ignored }.forEach { s ->
                perApp[s.pkg] = (perApp[s.pkg] ?: 0L) + (minOf(s.endMs, p.toMs) - maxOf(s.startMs, p.fromMs)).coerceAtLeast(0)
            }
            if (perApp.isNotEmpty()) line("Screen", "${f(hours(perApp.values.sum()))} h (" + perApp.entries.sortedByDescending { it.value }.take(5).joinToString(", ") { "${label[it.key] ?: it.key} ${f(hours(it.value))} h" } + ")")
            val calls = db.callDao().allCalls().filter { it.startMs >= p.fromMs && it.startMs < p.toMs }
            if (calls.isNotEmpty()) line("Calls", "${calls.size} (${f(calls.filter { CallStats.connected(it) }.sumOf { it.durationSec } / 60.0)} min talked, ${calls.count { it.type == CallStats.MISSED }} missed)")
            value("charge_h")?.takeIf { it > 0 }?.let { line("Charging", "${f(it)} h") }
        }
        if (AgentVisibility.isOn(context, AgentArea.PLACES)) {
            val now = System.currentTimeMillis()
            val names = db.placeDao().allPlaces().associate { it.id to it.name }
            val totals = PlaceRules.totals(db.placeDao().visitsAround(p.fromMs, p.toMs), p.fromMs, p.toMs, now)
            if (totals.isNotEmpty()) line("Places", totals.joinToString(", ") { "${names[it.placeId] ?: "?"} ${f(hours(it.ms))} h" })
            val trips = db.tripDao().tripsIn(p.fromMs, p.toMs)
            if (trips.isNotEmpty()) line("Trips", "${trips.size}, ${f(trips.sumOf { it.distanceM } / 1000.0)} km (" + trips.map { it.mode.ifEmpty { "mode not set" } }.distinct().joinToString(", ") + ")")
        }
        if (AgentVisibility.isOn(context, AgentArea.FOOD)) {
            val meals = db.foodDao().mealsOnceOn(date)
            if (meals.isNotEmpty()) line("Food", "${f(meals.sumOf { it.kcal })} kcal in ${meals.size} meals, protein ${f(meals.sumOf { it.protein })} g, carbs ${f(meals.sumOf { it.carbs })} g, fat ${f(meals.sumOf { it.fat })} g")
            value("water_ml")?.let { line("Water", "${f(it)} ml") }
            value("weight_kg")?.let { line("Weight", "${f(it)} kg") }
        }
        if (AgentVisibility.isOn(context, AgentArea.MONEY)) {
            val dao = db.moneyDao()
            val ledger = MoneySettings(context).currentLedger
            val cats = dao.allCategories().associate { it.id to it.name }
            val rows = dao.allEntries().filter { it.ledgerId == ledger && it.date == date && it.kind != KIND_TRANSFER }
            if (rows.isNotEmpty()) {
                val spent = rows.filter { it.kind == KIND_EXPENSE }
                line("Money", "spent ${f(spent.sumOf { it.amount })} in ${spent.size} entries, earned ${f(rows.filter { it.kind == KIND_INCOME }.sumOf { it.amount })}; biggest: " +
                    rows.sortedByDescending { it.amount }.take(3).joinToString(", ") { "${it.name} ${f(it.amount)} [${cats[it.categoryId] ?: "?"}]" })
            }
        }
        if (AgentVisibility.isOn(context, AgentArea.HABITS)) {
            val habits = db.habitDao().allHabits().filter { it.deletedAt == 0L && !it.archived }.associateBy { it.id }
            val done = db.habitDao().allCompletions().filter { it.date == date && it.count > 0 && habits.containsKey(it.habitId) }
            if (done.isNotEmpty()) line("Habits", done.joinToString(", ") { "${habits[it.habitId]!!.name} ${f(it.count)}" })
        }
        if (AgentVisibility.isOn(context, AgentArea.TIMELINE)) {
            val names = db.activityDao().all().associate { it.id to it.name }
            val rows = db.entryDao().between(date, date).sortedBy { it.startMinute }
            if (rows.isNotEmpty()) line("Timeline", rows.take(12).joinToString("; ") { e -> "${AgentFood.clock(e.startMinute)}${e.endMinute?.let { "-" + AgentFood.clock(it) } ?: ""} ${names[e.category] ?: e.category}: ${e.title}" })
        }
        val text = out.toString().trim()
        return if (text.lines().size <= 1) "DAY $date: nothing recorded (or those areas are off)." else text
    }

    /** The areas a lookup reads (so the "What it can see" switches apply). */
    fun areaOfLookup(what: String): AgentArea? = when (what) {
        "steps", "sleep", "phone", "calls", "charging", "health" -> AgentArea.DEVICE
        "places", "trips", "goals" -> AgentArea.PLACES
        "rules" -> AgentArea.RULES
        "body" -> AgentArea.FOOD
        "focus" -> AgentArea.HABITS
        else -> null
    }

    /** The report for one of the new lookups. */
    suspend fun report(context: Context, l: AgentLookup): String = when (l.what) {
        "steps" -> single(context, "steps", l)
        "sleep" -> sleepReport(context, l)
        "phone" -> phoneReport(context, l)
        "calls" -> callsReport(context, l)
        "charging" -> chargingReport(context, l)
        "places" -> placesReport(context, l)
        "trips" -> tripsReport(context, l)
        "rules" -> rulesReport(context, l)
        "goals" -> goalsReport(context)
        "body" -> bodyReport(context, l)
        "focus" -> focusReport(context, l)
        "health" -> AgentHealth.report(context, l.from, l.to)
        "series" -> seriesReport(context, l)
        "day" -> dayReport(context, l.from)
        else -> "I cannot look up \"${l.what}\"."
    }
}
