package com.lifetracker.app.data

import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** Money arithmetic, kept free of Android so it can be tested. */
object MoneyStats {
    /**
     * [spent] is only what came out of your own allowance, so [net] ("Left") ignores what someone else paid and what you are
     * not sure about; those have their own totals, [paidByOthers] and [toDecide].
     */
    data class Totals(val income: Double, val spent: Double, val paidByOthers: Double = 0.0, val toDecide: Double = 0.0) {
        val net: Double get() = income - spent
    }

    /** True when an entry reduces your allowance: an expense that is yours (anything saved before "Deduct it from" is). */
    fun countsAgainstAllowance(e: MoneyEntryEntity): Boolean = e.kind == KIND_EXPENSE && e.source != SOURCE_OTHER && e.source != SOURCE_UNSURE

    fun totals(entries: List<MoneyEntryEntity>): Totals = Totals(
        income = entries.filter { it.kind == KIND_INCOME }.sumOf { it.amount },
        spent = entries.filter(::countsAgainstAllowance).sumOf { it.amount },
        paidByOthers = entries.filter { it.kind == KIND_EXPENSE && it.source == SOURCE_OTHER }.sumOf { it.amount },
        toDecide = entries.filter { it.kind == KIND_EXPENSE && it.source == SOURCE_UNSURE }.sumOf { it.amount },
    )

    /** The total balance: money you started with, plus all income, minus all spending from your allowance. */
    fun balance(start: Double, totals: Totals): Double = start + totals.net

    /** Whether an entry matches what was typed in the search box: its name, category, note, who paid or its amount. */
    fun matches(entry: MoneyEntryEntity, categoryName: String, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val text = listOf(entry.name, categoryName, entry.note, entry.paidBy, entry.person, entry.tags.replace(",", " "), amountText(entry.amount)).joinToString(" ").lowercase()
        return text.contains(q.replace(",", ""))
    }

    /** One person money came from or was spent out of: what you got from them, what you spent of it, what is left of it. */
    data class Person(val name: String, val received: Double, val spent: Double) {
        val left: Double get() = received - spent
    }

    fun samePerson(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = true)

    /** Everyone named on an entry (plus the [extra] names added by hand, with nothing yet), with their totals; whoever gave you the most first. */
    fun people(entries: List<MoneyEntryEntity>, extra: List<String> = emptyList()): List<Person> {
        val named = namedPeople(entries)
        val added = extra.map { it.trim() }.filter { n -> n.isNotEmpty() && named.none { samePerson(it.name, n) } }.distinctBy { it.lowercase() }.map { Person(it, 0.0, 0.0) }
        return (named + added).sortedWith(compareByDescending<Person> { it.received }.thenBy { it.name.lowercase() })
    }

    private fun namedPeople(entries: List<MoneyEntryEntity>): List<Person> =
        entries.filter { it.person.isNotBlank() }
            .groupBy { it.person.trim().lowercase() }
            .map { (_, list) ->
                Person(
                    name = list.first().person.trim(),
                    received = list.filter { it.kind == KIND_INCOME }.sumOf { it.amount },
                    spent = list.filter { it.kind == KIND_EXPENSE && it.source == SOURCE_MINE }.sumOf { it.amount },
                )
            }
            .sortedWith(compareByDescending<Person> { it.received }.thenBy { it.name.lowercase() })

    /** The category last used for an entry of this kind with this name (spelling and capitals ignored), or null. */
    fun lastCategoryFor(entries: List<MoneyEntryEntity>, name: String, kind: Int): String? {
        val n = name.trim()
        if (n.isEmpty()) return null
        return entries.filter { it.kind == kind && it.name.trim().equals(n, ignoreCase = true) }.maxByOrNull { it.date }?.categoryId
    }

    /** "Paid by Maa", "Someone else paid" or "Not sure yet"; null for your own money. */
    fun sourceNote(source: Int, paidBy: String): String? = when (source) {
        SOURCE_OTHER -> if (paidBy.isBlank()) "Someone else paid" else "Paid by ${paidBy.trim()}"
        SOURCE_UNSURE -> "Not sure yet"
        else -> null
    }

    /** Orders for the list: newest first (the default), oldest first, or biggest first. */
    enum class Sort(val label: String) { Newest("Newest"), Oldest("Oldest"), Biggest("Biggest") }

    fun sorted(entries: List<MoneyEntryEntity>, sort: Sort): List<MoneyEntryEntity> = when (sort) {
        Sort.Newest -> entries.sortedWith(compareByDescending<MoneyEntryEntity> { it.date }.thenBy { it.id })
        Sort.Oldest -> entries.sortedWith(compareBy<MoneyEntryEntity> { it.date }.thenBy { it.id })
        Sort.Biggest -> entries.sortedWith(compareByDescending<MoneyEntryEntity> { it.amount }.thenBy { it.id })
    }

    /** Total per category for one kind, biggest first. */
    fun byCategory(entries: List<MoneyEntryEntity>, kind: Int): List<Pair<String, Double>> =
        entries.filter { it.kind == kind }
            .groupBy { it.categoryId }
            .map { (id, list) -> id to list.sumOf { it.amount } }
            .sortedByDescending { it.second }

    fun newId(): String = UUID.randomUUID().toString()

