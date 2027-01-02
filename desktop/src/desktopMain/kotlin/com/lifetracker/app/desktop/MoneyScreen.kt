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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.RangeChoice
import com.lifetracker.app.data.RangeMode
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.money.MoneyBook
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val MONEY_DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private const val PAGE = 60

private class MoneyUndo(val words: String, val run: suspend () -> Unit)

/** The Money page: the balance, adding what you spent or received, the list, and what repeats. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoneyScreen(
    board: MoneyBoard,
    modifier: Modifier = Modifier,
    settings: MoneyView = MoneyView(),
    onSettings: (MoneyView) -> Unit = {},
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    val book by remember(board, settings.ledger) { board.watch(settings.ledger) }.collectAsState(null)
    var page by remember { mutableStateOf(MoneyPage.Entries) }
    var undo by remember { mutableStateOf<MoneyUndo?>(null) }
    var said by remember { mutableStateOf<String?>(null) }

    fun act(work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                said = "Could not save: ${e.message ?: e.javaClass.simpleName}."
            }
        }
    }

    val today = board.today()
    LaunchedEffect(board, today) { act { board.start() } }

    val shown = book ?: return
    // An extra book has its own currency and starting money; the main one's are kept with this PC's settings.
    val ledger = shown.ledgers.firstOrNull { it.id == shown.ledger }
    val currency = ledger?.currency ?: settings.currency
    val money = { value: Double -> MoneyStats.format(value, currency) }

    fun added(entry: MoneyEntryEntity) {
        said = null
        undo = MoneyUndo("Added ${entry.name}, ${money(entry.amount)}.") { board.delete(entry) }
    }

    val change: (MoneyEntryEntity) -> Unit = { entry -> act { board.save(entry) } }
    val remove: (MoneyEntryEntity) -> Unit = { entry ->
        act {
            board.delete(entry)
            undo = MoneyUndo("Deleted ${entry.name}.") { board.save(entry) }
        }
    }

    @Composable
    fun list(title: String, entries: List<MoneyEntryEntity>) = Entries(title, shown, entries, today, currency, change, remove)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MoneyPage.entries.forEach { one -> PaperPill(one.label, page == one, { page = one }, Modifier.testTag("money-page-${one.name}")) }
        }
        if (ledger != null) Text("Book: ${ledger.name}", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("money-book"))
        said?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("money-said")) }
        undo?.let { u ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(u.words, fontSize = 13.sp, color = p.ink)
                PaperButton("Undo", { undo = null; act(u.run) }, Modifier.testTag("money-undo"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        when (page) {
            MoneyPage.Entries -> {
                Balance(shown, today, settings, currency, ledger?.startBalance, onSettings)
                BudgetStrip(shown, today, settings.monthStartDay, money)
                QuickLog(shown, money) { item -> act { added(board.log(item, shown.ledger)) } }
                PaperCard(Modifier.fillMaxWidth()) {
                    Text("New entry", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                    Spacer(Modifier.height(8.dp))
                    EntryForm(null, shown, today, currency, "entry", save = { typed ->
                        val entry = typed.copy(ledgerId = shown.ledger)
                        act { board.save(entry); added(entry) }
                    })
                }
                val (low, high) = MoneyRange.bounds(settings.range, today)
                val inRange = shown.entries.filter { MoneyRange.contains(it.date, low, high) }
                list("Entries", inRange)
                ByCategory(shown, inRange, money)
                SavedItemsCard(board, shown, currency, ::act)
                CategoriesCard(board, shown, ::act) { said = it }
                AccountsCard(board, shown, currency, ::act)
            }
            MoneyPage.Stats -> MoneyStatsPage(shown, today, currency)
            MoneyPage.Calendar -> MoneyCalendarPage(shown, today, currency) { title, entries -> list(title, entries) }
            MoneyPage.Budgets -> BudgetsPage(board, shown, today, currency, settings, onSettings, ::act)
            MoneyPage.People -> PeoplePage(board, shown, currency, settings, onSettings, ::act) { title, entries -> list(title, entries) }
            MoneyPage.Books -> BooksPage(board, shown, settings, onSettings, ::act)
        }
    }
}

/** The pages inside Money. */
internal enum class MoneyPage(val label: String) {
    Entries("Entries"), Stats("Stats"), Calendar("Calendar"), Budgets("Budgets"), People("People and tags"), Books("Books"),
}

