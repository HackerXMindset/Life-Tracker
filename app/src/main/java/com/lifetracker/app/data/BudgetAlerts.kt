package com.lifetracker.app.data

/** When a budget is worth a warning. Free of Android: the Windows app uses the same file. */
data class BudgetAlert(val key: String, val text: String)

object BudgetAlertRules {
    /** The share of the total budget at which a first warning comes; a category only warns when it is passed. */
    const val WARN_AT = 0.8

    /**
     * The warnings due now: the total budget at [WARN_AT] and when it is passed, and each category budget once it is passed. A warning whose key is
     * in [alerted] was shown already this month. [format] writes an amount.
     */
    fun budgetAlerts(overview: BudgetOverview, categoryName: (String) -> String, alerted: Set<String>, format: (Double) -> String): List<BudgetAlert> {
        val out = ArrayList<BudgetAlert>()
        overview.total?.let { t ->
            val pct = Math.round(t.rate * 100).toInt()
            val days = overview.daysRemaining
            val tail = if (t.remaining > 0) "${format(t.remaining)} left for $days day${if (days == 1) "" else "s"}." else "${format(-t.remaining)} over."
            if (t.rate >= 1.0) out += BudgetAlert("total:100", "You passed this month's budget: ${format(t.used)} of ${format(t.budget.amount)} ($pct%). $tail")
            else if (t.rate >= WARN_AT) out += BudgetAlert("total:80", "You have used $pct% of this month's budget: ${format(t.used)} of ${format(t.budget.amount)}. $tail")
        }
        overview.categories.filter { it.rate >= 1.0 }.forEach { c ->
            out += BudgetAlert("cat:${c.budget.categoryId}:100", "${categoryName(c.budget.categoryId)} is over its budget: ${format(c.used)} of ${format(c.budget.amount)}.")
        }
        // Passing 100% makes the 80% warning pointless.
        val list = if (out.any { it.key == "total:100" }) out.filter { it.key != "total:80" } else out
        return list.filter { it.key !in alerted }
    }

    /** The alerted keys that still mean something: only this month's are kept. */
    fun keepMonth(alerted: Set<String>, month: String): Set<String> = alerted.filter { it.startsWith("$month|") }.toSet()

    fun stamp(month: String, key: String) = "$month|$key"

    fun alertedKeys(alerted: Set<String>, month: String): Set<String> = keepMonth(alerted, month).map { it.removePrefix("$month|") }.toSet()
}
