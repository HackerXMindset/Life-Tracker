package com.lifetracker.app.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** What a check-in looks at: a few numbers about today, read only from the areas the assistant may see. */
data class CheckFacts(
    val minute: Int,
    /** Names of the habits due today that are not done yet; null when habits are off. */
    val habitsLeft: List<String>? = null,
    /** Meals logged today, and on how many of the last seven days anything was logged; null when food is off. */
    val mealsToday: Int? = null,
    val mealDays7: Int = 0,
    val waterMl: Int = 0,
    val waterGoal: Int = 0,
    val waterDays7: Int = 0,
    /** Money spent today, and the usual spend on a day with spending (over the last two weeks, needs five such days); null when money is off. */
    val spentToday: Double? = null,
    val usualSpend: Double = 0.0,
)

/** One thing a check-in found, with the key that stops it from being said twice in a day. */
data class Check(val key: String, val text: String)

/**
 * The check-in ("heartbeat") rules. They are free: no AI is asked. A check-in says something only when there is something to say,
 * at most [PER_DAY] things a day, and never the same thing twice in a day. Free of Android so it can be tested.
 */
object AgentCheckRules {
    const val PER_DAY = 3
    const val SPEND_RATIO = 2.5

    fun due(f: CheckFacts, sentToday: Set<String>, format: (Double) -> String): List<Check> {
        val out = ArrayList<Check>()
        val spent = f.spentToday
        if (spent != null && f.usualSpend > 0 && f.minute >= 15 * 60 && spent >= f.usualSpend * SPEND_RATIO) {
            val times = Math.round(spent / f.usualSpend * 10) / 10.0
            out += Check("spend", "You have spent ${format(spent)} today, about ${AgentAnalysis.fmt(times)} times a usual spending day (${format(f.usualSpend)}).")
        }
        val left = f.habitsLeft
        if (left != null && left.isNotEmpty() && f.minute >= 19 * 60) {
            val shown = left.take(4).joinToString(", ") + if (left.size > 4) " and ${left.size - 4} more" else ""
            out += Check("habits", "${left.size} habit${if (left.size == 1) "" else "s"} left today: $shown.")
        }
        if (f.mealsToday == 0 && f.mealDays7 >= 3 && f.minute >= 15 * 60) out += Check("food", "Nothing logged for food yet today.")
        if (f.waterGoal > 0 && f.waterDays7 >= 3 && f.minute >= 19 * 60 && f.waterMl * 2 < f.waterGoal) {
            out += Check("water", "Water so far: ${f.waterMl} of ${f.waterGoal} ml.")
        }
        val room = (PER_DAY - sentToday.size).coerceAtLeast(0)
        return out.filter { it.key !in sentToday }.take(room)
    }
}

/** A task the user asked for in plain words ("every morning at 8 tell me my plan"): when it runs and what the assistant should do. */
data class AgentTask(val id: String, val prompt: String, val minute: Int, val days: List<Int>, val enabled: Boolean = true)

/** The rules of scheduled tasks and of when the assistant wakes up, free of Android so they can be tested. */
object AgentTaskRules {
    const val MAX = 10
    const val MAX_PROMPT = 300

    /** A task whose time passed a little while ago (the phone was asleep) still runs; an older one is skipped. */
    const val GRACE_MIN = 180

    /** The minutes of the day a check-in may come (11:00, 15:00, 19:00). */
    val SLOTS = listOf(11 * 60, 15 * 60, 19 * 60)

    fun encode(tasks: List<AgentTask>): String {
        val a = JSONArray()
        tasks.forEach { t -> a.put(JSONObject().put("id", t.id).put("prompt", t.prompt).put("minute", t.minute).put("days", t.days.joinToString(",")).put("on", t.enabled)) }
        return a.toString()
    }

