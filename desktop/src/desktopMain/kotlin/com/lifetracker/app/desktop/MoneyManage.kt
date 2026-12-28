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
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyAccountTypes
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.data.SOURCE_MINE
import com.lifetracker.app.data.SOURCE_OTHER
import com.lifetracker.app.data.SOURCE_UNSURE
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.money.MoneyBook
import com.lifetracker.app.money.typedAmount
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate

private typealias Act = (suspend () -> Unit) -> Unit

/** What is added by itself every month, and the quick buttons. */
@Composable
internal fun SavedItemsCard(board: MoneyBoard, book: MoneyBook, currency: String, act: Act) {
    val p = LocalPaper.current
    var adding by remember { mutableStateOf<Int?>(null) }
    var changing by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Every month and quick buttons", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            PaperPill("New monthly", adding == MoneyItemEntity.MONTHLY, { adding = if (adding == MoneyItemEntity.MONTHLY) null else MoneyItemEntity.MONTHLY }, Modifier.testTag("item-new-monthly"))
            PaperPill("New quick button", adding == MoneyItemEntity.OFTEN, { adding = if (adding == MoneyItemEntity.OFTEN) null else MoneyItemEntity.OFTEN }, Modifier.testTag("item-new-quick"))
        }
        Text("Monthly ones are added to the main book when Kairos is running, or the next time it starts.", fontSize = 12.sp, color = p.ink2)
        adding?.let { type ->
            Spacer(Modifier.height(8.dp))
            ItemForm(null, type, book, board.today(), currency) { item, logNow ->
                adding = null
                act { board.saveItem(item, logNow, book.ledger) }
            }
        }
        book.items.forEach { item ->
            val monthly = item.type == MoneyItemEntity.MONTHLY
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("item-${item.name}"))
                    val kind = if (item.kind == KIND_INCOME) "income" else "spending"
                    val whenText = if (monthly) "every month on the ${MoneyStats.ordinal(item.chargeDay)}" else "quick button"
                    Text("${MoneyStats.format(item.amount, currency)} $kind, $whenText" + if (item.archived) "  ·  stopped" else "", fontSize = 12.sp, color = p.ink2)
                }
                PaperButton(if (changing == item.id) "Close" else "Change", { changing = if (changing == item.id) null else item.id; asked = null }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton(
                    if (item.archived) "Bring back" else "Stop",
                    { act { board.setItemHidden(item, !item.archived) } }, style = PaperButtonStyle.Ghost, small = true,
                )
                PaperButton(
                    if (asked == item.id) "Really delete?" else "Delete",
                    { if (asked == item.id) act { board.deleteItem(item) } else asked = item.id },
                    Modifier.testTag("item-delete-${item.name}"), style = PaperButtonStyle.Ghost, small = true,
                )
            }
            if (changing == item.id) {
                ItemForm(item, item.type, book, board.today(), currency) { changed, _ ->
                    changing = null
                    act { board.saveItem(changed, false) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemForm(
    before: MoneyItemEntity?,
    type: Int,
    book: MoneyBook,
    today: LocalDate,
    currency: String,
    save: (MoneyItemEntity, Boolean) -> Unit,
) {
    val p = LocalPaper.current
    val monthly = type == MoneyItemEntity.MONTHLY
    var kind by remember(before) { mutableStateOf(before?.kind ?: KIND_EXPENSE) }
    var name by remember(before) { mutableStateOf(before?.name.orEmpty()) }
    var amount by remember(before) { mutableStateOf(before?.let { MoneyStats.amountText(it.amount) }.orEmpty()) }
    var categoryId by remember(before) { mutableStateOf(before?.categoryId.orEmpty()) }
    var day by remember(before) { mutableStateOf((before?.chargeDay?.takeIf { it > 0 } ?: today.dayOfMonth).toString()) }
    var start by remember(before) { mutableStateOf(before?.startDate?.ifEmpty { null } ?: today.toString()) }
    var end by remember(before) { mutableStateOf(before?.endDate.orEmpty()) }
    var source by remember(before) { mutableStateOf(before?.source ?: SOURCE_MINE) }
    var paidBy by remember(before) { mutableStateOf(before?.paidBy.orEmpty()) }
    var logNow by remember { mutableStateOf(true) }
    var problem by remember(before) { mutableStateOf<String?>(null) }

    fun submit() {
        val value = typedAmount(amount)
        val category = book.categories.firstOrNull { it.id == categoryId && it.kind == kind }
        val dayNumber = day.trim().toIntOrNull()
        val from = runCatching { LocalDate.parse(start.trim()) }.getOrNull()
        val to = if (end.isBlank()) null else runCatching { LocalDate.parse(end.trim()) }.getOrNull()
        problem = when {
            name.isBlank() -> "Give it a name."
            value == null -> "Enter an amount above zero."
            category == null -> "Choose a category."
            monthly && (dayNumber == null || dayNumber !in 1..31) -> "The day must be between 1 and 31."
            monthly && (from == null || (end.isNotBlank() && to == null)) -> "Write dates as 2026-12-28."
            monthly && to != null && to.isBefore(from) -> "The end date is before the start date."
            else -> null
        }
        if (problem != null) return
        val expense = kind == KIND_EXPENSE
        save(
            MoneyItemEntity(
                id = before?.id ?: MoneyStats.newId(), name = name.trim(), kind = kind, categoryId = category!!.id, amount = value!!,
                type = type, chargeDay = if (monthly) dayNumber!! else 0, startDate = if (monthly) from.toString() else "",
                endDate = if (monthly) to?.toString().orEmpty() else "", lastPosted = before?.lastPosted.orEmpty(),
                archived = before?.archived ?: false, sortOrder = before?.sortOrder ?: -1,
                source = if (expense) source else SOURCE_MINE,
                paidBy = if (expense && source == SOURCE_OTHER) paidBy.trim() else "",
            ),
            logNow && before == null && !monthly,
        )
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaperPill("Spent", kind == KIND_EXPENSE, { kind = KIND_EXPENSE; categoryId = "" })
            PaperPill("Received", kind == KIND_INCOME, { kind = KIND_INCOME; categoryId = "" }, Modifier.testTag("item-income"))
        }
        Spacer(Modifier.height(8.dp))
        FormRow("Name") { Field(name, "item-name", 240.dp) { name = it; problem = null } }
        FormRow("Amount $currency") { Field(amount, "item-amount", 130.dp) { amount = it; problem = null } }
        CategoryPills(book.categories, kind, categoryId, "item") { categoryId = it; problem = null }
        Spacer(Modifier.height(8.dp))
        if (monthly) {
            FormRow("Day") { Field(day, "item-day", 60.dp) { day = it; problem = null } }
            FormRow("Starts") { Field(start, "item-start", 130.dp) { start = it; problem = null } }
            FormRow("Ends") {
                Field(end, "item-end", 130.dp) { end = it; problem = null }
                Text("may be left empty", fontSize = 12.sp, color = p.ink2)
            }
        }
        if (kind == KIND_EXPENSE) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(SOURCE_MINE, SOURCE_OTHER, SOURCE_UNSURE).forEach { s -> PaperPill(MoneyStats.sourceLabel(s), source == s, { source = s }) }
            }
            if (source == SOURCE_OTHER) FormRow("Who paid") { Field(paidBy, "item-paid-by", 200.dp) { paidBy = it } }
            Spacer(Modifier.height(8.dp))
        }
        if (!monthly && before == null) PaperPill("Log it once now", logNow, { logNow = !logNow })
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        Spacer(Modifier.height(6.dp))
        PaperButton("Save", ::submit, Modifier.testTag("item-save"), small = true)
    }
}

