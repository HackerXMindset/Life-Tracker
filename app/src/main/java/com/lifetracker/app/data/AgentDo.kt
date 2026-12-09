package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/**
 * Things the assistant can now do beyond logging and editing: open a screen, set a one-off reminder, make, switch and delete Rules,
 * add, rename, stop watching and delete places, make and change place goals, switch app features and the assistant's own nudges.
 * Each is checked before a card is shown ([validate]); the card for a new rule is written from the rule itself ([checkedCard]).
 */
object AgentDo {
    val TOOLS = setOf(
        "screen_open", "reminder_set", "reminder_delete", "rule_add", "rule_enable", "rule_delete", "place_add", "place_rename", "place_archive",
        "place_delete", "goal_add", "goal_edit", "goal_delete", "feature_set", "nudges_set", "task_add", "task_delete", "theme_set",
    )

    private fun fold(s: String) = TrackerMigration.fold(s)

    private val DAY_WORDS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

    /** "mon", "Tuesday" or 3 as 1..7 (Monday is 1). */
    fun dayNumber(word: String): Int? {
        val w = word.trim().lowercase(Locale.ROOT)
        w.toIntOrNull()?.let { return if (it in 1..7) it else null }
        val i = DAY_WORDS.indexOfFirst { w.startsWith(it) }
        return if (i >= 0) i + 1 else null
    }

    private fun feature(name: String): Feature? {
        val w = fold(name)
        return Feature.entries.firstOrNull { fold(it.id) == w || fold(it.title) == w }
    }

    // ---- checking ----

    suspend fun validate(context: Context, tool: String, a: JSONObject): String? {
        val db = AppDatabase.get(context)
        return try {
            when (tool) {
                "screen_open" -> {
                    if (AgentNav.resolve(a.text("screen")) == null) throw AgentException("I do not know a screen called \"${a.text("screen")}\".")
                    null
                }
                "reminder_set" -> {
                    if (a.text("text").isEmpty()) throw AgentException("The reminder has no words.")
                    reminderMs(a)
                    null
                }
                "reminder_delete" -> { reminderFor(context, a.text("text")); null }
                "rule_add" -> { buildRule(context, a); null }
                "rule_enable", "rule_delete" -> { ruleFor(db.ruleDao(), a.text("rule")); null }
                "place_add" -> {
                    placeSpec(context, a)
                    if (db.placeDao().allPlaces().any { it.deletedMs == 0L && fold(it.name) == fold(a.text("name")) }) throw AgentException("There is already a place called \"${a.text("name")}\".")
                    null
                }
                "place_rename" -> {
                    placeFor(db.placeDao(), a.text("place"))
                    if (a.text("name").isEmpty()) throw AgentException("It did not give the new name.")
                    null
                }
                "place_archive", "place_delete" -> { placeFor(db.placeDao(), a.text("place")); null }
                "goal_add" -> { goalFrom(context, a, null); null }
                "goal_edit" -> { goalFrom(context, a, goalFor(db.goalDao(), a.text("goal"))); null }
                "goal_delete" -> { goalFor(db.goalDao(), a.text("goal")); null }
                "feature_set" -> {
                    val f = feature(a.text("feature")) ?: throw AgentException("There is no feature called \"${a.text("feature")}\". They are: ${Feature.entries.joinToString(", ") { it.title }}.")
                    if (f == Feature.AGENT) throw AgentException("I will not switch myself off. Do that under Settings → Features.")
                    if (!a.has("on")) throw AgentException("It did not say on or off.")
                    null
                }
                "nudges_set" -> {
                    if (!a.has("recap") && !a.has("budget") && !a.has("checkins")) throw AgentException("It did not say which nudge.")
                    null
                }
                "theme_set" -> { themeOf(a.text("mode")); null }
                "task_add" -> { taskFrom(context, a); null }
                "task_delete" -> { taskFor(context, a.text("task")); null }
                else -> null
            }
        } catch (e: AgentException) {
            e.message
        }
    }

    fun themeOf(text: String): com.lifetracker.app.ui.theme.ThemeMode =
        com.lifetracker.app.ui.theme.ThemeMode.entries.firstOrNull { it.name.equals(text.trim(), ignoreCase = true) || it.label.equals(text.trim(), ignoreCase = true) }
            ?: throw AgentException("The theme is light, dark or system.")