    fun decode(text: String): List<AgentTask> {
        val a = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val prompt = o.optString("prompt")
            if (prompt.isEmpty()) null
            else AgentTask(o.optString("id"), prompt, o.optInt("minute"), o.optString("days").split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }, o.optBoolean("on", true))
        }
    }

    /** "mon, wed", "weekdays", "weekends" or "daily" as day numbers (Monday is 1); an empty list means every day. */
    fun parseDays(text: String): List<Int> {
        val w = text.trim().lowercase(Locale.ROOT)
        if (w.isEmpty() || w == "daily" || w == "every day" || w == "everyday") return emptyList()
        if (w.startsWith("weekday")) return listOf(1, 2, 3, 4, 5)
        if (w.startsWith("weekend")) return listOf(6, 7)
        val days = w.split(',', ' ', '/', ';').filter { it.isNotBlank() }.map { AgentDo.dayNumber(it) ?: throw AgentException("\"$it\" is not a day I know (use mon, tue, ... or weekdays).") }
        return days.distinct().sorted().let { if (it.size == 7) emptyList() else it }
    }

    fun daysText(days: List<Int>): String = when {
        days.isEmpty() -> "every day"
        days == listOf(1, 2, 3, 4, 5) -> "on weekdays"
        days == listOf(6, 7) -> "on weekends"
        else -> "on " + days.joinToString(", ") { java.time.DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
    }

    fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

    fun line(t: AgentTask) = "${daysText(t.days)} at ${clock(t.minute)}${if (t.enabled) "" else " (paused)"}: ${t.prompt}"

    private fun occursOn(t: AgentTask, date: LocalDate) = t.days.isEmpty() || date.dayOfWeek.value in t.days

    fun key(date: LocalDate, t: AgentTask) = "$date|${t.id}|${t.minute}"

    /** The tasks to run now: today is one of their days, their time has come (not more than [GRACE_MIN] ago) and they have not run today. */
    fun dueTasks(tasks: List<AgentTask>, now: LocalDateTime, ran: Set<String>): List<AgentTask> {
        val m = now.hour * 60 + now.minute
        return tasks.filter { it.enabled && occursOn(it, now.toLocalDate()) && it.minute <= m && m - it.minute <= GRACE_MIN && key(now.toLocalDate(), it) !in ran }
    }

    /** The check-in slot that is due: the latest one whose time has come (within two hours) and that has not been done today. */
    fun slotDue(now: LocalDateTime, done: Set<Int>): Int? {
        val m = now.hour * 60 + now.minute
        return SLOTS.filter { it <= m && m - it <= 120 && it !in done }.maxOrNull()
    }

    private fun nextAfter(minutes: List<Int>, days: List<Int>, now: LocalDateTime): LocalDateTime? {
        for (d in 0..7) {
            val date = now.toLocalDate().plusDays(d.toLong())
            if (days.isNotEmpty() && date.dayOfWeek.value !in days) continue
            minutes.sorted().forEach { m ->
                val at = date.atTime(m / 60, m % 60)
                if (at.isAfter(now)) return at
            }
        }
        return null
    }

    /** When the assistant should wake next: the next check-in slot (when check-ins are on) or the next task, whichever is first. */
    fun nextWake(checkins: Boolean, tasks: List<AgentTask>, now: LocalDateTime): LocalDateTime? {
        val options = ArrayList<LocalDateTime>()
        if (checkins) nextAfter(SLOTS, emptyList(), now)?.let { options += it }
        tasks.filter { it.enabled }.forEach { t -> nextAfter(listOf(t.minute), t.days, now)?.let { options += it } }
        return options.minOrNull()
    }

    /** What the assistant is told when a task wakes it. */
    fun framing(prompt: String): String =
        "SCHEDULED TASK. The user set this up earlier and is not here now; what you write becomes a notification and a message in their chat. " +
            "Do it from the data above: $prompt\n" +
            "- Write a short message, leading with the point, in the language of the task. Use lookups if you need more than the data above.\n" +
            "- Propose actions only if the task asks for changes; the user confirms each one.\n" +
            "- If the task is conditional (\"tell me if ...\") and the condition is not met, reply exactly SKIP."

    /** The notification text for a message: its first lines, and a note when changes wait for a yes. */
    fun shortText(reply: String, waiting: Int): String {
        val text = reply.trim().replace(Regex("""\s*\n\s*"""), " ").take(220)
        return if (waiting > 0) "$text ($waiting change${if (waiting == 1) "" else "s"} waiting for your OK)".trim() else text
    }
}

/** The switches and the small memory of the assistant's own check-ins and tasks. */
object AgentProactiveSettings {
    private const val PREFS = "agent_proactive"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun checkins(context: Context) = prefs(context).getBoolean("checkins", true)
    fun setCheckins(context: Context, on: Boolean) = prefs(context).edit().putBoolean("checkins", on).apply()