    /** The number typed in an amount box ("1,250.50"), or null when it is not an amount above zero. */
    fun parseAmount(text: String): Double? =
        text.replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0 && it < 1e12 }

    /** An amount as text for an amount box: no ".0" on a whole amount. */
    fun amountText(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    /** What "Deduct it from" says for a source, in a few words. */
    fun sourceLabel(source: Int): String = when (source) {
        SOURCE_OTHER -> "Someone else paid"
        SOURCE_UNSURE -> "Not sure"
        else -> "My allowance"
    }

    /** A line under the choice that says what it does to your balance. */
    fun sourceHelp(source: Int): String = when (source) {
        SOURCE_OTHER -> "It is kept, but it does not take anything from your balance. It adds up on its own line."
        SOURCE_UNSURE -> "It waits on its own line (To decide) and takes nothing from your balance until you choose."
        else -> "It comes out of your balance."
    }

    /** The first day of [month] and of the month after it, as ISO dates, for a "between" lookup. */
    fun range(month: YearMonth): Pair<String, String> =
        month.atDay(1).toString() to month.plusMonths(1).atDay(1).toString()

    /**
     * An amount with the currency symbol: "₹1,25,000" for rupees (Indian digit grouping),
     * "$125,000" otherwise. Whole amounts show no decimals, others show two.
     */
    fun format(value: Double, symbol: String): String {
        val cents = Math.round(Math.abs(value) * 100)
        val whole = (cents / 100).toString()
        val frac = (cents % 100).toInt()
        val grouped = if (symbol == "₹") groupIndian(whole) else groupWestern(whole)
        val body = if (frac == 0) grouped else grouped + "." + frac.toString().padStart(2, '0')
        return (if (value < 0 && cents > 0) "-" else "") + symbol + body
    }

    /** A number with digit grouping and always two decimals, no symbol: "6,931.80". The sign is dropped. */
    fun twoDecimals(value: Double, symbol: String): String {
        val cents = Math.round(Math.abs(value) * 100)
        val whole = (cents / 100).toString()
        val grouped = if (symbol == "₹") groupIndian(whole) else groupWestern(whole)
        return grouped + "." + (cents % 100).toInt().toString().padStart(2, '0')
    }

    /** A number with digit grouping and only the decimals it needs, no symbol: "302.5", "135". The sign is dropped. */
    fun trimmed(value: Double, symbol: String): String {
        val full = twoDecimals(value, symbol)
        return if (full.endsWith(".00")) full.dropLast(3) else full.removeSuffix("0")
    }

    /**
     * What an account holds: the money it started with, plus income into it, minus spending out of it, minus transfers
     * that left it, plus transfers that arrived.
     */
    fun accountBalance(account: MoneyAccountEntity, entries: List<MoneyEntryEntity>): Double {
        var total = account.startBalance
        for (e in entries) {
            when (e.kind) {
                KIND_INCOME -> if (e.accountId == account.id) total += e.amount
                KIND_EXPENSE -> if (e.accountId == account.id) total -= e.amount
                KIND_TRANSFER -> {
                    if (e.accountId == account.id) total -= e.amount
                    if (e.toAccountId == account.id) total += e.amount
                }
            }
        }
        return total
    }

    private fun groupWestern(digits: String): String =
        digits.reversed().chunked(3).joinToString(",").reversed()

    private fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val tail = digits.takeLast(3)
        return head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
    }

    /** "5th", "22nd" and so on. */
    fun ordinal(day: Int): String {
        val suffix = if (day % 100 in 11..13) "th" else when (day % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$day$suffix"
    }
}

/** Works out which monthly items are due to be added as entries. */
object Recurring {
    /** What to add, and the new `lastPosted` to store with the item. */
    data class Plan(val entries: List<MoneyEntryEntity>, val lastPosted: String)

    private const val MAX_MONTHS = 120

    private fun parse(text: String): LocalDate? =
        if (text.isBlank()) null else runCatching { LocalDate.parse(text) }.getOrNull()

    /**
     * Every month from the start (or from the month after the last one added) up to
     * this month, whose charge day has arrived, gets one entry. A charge day the month
     * does not have (the 31st in April) falls on the month's last day. Nothing is added
     * after the end date, before the start date, for a stopped (hidden) item, or in the
     * future. Each entry has a fixed id, so running this twice never doubles anything.
     */
    fun plan(item: MoneyItemEntity, today: LocalDate): Plan {
        val unchanged = Plan(emptyList(), item.lastPosted)
        if (item.type != MoneyItemEntity.MONTHLY || item.archived || item.chargeDay !in 1..31) return unchanged
        val start = parse(item.startDate) ?: return unchanged
        val end = parse(item.endDate)

        val lastMonth = YearMonth.from(today)
        var month = if (item.lastPosted.isNotBlank()) {
            runCatching { YearMonth.parse(item.lastPosted).plusMonths(1) }.getOrNull() ?: return unchanged
        } else {
            YearMonth.from(start)
        }
        if (month.plusMonths(MAX_MONTHS.toLong()).isBefore(lastMonth)) {
            month = lastMonth.minusMonths(MAX_MONTHS - 1L)
        }

        val out = ArrayList<MoneyEntryEntity>()
        var lastPosted = item.lastPosted
        while (!month.isAfter(lastMonth)) {
            val date = month.atDay(minOf(item.chargeDay, month.lengthOfMonth()))
            if (date.isAfter(today)) break
            if (end != null && date.isAfter(end)) break
            if (!date.isBefore(start)) {
                out += MoneyEntryEntity(
                    id = "auto|${item.id}|$month",
                    date = date.toString(),
                    kind = item.kind,
                    categoryId = item.categoryId,
                    name = item.name,
                    amount = item.amount,
                    note = "",
                    itemId = item.id,
                    source = item.source,
                    paidBy = item.paidBy,
                )
            }
            lastPosted = month.toString()
            month = month.plusMonths(1)
        }
        return Plan(out, lastPosted)
    }
}