    // ---- scheduled tasks ----

    /** The task the assistant described, checked, or an [AgentException] saying what is wrong. */
    fun taskFrom(context: Context, a: JSONObject): AgentTask {
        val prompt = a.text("prompt")
        if (prompt.isEmpty()) throw AgentException("The task has no words.")
        if (prompt.length > AgentTaskRules.MAX_PROMPT) throw AgentException("The task is too long (more than ${AgentTaskRules.MAX_PROMPT} letters). Make it shorter.")
        val minute = AgentFood.minuteOf(a.text("time")) ?: throw AgentException("A task needs a time like 08:00 (24-hour).")
        val days = AgentTaskRules.parseDays(a.text("days"))
        if (AgentProactiveSettings.tasks(context).size >= AgentTaskRules.MAX) throw AgentException("There are already ${AgentTaskRules.MAX} scheduled tasks. Delete one first.")
        return AgentTask("k" + UUID.randomUUID().toString().take(8), prompt, minute, days)
    }

    private fun taskFor(context: Context, text: String): AgentTask =
        AgentRules.match(AgentProactiveSettings.tasks(context), text) { it.prompt } ?: throw AgentException("There is no scheduled task like \"$text\".")

    // ---- lookups ----

    private suspend fun ruleFor(dao: RuleDao, name: String): RuleEntity =
        AgentRules.match(dao.all(), name) { it.name } ?: throw AgentException("There is no rule called \"$name\".")

    private suspend fun placeFor(dao: PlaceDao, name: String): PlaceEntity =
        AgentRules.match(dao.allPlaces().filter { it.deletedMs == 0L }, name) { it.name } ?: throw AgentException("There is no place called \"$name\".")

    private suspend fun goalFor(dao: GoalDao, name: String): GoalEntity =
        AgentRules.match(dao.all(), name) { it.name } ?: throw AgentException("There is no goal called \"$name\".")

    private fun reminderFor(context: Context, text: String): AgentReminderRules.Item =
        AgentRules.match(AgentReminders.list(context), text) { it.text } ?: throw AgentException("There is no reminder like \"$text\".")