    fun tasks(context: Context): List<AgentTask> = AgentTaskRules.decode(prefs(context).getString("tasks", "").orEmpty())
    fun setTasks(context: Context, tasks: List<AgentTask>) = prefs(context).edit().putString("tasks", AgentTaskRules.encode(tasks)).apply()

    /** What happened today ("2026-12-08|habits", "2026-12-08|slot|900", "2026-12-08|<task>"); older days are dropped when it is written. */
    fun log(context: Context): Set<String> = prefs(context).getStringSet("log", emptySet()).orEmpty()

    fun remember(context: Context, today: LocalDate, entry: String) {
        val keep = log(context).filter { it.startsWith("$today|") }.toSet()
        prefs(context).edit().putStringSet("log", keep + "$today|$entry").apply()
    }

    fun todays(context: Context, today: LocalDate): Set<String> = log(context).filter { it.startsWith("$today|") }.map { it.removePrefix("$today|") }.toSet()

    fun welcomed(context: Context) = prefs(context).getBoolean("welcomed", false)
    fun setWelcomed(context: Context) = prefs(context).edit().putBoolean("welcomed", true).apply()

    fun chatId(context: Context): String? = prefs(context).getString("chat", null)
    fun setChatId(context: Context, id: String) = prefs(context).edit().putString("chat", id).apply()
}

