package com.lifetracker.app.plan

import com.lifetracker.app.data.ActivityTypeEntity

/** An activity you can log time under. */
data class Activity(val id: String, val name: String, val argb: Long, val archived: Boolean = false)

/** The phone's built-in activities, with the same ids, so entries mean the same on both. ActivitiesTest fails if they drift apart. */
object Activities {
    val ALL: List<Activity> = listOf(
        Activity("Sleep", "Sleep", 0xFF5B5FC7L),
        Activity("Food", "Food", 0xFFC28410L),
        Activity("Study", "Study", 0xFF17785AL),
        Activity("Health", "Health", 0xFF2878B4L),
        Activity("Routine", "Routine", 0xFF738078L),
        Activity("Exercise", "Exercise", 0xFFCC5F22L),
        Activity("Screen", "Screen and leisure", 0xFF8A5FC2L),
        Activity("Event", "Life event", 0xFFB83A3AL),
        Activity("Work", "Work", 0xFF3F51B5L),
        Activity("Chores", "Chores", 0xFF8C5A3CL),
        Activity("Cooking", "Cooking", 0xFFD9822BL),
        Activity("Reading", "Reading", 0xFF2E9E6BL),
        Activity("Meditation", "Meditation", 0xFF1A9AA8L),
        Activity("Friends", "Friends", 0xFFD6457FL),
        Activity("Family", "Family", 0xFFE0613CL),
        Activity("Shopping", "Shopping", 0xFF6BA32AL),
        Activity("Creative", "Creative", 0xFFB05FC2L),
        Activity("Shows", "Movies and shows", 0xFF7A4FB5L),
        Activity("Gaming", "Gaming", 0xFF5A6BD8L),
        Activity("Music", "Music", 0xFFCE4F8AL),
        Activity("Outdoors", "Outdoors", 0xFF3E9B4FL),
        Activity("SelfCare", "Self-care", 0xFF5BB5A6L),
        Activity("Errands", "Errands", 0xFF8E8E93L),
        Activity("Coding", "Coding", 0xFF2F6FDEL),
        Activity("Writing", "Writing", 0xFF8B6914L),
        Activity("Rest", "Rest", 0xFF6C7A89L),
        Activity("Travel", "Travel", 0xFF00A5CFL),
        Activity("Money", "Money", 0xFF2E7D5BL),
    )

    /** An activity that has not arrived from the phone yet shows under its id. */
    fun byId(id: String, known: List<Activity> = ALL): Activity =
        known.firstOrNull { it.id == id } ?: ALL.firstOrNull { it.id == id } ?: Activity(id, id, 0xFF9A8F80L)

    /** The phone's own list once it has arrived through sync or a backup; the built-in one until then. */
    fun from(rows: List<ActivityTypeEntity>): List<Activity> =
        if (rows.isEmpty()) ALL else rows.sortedWith(compareBy({ it.sortOrder }, { it.name })).map { Activity(it.id, it.name, it.color, it.archived) }
}
