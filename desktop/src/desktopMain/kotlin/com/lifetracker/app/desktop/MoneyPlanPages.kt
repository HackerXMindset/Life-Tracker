package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.BudgetTone
import com.lifetracker.app.data.BudgetUsage
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.MoneyBudgets
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyLedgerEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.money.MoneyBook
import com.lifetracker.app.money.typedAmount
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private typealias Do = (suspend () -> Unit) -> Unit

private val SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
private fun toneColor(tone: BudgetTone): Color {
    val p = LocalPaper.current
    return when (tone) {
        BudgetTone.Normal -> p.ink
        BudgetTone.Warning -> p.sun
        BudgetTone.Danger, BudgetTone.Exceeded -> p.bad
    }
}

/** The total budget's one line on the entries page, when there is one. */
@Composable
internal fun BudgetStrip(book: MoneyBook, today: LocalDate, startDay: Int, money: (Double) -> String) {
    val p = LocalPaper.current
    val total = MoneyBudgets.overview(book.budgets, book.entries, book.categories, today, startDay).total ?: return
    PaperCard(Modifier.fillMaxWidth()) {
        Text(
            if (total.remaining >= 0) "Budget: ${money(total.remaining)} left of ${money(total.budget.amount)}" else "Budget: ${money(-total.remaining)} over ${money(total.budget.amount)}",
            fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("budget-strip"),
        )
        Spacer(Modifier.height(6.dp))
        Meter(total.rate.toFloat(), toneColor(total.tone))
    }
}