/** What the Money page remembers on this PC. */
data class MoneyView(
    val currency: String = DEFAULT_CURRENCY,
    val startingBalance: Double = 0.0,
    val range: RangeChoice = RangeChoice(),
    val ledger: String = "",
    val mainName: String = "Main",
    val monthStartDay: Int = 1,
    val people: List<String> = emptyList(),
) {
    companion object {
        const val DEFAULT_CURRENCY = "₹"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Balance(
    book: MoneyBook,
    today: LocalDate,
    settings: MoneyView,
    currency: String,
    /** The open extra book's starting money, or null in the main book. */
    bookStart: Double?,
    onSettings: (MoneyView) -> Unit,
) {
    val p = LocalPaper.current
    var editing by remember { mutableStateOf(false) }
    val range = settings.range
    val (low, high) = MoneyRange.bounds(range, today)
    val totals = MoneyStats.totals(book.entries.filter { MoneyRange.contains(it.date, low, high) })
    // Money you started with counts once, so only in the all-time balance, as on the phone.
    val balance = MoneyStats.balance(if (range.mode == RangeMode.All) bookStart ?: settings.startingBalance else 0.0, totals)
    fun money(value: Double) = MoneyStats.format(value, currency)

    PaperCard(Modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RangeMode.entries.forEach { mode ->
                PaperPill(mode.label, range.mode == mode, {
                    val from = range.from ?: today.withDayOfMonth(1)
                    onSettings(settings.copy(range = range.copy(mode = mode, from = from, to = range.to ?: today)))
                }, Modifier.testTag("range-${mode.name}"))
            }
        }
        if (range.mode == RangeMode.Custom) {
            var from by remember { mutableStateOf(range.from?.toString().orEmpty()) }
            var to by remember { mutableStateOf(range.to?.toString().orEmpty()) }
            fun apply() {
                val a = runCatching { LocalDate.parse(from.trim()) }.getOrNull()
                val b = runCatching { LocalDate.parse(to.trim()) }.getOrNull()
                if (a != null && b != null) onSettings(settings.copy(range = range.copy(from = a, to = b)))
            }
            Spacer(Modifier.height(8.dp))
            FormRow("From") { Field(from, "range-from", 130.dp) { from = it; apply() } }
            FormRow("To") { Field(to, "range-to", 130.dp) { to = it; apply() } }
        }
        Spacer(Modifier.height(10.dp))
        Text(if (range.mode == RangeMode.All) "Total balance" else "Balance · ${MoneyRange.label(range)}", fontSize = 12.sp, color = p.ink2)
        Text(money(balance), fontWeight = FontWeight.Bold, fontSize = 26.sp, color = if (balance < 0) p.bad else p.ink, modifier = Modifier.testTag("money-balance"))
        Text("Spent ${money(totals.spent)}  ·  In ${money(totals.income)}", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("money-totals"))
        if (totals.paidByOthers > 0 || totals.toDecide > 0) {
            Text("Paid by others ${money(totals.paidByOthers)}  ·  To decide ${money(totals.toDecide)}", fontSize = 12.sp, color = p.ink2)
        }
        if (bookStart != null) return@PaperCard
        Spacer(Modifier.height(8.dp))
        PaperButton(if (editing) "Close" else "Money settings", { editing = !editing }, Modifier.testTag("money-settings"), style = PaperButtonStyle.Ghost, small = true)
        if (editing) {
            var currency by remember { mutableStateOf(settings.currency) }
            var start by remember { mutableStateOf(if (settings.startingBalance == 0.0) "" else MoneyStats.amountText(settings.startingBalance)) }
            var wrong by remember { mutableStateOf<String?>(null) }
            Spacer(Modifier.height(8.dp))
            FormRow("Currency") { Field(currency, "money-currency", 80.dp) { currency = it } }
            FormRow("Had before") { Field(start, "money-start", 130.dp) { start = it } }
            Text("Money you had before you began logging. It counts in the all-time balance.", fontSize = 12.sp, color = p.ink2)
            wrong?.let { Text(it, fontSize = 13.sp, color = p.bad) }
            PaperButton(
                "Save",
                {
                    val value = if (start.isBlank()) 0.0 else start.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                    if (value == null) {
                        wrong = "Use numbers only."
                    } else {
                        onSettings(settings.copy(currency = currency.trim().take(4).ifEmpty { MoneyView.DEFAULT_CURRENCY }, startingBalance = value))
                        editing = false
                    }
                },
                Modifier.testTag("money-settings-save"), small = true,
            )
        }
    }
}

/** The things you log often: one press logs today's. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickLog(book: MoneyBook, money: (Double) -> String, log: (MoneyItemEntity) -> Unit) {
    val often = book.items.filter { it.type == MoneyItemEntity.OFTEN && !it.archived }
    if (often.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        often.forEach { item ->
            PaperButton("${item.name} ${money(item.amount)}", { log(item) }, Modifier.testTag("quick-${item.name}"), style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

private fun dayName(date: String, today: LocalDate): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(MONEY_DAY)
    }
}

/** The entries of the chosen stretch of time, a day at a time, with search. */
@Composable
private fun Entries(
    title: String,
    book: MoneyBook,
    entries: List<MoneyEntryEntity>,
    today: LocalDate,
    currency: String,
    save: (MoneyEntryEntity) -> Unit,
    delete: (MoneyEntryEntity) -> Unit,
) {
    val p = LocalPaper.current
    var query by remember { mutableStateOf("") }
    var limit by remember { mutableStateOf(PAGE) }
    var changing by remember { mutableStateOf<String?>(null) }
    val found = entries.filter { MoneyStats.matches(it, book.category(it.categoryId)?.name.orEmpty(), query) }
    fun money(value: Double) = MoneyStats.format(value, currency)

    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            Text("Search", fontSize = 13.sp, color = p.ink2)
            Field(query, "money-search", 220.dp) { query = it; limit = PAGE }
        }
        if (found.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(if (query.isBlank()) "Nothing here yet." else "Nothing matches.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("money-empty"))
        }
        val visible = found.take(limit)
        visible.groupBy { it.date }.forEach { (date, list) ->
            // The day's totals are of everything found on it, not only of what fits on this page.
            val day = MoneyStats.totals(found.filter { it.date == date })
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
                Text(dayName(date, today), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
                Spacer(Modifier.weight(1f))
                Text("Spent ${money(day.spent)}  ·  In ${money(day.income)}", fontSize = 12.sp, color = p.ink2)
            }
            list.forEach { e ->
                RightClickMenu({
                    listOf(MenuChoice("Change this entry") { changing = e.id }, MenuChoice("Delete this entry") { delete(e) })
                }) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("money-entry-${e.name}"))
                            val about = listOfNotNull(
                                if (e.kind == KIND_TRANSFER) {
                                    "${book.account(e.accountId)?.name ?: "?"} → ${book.account(e.toAccountId)?.name ?: "?"}"
                                } else {
                                    book.category(e.categoryId)?.name
                                },
                                book.account(e.accountId)?.name.takeIf { e.kind != KIND_TRANSFER },
                                e.person.takeIf { it.isNotBlank() },
                                MoneyStats.sourceNote(e.source, e.paidBy),
                                e.tags.takeIf { it.isNotBlank() }?.split(",")?.joinToString(" ") { "#$it" },
                                e.note.takeIf { it.isNotBlank() },
                            ).joinToString("  ·  ")
                            Text(about, fontSize = 12.sp, color = p.ink2)
                        }
                        val sign = if (e.kind == KIND_INCOME) "+" else if (e.kind == KIND_EXPENSE) "−" else ""
                        Text(sign + money(e.amount), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (e.kind == KIND_INCOME) p.accent else p.ink)
                        PaperButton(
                            if (changing == e.id) "Close" else "Change", { changing = if (changing == e.id) null else e.id },
                            Modifier.testTag("money-change-${e.name}"), style = PaperButtonStyle.Ghost, small = true,
                        )
                        PaperButton("Delete", { delete(e) }, Modifier.testTag("money-delete-${e.name}"), style = PaperButtonStyle.Ghost, small = true)
                    }
                }
                if (changing == e.id) {
                    EntryForm(e, book, today, currency, "edit", save = { changing = null; save(it) }, cancel = { changing = null })
                }
            }
        }
        if (found.size > limit) {
            Spacer(Modifier.height(8.dp))
            PaperButton("Show more (${found.size - limit} left)", { limit += PAGE }, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

/** Where the money went, and where it came from, in the chosen stretch of time. */
@Composable
internal fun ByCategory(book: MoneyBook, entries: List<MoneyEntryEntity>, money: (Double) -> String) {
    val p = LocalPaper.current
    val spent = MoneyStats.byCategory(entries.filter(MoneyStats::countsAgainstAllowance), KIND_EXPENSE)
    val income = MoneyStats.byCategory(entries, KIND_INCOME)
    if (spent.isEmpty() && income.isEmpty()) return
    PaperCard(Modifier.fillMaxWidth()) {
        listOf("Where it went" to spent, "Where it came from" to income).filter { it.second.isNotEmpty() }.forEach { (title, parts) ->
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            val all = parts.sumOf { it.second }
            parts.forEach { (id, total) ->
                val category = book.category(id)
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(category?.name ?: "No category", fontSize = 13.sp, color = p.ink, modifier = Modifier.width(180.dp))
                    Text("${money(total)}  ·  ${Math.round(total / all * 100)}%", fontSize = 13.sp, color = p.ink2)
                }
                Meter((total / all).toFloat(), category?.let { Color(it.color) } ?: p.ink2)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
