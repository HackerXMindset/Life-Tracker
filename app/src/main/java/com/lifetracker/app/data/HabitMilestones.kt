package com.lifetracker.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.lifetracker.app.MainActivity
import java.time.LocalDate

/** Streak milestones: a notice once when a habit's streak first reaches 7, 14, 30 ... days. The decision is pure, so it can be tested. */
object HabitMilestones {
    val DAYS = listOf(7, 14, 21, 30, 50, 75, 100, 150, 200, 300, 365, 500, 730, 1000)

    /** [notify] is the milestone just reached (or null); [remembered] is what to keep as the last one celebrated. */
    class Verdict(val notify: Int?, val remembered: Int)

    /**
     * [streak] is the habit's streak now and [last] the highest milestone already celebrated for the current run.
     * A streak that fell below [last] has broken, so the next time it climbs it is celebrated again.
     */
    fun check(streak: Int, last: Int): Verdict {
        val reached = DAYS.lastOrNull { it <= streak } ?: 0
        return when {
            reached > last -> Verdict(reached, reached)
            reached < last -> Verdict(null, reached)
            else -> Verdict(null, last)
        }
    }

    fun message(name: String, days: Int): String = "$days days in a row. $name is on a roll."

    private const val CHANNEL = "habit-milestones"

    /** Looks at the habit after a tick and posts the notice when a new milestone is reached. Does nothing for tracking-only and Avoid habits' non-streaks. */
    @SuppressLint("MissingPermission")
    suspend fun after(context: Context, habit: HabitEntity, today: LocalDate = LocalDate.now()) {
        val app = context.applicationContext
        if (!HabitsSettings(app).milestones) return
        if (habit.deletedAt > 0L || habit.archived) return
        val completions = AppDatabase.get(app).habitDao().completionsOf(habit.id)
        val rules = HabitReminderScheduler.rulesOf(habit, completions, today)
        if (rules.tracking) return
        val streak = rules.currentStreak()
        val prefs = app.getSharedPreferences("habit_milestones", Context.MODE_PRIVATE)
        val verdict = check(streak, prefs.getInt(habit.id, 0))
        if (verdict.remembered != prefs.getInt(habit.id, 0)) prefs.edit { putInt(habit.id, verdict.remembered) }
        val days = verdict.notify ?: return
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(app).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("Streak milestones")
                .setDescription("A notice when a habit's streak reaches a round number of days")
                .build(),
        )
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.star_on)
            .setContentTitle(habit.name)
            .setContentText(message(habit.name, days))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(app).notify("milestone-" + habit.id, 6002, note) }
    }
}
