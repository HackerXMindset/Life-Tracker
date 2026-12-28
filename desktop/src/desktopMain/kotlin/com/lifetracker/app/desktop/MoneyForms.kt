package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.SOURCE_MINE
import com.lifetracker.app.data.SOURCE_OTHER
import com.lifetracker.app.data.SOURCE_UNSURE
import com.lifetracker.app.money.EntryDraft
import com.lifetracker.app.money.MoneyBook
import com.lifetracker.app.money.typedAmount
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate

/** Pills for the categories of one kind: the main ones, then the chosen one's sub-categories. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryPills(
    categories: List<MoneyCategoryEntity>,
    kind: Int,
    selected: String,
    tag: String,
    pick: (String) -> Unit,
) {
    val visible = categories.filter { it.kind == kind && (!it.archived || it.id == selected) }
    val chosen = visible.firstOrNull { it.id == selected }
    val main = chosen?.parentId?.ifEmpty { chosen.id }
    // A sub-category whose main one is hidden still needs to be reachable.
    val mains = visible.filter { c -> c.parentId.isEmpty() || visible.none { it.id == c.parentId } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        mains.forEach { c -> PaperPill(c.name, c.id == main || c.id == selected, { pick(c.id) }, Modifier.testTag("$tag-cat-${c.name}"), dot = Color(c.color)) }
    }
    val subs = visible.filter { main != null && it.parentId == main }
    if (subs.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            subs.forEach { c -> PaperPill(c.name, c.id == selected, { pick(c.id) }, Modifier.testTag("$tag-cat-${c.name}"), dot = Color(c.color)) }
        }
    }
}

/**
 * One entry, new or changed. [tag] keeps the test names of the two apart. After a new one is saved the kind, category, date and
 * account stay, ready for the next.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryForm(
    before: MoneyEntryEntity?,
    book: MoneyBook,
    today: LocalDate,
    currency: String,
    tag: String,
    save: (MoneyEntryEntity) -> Unit,
    cancel: (() -> Unit)? = null,
) {
    val p = LocalPaper.current
    var draft by remember(before) { mutableStateOf(before?.let { EntryDraft.of(it) } ?: EntryDraft(date = today.toString())) }
    var problem by remember(before) { mutableStateOf<String?>(null) }
    val people = remember(book.entries) { MoneyStats.people(book.entries).map { it.name }.take(8) }
    val accounts = book.accounts.filter { !it.archived || it.id == draft.accountId || it.id == draft.toAccountId }

    fun submit() {
        val built = draft.build(before, book.categories)
        problem = built.problem
        val entry = built.entry ?: return
        save(entry)
        if (before == null) draft = draft.copy(amount = "", name = "", note = "", tags = "", person = "", paidBy = "", source = SOURCE_MINE, excludeFromBudget = false)
    }

    fun change(next: EntryDraft) {
        draft = next
        problem = null
    }

    Column(
        Modifier.onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                submit()
                true
            } else {
                false
            }
        },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(KIND_EXPENSE to "Spent", KIND_INCOME to "Received", KIND_TRANSFER to "Transfer").forEach { (kind, label) ->
                PaperPill(label, draft.kind == kind, { if (kind != draft.kind) change(draft.copy(kind = kind, categoryId = "")) }, Modifier.testTag("$tag-kind-$kind"))
            }
        }
        Spacer(Modifier.height(10.dp))
        FormRow("Amount $currency") {
            Field(draft.amount, "$tag-amount", 160.dp) { change(draft.copy(amount = it)) }
            val sum = draft.amount.takeIf { t -> t.any { it in "+-*xX×÷/" } }?.let(::typedAmount)
            if (sum != null) Text("  = ${MoneyStats.format(sum, currency)}", fontSize = 13.sp, color = p.ink2)
        }
        if (draft.kind != KIND_TRANSFER) {
            CategoryPills(book.categories, draft.kind, draft.categoryId, tag) { change(draft.copy(categoryId = it)) }
            Spacer(Modifier.height(10.dp))
        }
        FormRow(if (draft.kind == KIND_INCOME) "From" else "What") { Field(draft.name, "$tag-name", 280.dp) { change(draft.copy(name = it)) } }
        FormRow("Date") {
            Field(draft.date, "$tag-date", 130.dp) { change(draft.copy(date = it)) }
            Spacer(Modifier.width(8.dp))
            PaperPill("Today", draft.date == today.toString(), { change(draft.copy(date = today.toString())) })
            PaperPill("Yesterday", draft.date == today.minusDays(1).toString(), { change(draft.copy(date = today.minusDays(1).toString())) })
        }
        if (draft.kind == KIND_TRANSFER) {
            if (accounts.size < 2) {
                Text("A transfer needs two accounts. Add them under Accounts below.", fontSize = 12.sp, color = p.ink2)
            } else {
                Text("From account", fontSize = 13.sp, color = p.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.forEach { a -> PaperPill(a.name, draft.accountId == a.id, { change(draft.copy(accountId = a.id)) }, Modifier.testTag("$tag-from-${a.name}")) }
                }
                Text("To account", fontSize = 13.sp, color = p.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.forEach { a -> PaperPill(a.name, draft.toAccountId == a.id, { change(draft.copy(toAccountId = a.id)) }, Modifier.testTag("$tag-to-${a.name}")) }
                }
            }
        } else if (accounts.isNotEmpty()) {
            Text("Account", fontSize = 13.sp, color = p.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperPill("None", draft.accountId.isEmpty(), { change(draft.copy(accountId = "")) })
                accounts.forEach { a -> PaperPill(a.name, draft.accountId == a.id, { change(draft.copy(accountId = a.id)) }, Modifier.testTag("$tag-account-${a.name}")) }
            }
        }
        if (draft.kind == KIND_EXPENSE) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(SOURCE_MINE, SOURCE_OTHER, SOURCE_UNSURE).forEach { s ->
                    PaperPill(MoneyStats.sourceLabel(s), draft.source == s, { change(draft.copy(source = s)) }, Modifier.testTag("$tag-source-$s"))
                }
            }
            Text(MoneyStats.sourceHelp(draft.source), fontSize = 12.sp, color = p.ink2)
            if (draft.source == SOURCE_OTHER) FormRow("Who paid") { Field(draft.paidBy, "$tag-paid-by", 200.dp) { change(draft.copy(paidBy = it)) } }
            Spacer(Modifier.height(6.dp))
            PaperPill("Leave out of budgets", draft.excludeFromBudget, { change(draft.copy(excludeFromBudget = !draft.excludeFromBudget)) })
        }
        Spacer(Modifier.height(8.dp))
        if (draft.kind == KIND_INCOME || (draft.kind == KIND_EXPENSE && draft.source == SOURCE_MINE)) {
            FormRow("Person") { Field(draft.person, "$tag-person", 200.dp) { change(draft.copy(person = it)) } }
            if (people.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    people.forEach { name -> PaperPill(name, MoneyStats.samePerson(draft.person, name), { change(draft.copy(person = name)) }) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        FormRow("Tags") { Field(draft.tags, "$tag-tags", 280.dp) { change(draft.copy(tags = it)) } }
        FormRow("Note") { Field(draft.note, "$tag-note", 280.dp) { change(draft.copy(note = it)) } }
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("$tag-problem")) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(if (before == null) "Add" else "Save", ::submit, Modifier.testTag("$tag-save"), small = true)
            if (cancel != null) PaperButton("Cancel", cancel, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}
