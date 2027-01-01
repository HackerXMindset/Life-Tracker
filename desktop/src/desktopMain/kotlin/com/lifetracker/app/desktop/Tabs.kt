package com.lifetracker.app.desktop

/** The sidebar's pages, in the order shown. What each will hold is in docs/windows-plan.md. */
enum class Tab(val label: String, val coming: String) {
    Timeline("Timeline", "Your day as a strip and a pie: the programs and websites you used."),
    Focus("Focus", "A timer that blocks nothing and afterwards says what pulled you away."),
    Food("Food", "Meals, water, weight and goals, with the food database. Phase 5."),
    Habits("Habits", "Your habits, streaks and reminders, the Classic cards. Phase 5."),
    Money("Money", "Income and spending."),
    Stats("Stats", "Totals by day or range: top programs, top sites, time per category."),
    Ask("Ask", "A question about your own records, answered with your own AI key."),
    Settings("Settings", "Every switch and goal."),
}