/** One monthly budget for everything, and one for any main spending category. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BudgetsPage(
    board: MoneyBoard,
    book: MoneyBook,
    today: LocalDate,
    currency: String,
    settings: MoneyView,
    onSettings: (MoneyView) -> Unit,
    act: Do,
) {
    val p = LocalPaper.current
    val money = { value: Double -> MoneyStats.format(value, currency) }
    val overview = MoneyBudgets.overview(book.budgets, book.entries, book.categories, today, settings.monthStartDay)
    val total = overview.total
    var amount by remember(total?.budget) { mutableStateOf(total?.budget?.amount?.let(MoneyStats::amountText).orEmpty()) }
    var category by remember { mutableStateOf("") }
    var categoryAmount by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    PaperCard(Modifier.fillMaxWidth()) {
        Text("Monthly budget", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("${overview.start.format(SHORT_DAY)} to ${overview.end.minusDays(1).format(SHORT_DAY)}, ${overview.daysRemaining} days left", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        if (total == null) {
            Text("No budget set yet.", fontSize = 13.sp, color = p.ink2)
        } else {
            BudgetLine("Total", total, money, "budget-total")
            Text("${money(overview.dailyAvailable)} a day for the rest of it", fontSize = 12.sp, color = p.ink2)
        }
        Spacer(Modifier.height(8.dp))
        FormRow("Budget $currency") {
            Field(amount, "budget-amount", 140.dp) { amount = it; problem = null }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (total == null) "Set budget" else "Change budget",
                {
                    val value = typedAmount(amount)
                    if (value == null) problem = "Enter an amount above zero." else act { board.saveBudget(book.ledger, "", value) }
                },
                Modifier.testTag("budget-save"), small = true,
            )
            if (total != null) {
                PaperButton("Delete all budgets", { act { board.deleteBudget(total.budget) } }, Modifier.testTag("budget-delete"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
    }
    if (total != null) {
        PaperCard(Modifier.fillMaxWidth()) {
            Text("By category", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            overview.categories.forEach { usage ->
                val name = book.category(usage.budget.categoryId)?.name.orEmpty()
                Spacer(Modifier.height(8.dp))
                BudgetLine(name, usage, money, "budget-$name")
                PaperButton("Delete", { act { board.deleteBudget(usage.budget) } }, style = PaperButtonStyle.Ghost, small = true)
            }
            val taken = overview.categories.map { it.budget.categoryId }.toSet()
            val free = book.categories.filter { it.kind == KIND_EXPENSE && !it.archived && it.parentId.isEmpty() && it.id !in taken }
            if (free.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Add a budget for one category", fontSize = 13.sp, color = p.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    free.forEach { c -> PaperPill(c.name, category == c.id, { category = c.id }, Modifier.testTag("budget-cat-${c.name}"), dot = Color(c.color)) }
                }
                Spacer(Modifier.height(8.dp))
                FormRow("Amount") { Field(categoryAmount, "budget-cat-amount", 140.dp) { categoryAmount = it } }
                val value = typedAmount(categoryAmount)
                PaperButton(
                    "Add",
                    {
                        val id = category
                        val typed = value
                        if (id.isNotEmpty() && typed != null) {
                            category = ""
                            categoryAmount = ""
                            act { board.saveBudget(book.ledger, id, typed) }
                        }
                    },
                    Modifier.testTag("budget-cat-save"), small = true, enabled = category.isNotEmpty() && value != null,
                )
            }
        }
    }
    PaperCard(Modifier.fillMaxWidth()) {
        var day by remember(settings.monthStartDay) { mutableStateOf(settings.monthStartDay.toString()) }
        FormRow("Starts on") {
            Field(day, "budget-day", 60.dp) { typed ->
                day = typed
                typed.trim().toIntOrNull()?.takeIf { it in 1..28 }?.let { onSettings(settings.copy(monthStartDay = it)) }
            }
        }
        Text("The day of the month (1 to 28) a budget month starts on. Use the day your money comes in.", fontSize = 12.sp, color = p.ink2)
    }
}

@Composable
private fun BudgetLine(name: String, usage: BudgetUsage, money: (Double) -> String, tag: String) {
    val p = LocalPaper.current
    val left = if (usage.remaining >= 0) "${money(usage.remaining)} left" else "${money(-usage.remaining)} over"
    Text("$name: ${money(usage.used)} of ${money(usage.budget.amount)}, $left", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag(tag))
    Spacer(Modifier.height(4.dp))
    Meter(usage.rate.toFloat(), toneColor(usage.tone))
}

/** Who money came from or went through, and your tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeoplePage(
    board: MoneyBoard,
    book: MoneyBook,
    currency: String,
    settings: MoneyView,
    onSettings: (MoneyView) -> Unit,
    act: Do,
    list: @Composable (String, List<MoneyEntryEntity>) -> Unit,
) {
    val p = LocalPaper.current
    val money = { value: Double -> MoneyStats.format(value, currency) }
    var person by remember { mutableStateOf<String?>(null) }
    var tag by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }

    PaperCard(Modifier.fillMaxWidth()) {
        Text("People", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        MoneyStats.people(book.entries, settings.people).forEach { one ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(one.name, fontSize = 14.sp, color = p.ink)
                    Text("Got ${money(one.received)}  ·  Spent ${money(one.spent)}  ·  Left ${money(one.left)}", fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("person-${one.name}"))
                }
                PaperPill("Entries", person == one.name, { person = if (person == one.name) null else one.name; tag = null }, Modifier.testTag("person-open-${one.name}"))
                if (one.received == 0.0 && one.spent == 0.0 && settings.people.any { MoneyStats.samePerson(it, one.name) }) {
                    PaperButton("Remove", { onSettings(settings.copy(people = settings.people.filterNot { MoneyStats.samePerson(it, one.name) })) }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(typed, "person-new", 200.dp) { typed = it }
            PaperButton(
                "Add person",
                {
                    val name = typed.trim()
                    if (name.isNotEmpty() && settings.people.none { MoneyStats.samePerson(it, name) }) onSettings(settings.copy(people = settings.people + name))
                    typed = ""
                },
                Modifier.testTag("person-add"), small = true, style = PaperButtonStyle.Ghost,
            )
        }
    }

    val counts = MoneyTags.counts(book.entries)
    val names = (book.tags.map { it.name } + counts.keys).distinctBy { it.lowercase() }
    var editing by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Tags", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        if (names.isEmpty()) Text("Type tags on an entry, with commas between them.", fontSize = 12.sp, color = p.ink2)
        names.forEach { name ->
            val count = counts.entries.filter { it.key.equals(name, ignoreCase = true) }.sumOf { it.value }
            val color = book.tags.firstOrNull { it.name == name }?.color ?: MoneyTags.colorAt(names.indexOf(name))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperPill("#$name  $count", tag == name, { tag = if (tag == name) null else name; person = null }, Modifier.testTag("tag-$name"), dot = Color(color))
                Spacer(Modifier.weight(1f))
                PaperButton(if (editing == name) "Close" else "Change", { editing = if (editing == name) null else name }, Modifier.testTag("tag-change-$name"), style = PaperButtonStyle.Ghost, small = true)
                PaperButton(
                    if (asked == name) "Really delete?" else "Delete",
                    { if (asked == name) { tag = null; act { board.deleteTag(name) } } else asked = name },
                    Modifier.testTag("tag-delete-$name"), style = PaperButtonStyle.Ghost, small = true,
                )
            }
            if (editing == name) {
                var newName by remember(name) { mutableStateOf(name) }
                var newColor by remember(name) { mutableStateOf(color) }
                var problem by remember(name) { mutableStateOf<String?>(null) }
                FormRow("Name") { Field(newName, "tag-name", 200.dp) { newName = it; problem = null } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MoneyTags.PALETTE.take(12).forEach { c -> PaperPill(if (c == newColor) "✓" else " ", c == newColor, { newColor = c }, dot = Color(c)) }
                }
                problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
                PaperButton(
                    "Save",
                    {
                        problem = MoneyTags.problem(newName, names.filterNot { it == name })
                        if (problem == null) {
                            val saved = newName.trim()
                            val picked = newColor
                            editing = null
                            tag = null
                            act { board.saveTag(saved, picked, name) }
                        }
                    },
                    Modifier.testTag("tag-save"), small = true,
                )
            }
        }
    }
    person?.let { name -> list(name, book.entries.filter { MoneyStats.samePerson(it.person, name) }) }
    tag?.let { name -> list("#$name", book.entries.filter { e -> MoneyTags.split(e.tags).any { it.equals(name, ignoreCase = true) } }) }
}

/** Separate money books, each with its own entries, budgets, currency and starting money. */
@Composable
internal fun BooksPage(board: MoneyBoard, book: MoneyBook, settings: MoneyView, onSettings: (MoneyView) -> Unit, act: Do) {
    val p = LocalPaper.current
    var editing by remember { mutableStateOf<MoneyLedgerEntity?>(null) }
    var mainOpen by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<String?>(null) }

    fun balance(id: String, start: Double) = MoneyStats.balance(start, MoneyStats.totals(book.everyEntry.filter { it.ledgerId == id }))

    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Money books", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            PaperPill("New book", making, { making = !making; editing = null; mainOpen = false }, Modifier.testTag("book-new"))
        }
        Text("For money you want kept apart, like a trip or a shared flat. Accounts are shared by all books.", fontSize = 12.sp, color = p.ink2)
        val rows = listOf<MoneyLedgerEntity?>(null) + book.ledgers
        rows.forEach { row ->
            val id = row?.id.orEmpty()
            val name = row?.name ?: settings.mainName
            val value = balance(id, row?.startBalance ?: settings.startingBalance)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 14.sp, color = p.ink)
                    Text(MoneyStats.format(value, row?.currency ?: settings.currency), fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("book-balance-$name"))
                }
                PaperPill("Open", book.ledger == id, { onSettings(settings.copy(ledger = id)) }, Modifier.testTag("book-open-$name"))
                PaperButton("Change", { editing = row; mainOpen = row == null; making = false; asked = null }, style = PaperButtonStyle.Ghost, small = true)
                if (row != null) {
                    PaperButton(
                        if (asked == id) "Delete it and its entries?" else "Delete",
                        {
                            if (asked == id) {
                                if (settings.ledger == id) onSettings(settings.copy(ledger = ""))
                                act { board.deleteLedger(id) }
                            } else {
                                asked = id
                            }
                        },
                        Modifier.testTag("book-delete-$name"), style = PaperButtonStyle.Ghost, small = true,
                    )
                }
            }
        }
        val before = editing
        if (before == null && !making && !mainOpen) return@PaperCard
        var name by remember(before, mainOpen) { mutableStateOf(before?.name ?: if (mainOpen) settings.mainName else "") }
        var currency by remember(before, mainOpen) { mutableStateOf(before?.currency ?: settings.currency) }
        var start by remember(before, mainOpen) {
            mutableStateOf((before?.startBalance ?: if (mainOpen) settings.startingBalance else 0.0).takeIf { it != 0.0 }?.let(MoneyStats::amountText).orEmpty())
        }
        var problem by remember(before, mainOpen) { mutableStateOf<String?>(null) }
        Spacer(Modifier.height(10.dp))
        FormRow("Name") { Field(name, "book-name", 220.dp) { name = it; problem = null } }
        FormRow("Currency") { Field(currency, "book-currency", 80.dp) { currency = it } }
        FormRow("Had before") { Field(start, "book-start", 130.dp) { start = it; problem = null } }
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        PaperButton(
            "Save",
            {
                val value = if (start.isBlank()) 0.0 else start.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                val clean = name.trim().take(24)
                if (clean.isEmpty() || value == null) {
                    problem = "Give it a name, and use numbers only for the money."
                } else {
                    val sign = currency.trim().take(4).ifEmpty { settings.currency }
                    if (mainOpen) {
                        onSettings(settings.copy(mainName = clean, currency = sign, startingBalance = value))
                    } else {
                        val fresh = before == null
                        act {
                            val id = board.saveLedger(before, clean, sign, value)
                            if (fresh) onSettings(settings.copy(ledger = id))
                        }
                    }
                    editing = null
                    making = false
                    mainOpen = false
                }
            },
            Modifier.testTag("book-save"), small = true,
        )
    }
}