    private fun reminderMs(a: JSONObject): Long {
        val date = a.text("date").takeIf { it.isNotEmpty() }?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() ?: throw AgentException("\"$d\" is not a date I can read.") }
        val time = a.text("time").takeIf { it.isNotEmpty() }?.let { t -> AgentFood.minuteOf(t) ?: throw AgentException("\"$t\" is not a time I can read (use 24-hour, like 18:30).") }
        return AgentReminderRules.whenMs(date, time, a.number("in_minutes")?.toInt(), System.currentTimeMillis(), java.time.ZoneId.systemDefault())
    }

    // ---- rules ----

    /** The rule the assistant described, built and checked, or an [AgentException] saying what is wrong. */
    suspend fun buildRule(context: Context, a: JSONObject): Rule {
        val db = AppDatabase.get(context)
        val name = a.text("name")
        if (name.isEmpty()) throw AgentException("The rule needs a name.")
        val whenO = a.optJSONObject("when") ?: throw AgentException("The rule has no \"when\".")
        val kind = whenO.text("kind").lowercase(Locale.ROOT)
        val places = db.placeDao().allPlaces().filter { it.deletedMs == 0L }
        val habits = db.habitDao().allHabits().filter { it.deletedAt == 0L && !it.archived }
        fun placeId(n: String) = (AgentRules.match(places, n) { it.name } ?: throw AgentException("There is no place called \"$n\".")).id
        fun habitId(n: String) = (AgentRules.match(habits, n) { it.name } ?: throw AgentException("There is no habit called \"$n\".")).id

        val trigger = when (kind) {
            RuleKinds.TIME -> {
                val at = AgentFood.minuteOf(whenO.text("at")) ?: throw AgentException("A time rule needs \"at\" like 07:30.")
                RulePart(kind, mapOf("at" to at.toString()))
            }
            RuleKinds.ARRIVE, RuleKinds.LEAVE -> RulePart(kind, mapOf("placeId" to placeId(whenO.text("place"))))
            RuleKinds.STAY -> RulePart(kind, mapOf("placeId" to placeId(whenO.text("place")), "minutes" to (whenO.number("minutes")?.toInt() ?: 30).coerceIn(1, 1440).toString()))
            RuleKinds.CHARGE_ON, RuleKinds.CHARGE_OFF, RuleKinds.WAKE, RuleKinds.SLEEP -> RulePart(kind)
            RuleKinds.TRIP_END -> RulePart(kind, if (whenO.text("mode").isEmpty()) emptyMap() else mapOf("mode" to whenO.text("mode")))
            RuleKinds.HABIT_TICKED -> RulePart(kind, if (whenO.text("habit").isEmpty()) emptyMap() else mapOf("habitId" to habitId(whenO.text("habit"))))
            RuleKinds.STEPS -> RulePart(kind, mapOf("steps" to (whenO.number("steps")?.toInt() ?: 8000).coerceIn(100, 100_000).toString()))
            else -> throw AgentException("A rule can start when: time, arrive, leave, stay, charge_on, charge_off, trip_end, habit_ticked, steps, wake or sleep.")
        }

        val conditions = ArrayList<RulePart>()
        a.optJSONObject("only")?.let { o ->
            val days = o.list("days").mapNotNull { dayNumber(it) }.distinct().sorted()
            if (o.has("days") && days.isEmpty()) throw AgentException("It did not name days I can read (mon, tue, ... or 1-7).")
            if (days.isNotEmpty()) conditions += RulePart(RuleKinds.DAYS, mapOf("days" to days.joinToString(",")))
            if (o.text("from").isNotEmpty() || o.text("to").isNotEmpty()) {
                val from = AgentFood.minuteOf(o.text("from")) ?: throw AgentException("\"only\" needs \"from\" and \"to\" as times like 09:00.")
                val to = AgentFood.minuteOf(o.text("to")) ?: throw AgentException("\"only\" needs \"from\" and \"to\" as times like 09:00.")
                conditions += RulePart(RuleKinds.WINDOW, mapOf("from" to from.toString(), "to" to to.toString()))
            }
            if (o.text("not_done_habit").isNotEmpty()) conditions += RulePart(RuleKinds.HABIT_NOT_DONE, mapOf("habitId" to habitId(o.text("not_done_habit"))))
        }

        val actions = ArrayList<RulePart>()
        val list = a.optJSONArray("do") ?: throw AgentException("The rule does nothing: it needs a \"do\" list.")
        for (i in 0 until minOf(list.length(), 3)) {
            val d = list.optJSONObject(i) ?: continue
            when (d.text("kind").lowercase(Locale.ROOT)) {
                "notify" -> {
                    if (d.text("title").isEmpty() && d.text("text").isEmpty()) throw AgentException("A notification needs a title or text.")
                    actions += RulePart(RuleKinds.NOTIFY, mapOf("title" to d.text("title"), "text" to d.text("text")))
                }
                "tick_habit" -> actions += RulePart(RuleKinds.TICK_HABIT, mapOf("habitId" to habitId(d.text("habit"))))
                "timeline" -> {
                    if (d.text("title").isEmpty()) throw AgentException("A Timeline entry needs a title.")
                    val acts = db.activityDao().all().filter { !it.archived }
                    val m = if (d.text("activity").isEmpty()) emptyMap<String, String>() else mapOf("category" to (AgentRules.match(acts, d.text("activity")) { it.name } ?: throw AgentException("There is no activity called \"${d.text("activity")}\".")).id)
                    actions += RulePart(RuleKinds.ENTRY, mapOf("title" to d.text("title")) + m)
                }
                "focus" -> actions += RulePart(
                    RuleKinds.START_FOCUS,
                    mapOf("minutes" to (d.number("minutes")?.toInt() ?: 25).coerceIn(1, 240).toString()) + (if (d.text("habit").isEmpty()) emptyMap<String, String>() else mapOf("habitId" to habitId(d.text("habit")))),
                )
                else -> throw AgentException("A rule can do: notify, tick_habit, timeline or focus.")
            }
        }
        if (actions.isEmpty()) throw AgentException("The rule does nothing.")
        return Rule(UUID.randomUUID().toString(), name, true, trigger, conditions, actions, createdMs = System.currentTimeMillis())
    }

    /** One rule in words, from the rule itself. */
    suspend fun ruleLine(context: Context, r: Rule): String {
        val db = AppDatabase.get(context)
        val places = db.placeDao().allPlaces().associate { it.id to it.name }
        val cats = db.placeCategoryDao().all().associate { it.id to it.name }
        val habits = db.habitDao().allHabits().associate { it.id to it.name }
        val acts = db.activityDao().all().associate { it.id to it.name }
        val rules = db.ruleDao().all().associate { it.id to it.name }
        val trig = RuleSummary.trigger(r.trigger, { places[it] ?: "a place" }, { cats[it] ?: it }, { habits[it] ?: "a habit" })
        val cond = r.conditions.joinToString(", ") { RuleSummary.condition(it, { id -> places[id] ?: "a place" }, { id -> cats[id] ?: id }, { id -> habits[id] ?: "a habit" }) }
        val act = r.actions.joinToString(", then ") { RuleSummary.action(it, { id -> habits[id] ?: "a habit" }, { id -> acts[id] ?: id }, { id -> rules[id] ?: "another rule" }) }
        return "when $trig${if (cond.isEmpty()) "" else " ($cond)"} → $act"
    }

    // ---- places ----

    class PlaceSpec(val name: String, val kind: String, val lat: Double, val lng: Double, val radiusM: Int)

    private suspend fun placeSpec(context: Context, a: JSONObject): PlaceSpec {
        val name = a.text("name")
        if (name.isEmpty()) throw AgentException("The place needs a name.")
        val pair = a.text("coordinates").takeIf { it.isNotEmpty() }?.let { PlaceRules.parseCoordinates(it) ?: throw AgentException("I cannot read those coordinates. Use \"latitude, longitude\".") }
        val lat = pair?.first ?: a.number("lat") ?: throw AgentException("I need the place's coordinates (latitude and longitude, e.g. from Google Maps). I cannot see where you are.")
        val lng = pair?.second ?: a.number("lng") ?: throw AgentException("I need the place's longitude.")
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) throw AgentException("Those coordinates are not on Earth.")
        val radius = (a.number("radius_m")?.toInt() ?: 100).coerceIn(30, 2000)
        val kinds = PlaceKinds.list.map { it.id to it.label } + AppDatabase.get(context).placeCategoryDao().all().map { it.id to it.name }
        val kindWord = a.text("kind").ifEmpty { "other" }
        val kind = kinds.firstOrNull { fold(it.first) == fold(kindWord) || fold(it.second) == fold(kindWord) }?.first
            ?: throw AgentException("\"$kindWord\" is not a kind of place. They are: ${kinds.joinToString(", ") { it.second }}.")
        return PlaceSpec(name, kind, lat, lng, radius)
    }

    // ---- goals ----

    /** The goal to save: [base] changed by what was said (or a new one when null). */
    suspend fun goalFrom(context: Context, a: JSONObject, base: GoalEntity?): GoalEntity {
        val db = AppDatabase.get(context)
        val measure = a.text("measure").ifEmpty { base?.measure.orEmpty() }
        if (GoalMeasures.ALL.none { it.first == measure }) throw AgentException("A goal measures: ${GoalMeasures.ALL.joinToString(", ") { it.first }}.")
        var placeId = base?.placeId.orEmpty()
        if (a.text("place").isNotEmpty()) {
            val places = db.placeDao().allPlaces().filter { it.deletedMs == 0L }
            placeId = (AgentRules.match(places, a.text("place")) { it.name } ?: throw AgentException("There is no place called \"${a.text("place")}\".")).id
        }
        if (GoalMeasures.usesPlace(measure) && placeId.isEmpty()) throw AgentException("That goal needs a place.")
        val period = a.text("period").ifEmpty { base?.period ?: GoalPeriods.WEEK }
        if (GoalPeriods.ALL.none { it.first == period }) throw AgentException("A period is day, week, month or days.")
        val direction = a.text("direction").ifEmpty { base?.direction ?: GoalDirections.AT_LEAST }
        if (direction != GoalDirections.AT_LEAST && direction != GoalDirections.AT_MOST) throw AgentException("A direction is \"least\" (at least) or \"most\" (at most).")
        val target = a.number("target") ?: base?.target ?: throw AgentException("The goal needs a target number.")
        if (target <= 0) throw AgentException("The target must be above zero.")
        val days = (a.number("days")?.toInt() ?: base?.days ?: 7).coerceIn(1, 365)
        val now = System.currentTimeMillis()
        val name = a.text("name").ifEmpty {
            base?.name ?: (GoalMeasures.label(measure) + " " + (if (direction == GoalDirections.AT_MOST) "at most " else "at least ") + agentNum(target) + " " + GoalMeasures.unit(measure))
        }
        return GoalEntity(
            base?.id ?: "g$now", name, measure, if (GoalMeasures.usesPlace(measure)) placeId else "", base?.category.orEmpty(),
            if (GoalMeasures.usesMode(measure)) a.text("mode").ifEmpty { base?.mode.orEmpty() } else "", period, days, direction, target,
            if (a.has("enabled")) a.flag("enabled") != false else base?.enabled ?: true, base?.createdMs ?: now, base?.sortOrder ?: (db.goalDao().maxOrder() + 1),
        )
    }

    // ---- the card ----

    /** Cards written from the real thing: a new rule in words, a reminder with its exact time. */
    suspend fun checkedCard(context: Context, action: AgentAction): AgentAction {
        val a = action.args
        return try {
            when (action.tool) {
                "rule_add" -> {
                    val r = buildRule(context, a)
                    action.copy(summary = "New rule \"${r.name}\": ${ruleLine(context, r)}")
                }
                "reminder_set" -> {
                    val at = java.time.Instant.ofEpochMilli(reminderMs(a)).atZone(java.time.ZoneId.systemDefault())
                    action.copy(summary = "Remind you on ${at.toLocalDate()} at ${"%02d:%02d".format(at.hour, at.minute)}: ${a.text("text")}")
                }
                "task_add" -> {
                    val t = taskFrom(context, a)
                    action.copy(summary = "Schedule a task, ${AgentTaskRules.line(t)} (asks the AI each time)")
                }
                "task_delete" -> action.copy(summary = "Delete the scheduled task: " + AgentTaskRules.line(taskFor(context, a.text("task"))))
                "feature_set" -> {
                    val f = feature(a.text("feature"))!!
                    val on = a.flag("on") != false
                    action.copy(summary = if (on) "Switch ${f.title} on" else "Switch ${f.title} off (${f.hint}; what was collected is kept)")
                }
                else -> action
            }
        } catch (e: AgentException) {
            action
        }
    }

    // ---- doing ----

    suspend fun run(context: Context, tool: String, a: JSONObject): String {
        val db = AppDatabase.get(context)
        return when (tool) {
            "screen_open" -> {
                val t = AgentNav.resolve(a.text("screen")) ?: throw AgentException("I do not know a screen called \"${a.text("screen")}\".")
                AgentNav.open(t)
                "Opened ${t.label}"
            }
            "reminder_set" -> {
                val at = reminderMs(a)
                val item = AgentReminders.add(context, a.text("text"), at)
                val t = java.time.Instant.ofEpochMilli(item.atMs).atZone(java.time.ZoneId.systemDefault())
                "Reminder set for ${t.toLocalDate()} ${"%02d:%02d".format(t.hour, t.minute)}: ${item.text}"
            }
            "reminder_delete" -> {
                val item = reminderFor(context, a.text("text"))
                AgentReminders.remove(context, item.id)
                "Deleted the reminder \"${item.text}\""
            }
            "rule_add" -> {
                val r = buildRule(context, a)
                db.ruleDao().upsert(RuleCodec.toEntity(r, db.ruleDao().maxOrder() + 1))
                RulesWorker.refresh(context)
                "Made the rule \"${r.name}\""
            }
            "rule_enable" -> {
                val e = ruleFor(db.ruleDao(), a.text("rule"))
                val on = a.flag("enabled") != false
                db.ruleDao().setEnabled(e.id, on)
                RulesWorker.refresh(context)
                "Rule \"${e.name}\" is ${if (on) "on" else "off"}"
            }
            "rule_delete" -> {
                val e = ruleFor(db.ruleDao(), a.text("rule"))
                db.ruleDao().delete(e.id)
                RulesWorker.refresh(context)
                "Deleted the rule \"${e.name}\""
            }
            "place_add" -> {
                val s = placeSpec(context, a)
                val now = System.currentTimeMillis()
                val place = PlaceEntity("p$now", s.name, s.kind, s.lat, s.lng, s.radiusM, false, now)
                db.placeDao().upsertPlace(place)
                runCatching { PlacesTracker.syncAll(context) }
                "Added the place ${s.name} (${s.radiusM} m around ${"%.5f".format(Locale.ROOT, s.lat)}, ${"%.5f".format(Locale.ROOT, s.lng)})"
            }
            "place_rename" -> {
                val p = placeFor(db.placeDao(), a.text("place"))
                db.placeDao().upsertPlace(p.copy(name = a.text("name")))
                "Renamed ${p.name} to ${a.text("name")}"
            }
            "place_archive" -> {
                val p = placeFor(db.placeDao(), a.text("place"))
                val stop = a.flag("archived") != false
                db.placeDao().upsertPlace(p.copy(archived = stop))
                runCatching { PlacesTracker.syncAll(context) }
                if (stop) "Stopped watching ${p.name} (its visits stay)" else "Watching ${p.name} again"
            }
            "place_delete" -> {
                val p = placeFor(db.placeDao(), a.text("place"))
                db.placeDao().setDeleted(p.id, System.currentTimeMillis(), true)
                runCatching { PlacesTracker.syncAll(context) }
                "Deleted the place ${p.name} (old visits keep its name; Places → Deleted brings it back)"
            }
            "goal_add" -> {
                val g = goalFrom(context, a, null)
                db.goalDao().upsert(g)
                "Made the goal \"${g.name}\""
            }
            "goal_edit" -> {
                val base = goalFor(db.goalDao(), a.text("goal"))
                val g = goalFrom(context, a, base)
                db.goalDao().upsert(g)
                "Changed the goal \"${g.name}\""
            }
            "goal_delete" -> {
                val g = goalFor(db.goalDao(), a.text("goal"))
                db.goalDao().delete(g.id)
                "Deleted the goal \"${g.name}\""
            }
            "feature_set" -> {
                val f = feature(a.text("feature")) ?: throw AgentException("There is no feature called \"${a.text("feature")}\".")
                if (f == Feature.AGENT) throw AgentException("I will not switch myself off.")
                val on = a.flag("on") != false
                Features.set(context, f, on)
                "${f.title} is ${if (on) "on" else "off"}"
            }
            "theme_set" -> {
                val mode = themeOf(a.text("mode"))
                com.lifetracker.app.ui.theme.AppTheme.set(context, mode)
                "Theme: ${mode.label}"
            }
            "task_add" -> {
                val t = taskFrom(context, a)
                AgentProactiveSettings.setTasks(context, AgentProactiveSettings.tasks(context) + t)
                AgentProactive.rearm(context)
                "Scheduled: ${AgentTaskRules.line(t)}"
            }
            "task_delete" -> {
                val t = taskFor(context, a.text("task"))
                AgentProactiveSettings.setTasks(context, AgentProactiveSettings.tasks(context).filter { it.id != t.id })
                AgentProactive.rearm(context)
                "Deleted the scheduled task: ${t.prompt}"
            }
            "nudges_set" -> {
                if (a.has("recap")) AgentNudgeSettings.setRecap(context, a.flag("recap") != false)
                if (a.has("budget")) AgentNudgeSettings.setBudget(context, a.flag("budget") != false)
                if (a.has("checkins")) AgentProactiveSettings.setCheckins(context, a.flag("checkins") != false)
                AgentNudgeScheduler.rearmAll(context)
                "Nudges: daily recap ${if (AgentNudgeSettings.recap(context)) "on" else "off"}, budget warnings ${if (AgentNudgeSettings.budget(context)) "on" else "off"}, check-ins ${if (AgentProactiveSettings.checkins(context)) "on" else "off"}"
            }
            else -> throw AgentException("I cannot do \"$tool\" yet.")
        }
    }
}