/** The assistant waking up by itself: check-ins (free) and the tasks you asked for (they ask the AI). */
object AgentProactive {
    private const val SCHEME = "lifetracker-agentnudge"
    const val ACTION = "com.lifetracker.app.AGENT_PROACTIVE"
    const val CHAT_TITLE = "Check-ins and tasks"

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 2,
        Intent(context, AgentNudgeReceiver::class.java).setAction(ACTION).setData(Uri.parse("$SCHEME://proactive")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** One alarm for the next wake-up, or none when check-ins are off and there is no task. */
    fun rearm(context: Context) {
        val app = context.applicationContext
        val p = pending(app)
        val next = if (Features.isOn(app, Feature.AGENT)) AgentTaskRules.nextWake(AgentProactiveSettings.checkins(app), AgentProactiveSettings.tasks(app), LocalDateTime.now()) else null
        if (next == null) {
            runCatching { app.getSystemService(AlarmManager::class.java).cancel(p) }
            p.cancel()
        } else {
            HabitReminderScheduler.setAlarm(app, next, p)
        }
    }

    suspend fun ring(context: Context) {
        val app = context.applicationContext
        try {
            if (!Features.isOn(app, Feature.AGENT)) return
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            if (AgentProactiveSettings.checkins(app)) {
                val done = AgentProactiveSettings.todays(app, today).filter { it.startsWith("slot|") }.mapNotNull { it.removePrefix("slot|").toIntOrNull() }.toSet()
                AgentTaskRules.slotDue(now, done)?.let { slot ->
                    AgentProactiveSettings.remember(app, today, "slot|$slot")
                    checkin(app, now)
                }
            }
            val ran = AgentProactiveSettings.todays(app, today).map { "$today|$it" }.toSet()
            AgentTaskRules.dueTasks(AgentProactiveSettings.tasks(app), now, ran).forEach { t ->
                AgentProactiveSettings.remember(app, today, "${t.id}|${t.minute}")
                enqueue(app, t)
            }
        } finally {
            rearm(app)
        }
    }

    private fun enqueue(app: Context, task: AgentTask) {
        val request = OneTimeWorkRequestBuilder<AgentTaskWorker>()
            .setInputData(Data.Builder().putString("id", task.id).build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("agent-task-${task.id}-${LocalDate.now()}", ExistingWorkPolicy.KEEP, request)
    }

    private suspend fun checkin(app: Context, now: LocalDateTime) {
        val today = now.toLocalDate()
        val sent = AgentProactiveSettings.todays(app, today).filter { it.startsWith("said|") }.map { it.removePrefix("said|") }.toSet()
        val facts = AgentCheckData.facts(app, now)
        val symbol = runCatching { MoneySettings(app).let { s -> AppDatabase.get(app).moneyDao().allLedgers().firstOrNull { it.id == s.currentLedger }?.currency ?: s.currency } }.getOrDefault("")
        val found = AgentCheckRules.due(facts, sent) { agentNum(it) + if (symbol.isEmpty()) "" else " $symbol" }
        if (found.isEmpty()) return
        found.forEach { AgentProactiveSettings.remember(app, today, "said|${it.key}") }
        deliver(app, "Check-in", found.joinToString("\n") { it.text }, emptyList(), "checkin")
    }

    const val MORNING_TASK = "Give me a short plan for today from my habits, goals, reminders and what I did yesterday."
    const val EVENING_TASK = "Review my day: what I did, what I missed, and one thing to do tomorrow."

    /** The words of the first message, and the two tasks it suggests. */
    fun welcomeText(): String =
        "I can speak up by myself now. Check-ins are on: at 11:00, 15:00 and 19:00 I look at your day and message you only when something is off " +
            "(habits left, no food logged, little water, high spending). Switch them off any time under Nudges.\n\n" +
            "I also suggest two scheduled tasks. Each run uses your AI key, and anything I propose still waits for your OK. Confirm the ones you want:"

    fun welcomeActions(newId: () -> String): List<AgentAction> = listOf(
        AgentAction(newId(), "task_add", JSONObject().put("prompt", MORNING_TASK).put("time", "08:00").put("days", "daily"), "Schedule a task"),
        AgentAction(newId(), "task_add", JSONObject().put("prompt", EVENING_TASK).put("time", "21:30").put("days", "daily"), "Schedule a task"),
    )

    /** Once, after the AI key is set: the assistant says hello in the check-ins chat and offers a morning plan and an evening review. */
    suspend fun welcome(context: Context) {
        val app = context.applicationContext
        if (AgentProactiveSettings.welcomed(app) || !Features.isOn(app, Feature.AGENT) || !FoodAiSettings.anyReady(app, KeyUse.ASSISTANT)) return
        AgentProactiveSettings.setWelcomed(app)
        val actions = welcomeActions { UUID.randomUUID().toString() }.map { AgentTools.prepare(app, it, null) }
        deliver(app, "Your assistant", welcomeText(), actions, "welcome")
    }

    /** The chat the assistant writes into when you are not there (made the first time it is needed). */
    fun chatId(app: Context): String {
        val saved = AgentProactiveSettings.chatId(app)
        if (saved != null && AgentHistory.chats(app).any { it.id == saved }) return saved
        val info = AgentHistory.createNamed(app, CHAT_TITLE)
        AgentProactiveSettings.setChatId(app, info.id)
        return info.id
    }

    /** Puts a message in the check-ins chat and shows a notification that opens it. */
    fun deliver(app: Context, title: String, text: String, actions: List<AgentAction>, tag: String, error: Boolean = false) {
        val id = chatId(app)
        val message = ChatMessage(UUID.randomUUID().toString(), false, text, System.currentTimeMillis(), actions = actions, error = error)
        AgentHistory.save(app, id, AgentHistory.load(app, id) + message)
        AgentNudgeNotifier.post(app, "$tag-${System.currentTimeMillis() / 60000}", title, AgentTaskRules.shortText(text, actions.count { it.pending }), id)
    }

    /** Runs one task: asks the AI with the task's words (a few lookups allowed), checks what it proposes and delivers it as a message with confirm cards. */
    suspend fun runTask(app: Context, task: AgentTask) {
        val title = "Scheduled: " + task.prompt.take(40)
        if (!FoodAiSettings.anyReady(app, KeyUse.ASSISTANT)) {
            deliver(app, title, "I could not run \"${task.prompt}\": add your AI key first (Settings → AI).", emptyList(), "task", error = true)
            return
        }
        val now = LocalDateTime.now()
        val clock = now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + "%02d:%02d".format(now.hour, now.minute)
        val newId = { UUID.randomUUID().toString() }
        suspend fun promptFor(extra: String, left: Int) = AgentRules.prompt(
            AgentTools.snapshot(app), emptyList(), AgentTaskRules.framing(task.prompt), LocalDate.now().toString(), clock, false,
            extra, "", left, "", AgentVisibility.offLabels(app),
        )
        val strong = AgentRules.needsStrong(task.prompt, false)
        var turn = AgentRules.parse(FoodPhotoAi.ask(app, promptFor("", AgentRules.MAX_LOOKUPS), null, strong), newId)
        var extra = ""
        var rounds = 0
        while (turn.lookups.isNotEmpty() && turn.actions.isEmpty() && rounds < AgentRules.MAX_LOOKUPS) {
            rounds += 1
            extra = (extra + "\n\n" + turn.lookups.map { AgentTools.lookup(app, it) }.joinToString("\n\n")).trim().take(24000)
            turn = AgentRules.parse(FoodPhotoAi.ask(app, promptFor(extra, AgentRules.MAX_LOOKUPS - rounds), null, true), newId)
        }
        val actions = turn.actions.filter { AgentTools.validate(app, it) == null }.map { AgentTools.prepare(app, it, null) }
        val reply = turn.reply.trim()
        if (actions.isEmpty() && (reply.isEmpty() || reply.equals("SKIP", ignoreCase = true))) return
        deliver(app, title, reply.ifEmpty { "Here is what I would do:" }, actions, "task")
    }
}

/** What the check-in rules look at, read from the app. Nothing is read from a feature or an area that is switched off. */
object AgentCheckData {
    suspend fun facts(app: Context, now: LocalDateTime): CheckFacts {
        val db = AppDatabase.get(app)
        val today = now.toLocalDate()
        val day = today.toString()
        val week = today.minusDays(7).toString()
        val yesterday = today.minusDays(1).toString()

        var habitsLeft: List<String>? = null
        if (Features.isOn(app, Feature.HABITS) && AgentVisibility.isOn(app, AgentArea.HABITS)) {
            val weekday = today.dayOfWeek.value
            habitsLeft = db.habitDao().allHabits().filter { it.deletedAt == 0L && !it.archived && it.kind != HabitStats.KIND_RELAPSE }.filter { h ->
                val plan = HabitPlan.fromRaw(h.raw)
                val due = (plan.interval == HabitPlan.DAILY || (plan.interval == HabitPlan.WEEKDAYS && weekday in plan.weekdays)) && weekday !in plan.restDays
                val done = db.habitDao().completion(h.id, day)?.count ?: 0.0
                val need = if (h.kind == HabitStats.KIND_COUNTED && !h.anyAmount) h.target else 1.0
                due && done < need
            }.map { it.name }
        }

        var meals: Int? = null
        var mealDays = 0
        var water = 0
        var waterDays = 0
        var goal = 0
        if (Features.isOn(app, Feature.FOOD) && AgentVisibility.isOn(app, AgentArea.FOOD)) {
            meals = db.foodDao().mealsOnceOn(day).size
            mealDays = db.foodDao().mealsBetweenOnce(week, yesterday).map { it.date }.distinct().size
            water = db.foodDao().water(day)?.ml ?: 0
            waterDays = (1..7).count { (db.foodDao().water(today.minusDays(it.toLong()).toString())?.ml ?: 0) > 0 }
            goal = FoodSettings.waterGoalMl(app)
        }

        var spent: Double? = null
        var usual = 0.0
        if (Features.isOn(app, Feature.MONEY) && AgentVisibility.isOn(app, AgentArea.MONEY)) {
            val ledger = MoneySettings(app).currentLedger
            val expenses = db.moneyDao().allEntries().filter { it.ledgerId == ledger && it.kind == KIND_EXPENSE }
            spent = expenses.filter { it.date == day }.sumOf { it.amount }
            val from = today.minusDays(14).toString()
            val perDay = expenses.filter { it.date >= from && it.date < day }.groupBy { it.date }.values.map { list -> list.sumOf { it.amount } }
            if (perDay.size >= 5) usual = perDay.average()
        }
        return CheckFacts(now.hour * 60 + now.minute, habitsLeft, meals, mealDays, water, goal, waterDays, spent, usual)
    }
}

/** Runs a scheduled task in the background (WorkManager), so the AI may take its time. */
class AgentTaskWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val task = AgentProactiveSettings.tasks(app).firstOrNull { it.id == inputData.getString("id") && it.enabled } ?: return Result.success()
        if (!Features.isOn(app, Feature.AGENT)) return Result.success()
        return try {
            AgentProactive.runTask(app, task)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: PhotoAiException) {
            AgentProactive.deliver(app, "Scheduled task failed", "I could not run \"${task.prompt}\": ${e.message}", emptyList(), "task", error = true)
            Result.success()
        } catch (e: Exception) {
            AppLog.e("Agent", "Scheduled task failed: " + e.javaClass.simpleName + " " + e.message)
            AgentProactive.deliver(app, "Scheduled task failed", "I could not run \"${task.prompt}\": " + (e.message ?: e.javaClass.simpleName), emptyList(), "task", error = true)
            Result.success()
        }
    }
}