/** Your own categories: add, rename, recolour, put one under another, and delete or hide. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoriesCard(board: MoneyBoard, book: MoneyBook, act: Act, say: (String) -> Unit) {
    val p = LocalPaper.current
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    var making by remember { mutableStateOf<Int?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Categories", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            PaperButton(if (open) "Close" else "Edit", { open = !open; editing = null; making = null }, Modifier.testTag("categories-open"), style = PaperButtonStyle.Ghost, small = true)
        }
        if (!open) return@PaperCard
        listOf(KIND_EXPENSE to "Spending", KIND_INCOME to "Income").forEach { (kind, title) ->
            Spacer(Modifier.height(8.dp))
            Text(title, fontSize = 13.sp, color = p.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                book.categories.filter { it.kind == kind }.forEach { c ->
                    PaperPill(c.name + if (c.archived) " (hidden)" else "", editing?.id == c.id, { editing = c; making = null }, Modifier.testTag("category-${c.name}"), dot = Color(c.color))
                }
                PaperPill("+ New", making == kind, { making = kind; editing = null }, Modifier.testTag("category-new-$kind"))
            }
        }
        val before = editing
        val kind = before?.kind ?: making ?: return@PaperCard
        var name by remember(before, kind) { mutableStateOf(before?.name.orEmpty()) }
        var color by remember(before, kind) { mutableStateOf(before?.color ?: MoneyTags.colorAt(book.categories.size)) }
        var parent by remember(before, kind) { mutableStateOf(before?.parentId.orEmpty()) }
        var problem by remember(before, kind) { mutableStateOf<String?>(null) }
        val hasChildren = before != null && book.categories.any { it.parentId == before.id }
        val parents = book.categories.filter { it.kind == kind && it.parentId.isEmpty() && !it.archived && it.id != before?.id }
        Spacer(Modifier.height(10.dp))
        FormRow("Name") { Field(name, "category-name", 220.dp) { name = it; problem = null } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (listOf(color) + MoneyTags.PALETTE.filter { it != color }).take(12).forEach { c ->
                PaperPill(if (c == color) "✓" else " ", c == color, { color = c }, dot = Color(c))
            }
        }
        if (!hasChildren && parents.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Under", fontSize = 13.sp, color = p.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperPill("Nothing", parent.isEmpty(), { parent = "" })
                parents.forEach { c -> PaperPill(c.name, parent == c.id, { parent = c.id }, Modifier.testTag("category-under-${c.name}")) }
            }
        }
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                "Save",
                {
                    val clean = name.trim()
                    when {
                        clean.isEmpty() -> problem = "Give it a name."
                        book.categories.any { it.kind == kind && it.id != before?.id && it.name.equals(clean, ignoreCase = true) } -> problem = "That name is taken."
                        else -> {
                            val saved = before?.copy(name = clean, color = color, parentId = parent, archived = false)
                                ?: MoneyCategoryEntity(MoneyStats.newId(), clean, color, kind, -1, false, "tag", parent)
                            editing = null
                            making = null
                            act { board.saveCategory(saved) }
                        }
                    }
                },
                Modifier.testTag("category-save"), small = true,
            )
            if (before != null) {
                PaperButton(
                    "Delete",
                    {
                        editing = null
                        act { if (!board.removeCategory(before)) say("${before.name} is used by entries, so it is hidden instead of deleted.") }
                    },
                    Modifier.testTag("category-delete"), style = PaperButtonStyle.Ghost, small = true,
                )
            }
        }
    }
}

/** Where the money is kept, and what each holds now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountsCard(board: MoneyBoard, book: MoneyBook, currency: String, act: Act) {
    val p = LocalPaper.current
    var editing by remember { mutableStateOf<MoneyAccountEntity?>(null) }
    var making by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Accounts", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            PaperPill("New account", making, { making = !making; editing = null }, Modifier.testTag("account-new"))
        }
        book.accounts.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontSize = 14.sp, color = p.ink)
                    Text(MoneyAccountTypes.label(a.type), fontSize = 12.sp, color = p.ink2)
                }
                val balance = MoneyStats.accountBalance(a, book.everyEntry)
                Text(MoneyStats.format(balance, currency), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (balance < 0) p.bad else p.ink, modifier = Modifier.testTag("account-balance-${a.name}"))
                PaperButton("Change", { editing = a; making = false; asked = null }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton(
                    if (asked == a.id) "Really delete?" else "Delete",
                    { if (asked == a.id) act { board.deleteAccount(a) } else asked = a.id },
                    style = PaperButtonStyle.Ghost, small = true,
                )
            }
        }
        val before = editing
        if (before == null && !making) return@PaperCard
        var name by remember(before) { mutableStateOf(before?.name.orEmpty()) }
        var type by remember(before) { mutableStateOf(before?.type ?: "bank") }
        var start by remember(before) { mutableStateOf(before?.startBalance?.takeIf { it != 0.0 }?.let(MoneyStats::amountText).orEmpty()) }
        var problem by remember(before) { mutableStateOf<String?>(null) }
        Spacer(Modifier.height(10.dp))
        FormRow("Name") { Field(name, "account-name", 220.dp) { name = it; problem = null } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MoneyAccountTypes.all.forEach { t -> PaperPill(MoneyAccountTypes.label(t), type == t, { type = t }) }
        }
        Spacer(Modifier.height(8.dp))
        FormRow("Had before") { Field(start, "account-start", 130.dp) { start = it; problem = null } }
        Text("A credit card you owe on starts below zero, like -2000.", fontSize = 12.sp, color = p.ink2)
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        PaperButton(
            "Save",
            {
                val value = if (start.isBlank()) 0.0 else start.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                if (name.isBlank() || value == null) {
                    problem = "Give it a name, and use numbers only for the money."
                } else {
                    val saved = before?.copy(name = name.trim(), type = type, startBalance = value)
                        ?: MoneyAccountEntity(MoneyStats.newId(), name.trim(), type, MoneyTags.colorAt(book.accounts.size), -1, false, value)
                    editing = null
                    making = false
                    act { board.saveAccount(saved) }
                }
            },
            Modifier.testTag("account-save"), small = true,
        )
    }
}
