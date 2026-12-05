package com.lifetracker.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifetracker.app.R
import com.lifetracker.app.data.BcCalc
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.SOURCE_MINE
import com.lifetracker.app.data.SOURCE_OTHER
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperBackground
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperPill
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlinx.coroutines.delay

private val DATE_CHIP = DateTimeFormatter.ofPattern("MMM d")
private val DATE_CHIP_YEAR = DateTimeFormatter.ofPattern("MMM d, yyyy")

/**
 * The Add screen, drawn the way BeeCount draws it (header with Expense / Income / Transfer, amount card, category grid,
 * details card, keypad) but in the paper colours. A full-screen window, so it sits over the bottom bar and gets the whole
 * height. [initial] is the entry being changed, or null for a new one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BcRecordScreen(
    initial: MoneyEntryEntity?,
    startKind: Int,
    categories: List<MoneyCategoryEntity>,
    accounts: List<MoneyAccountEntity>,
    currency: String,
    columns: Int,
    people: List<String>,
    knownTags: List<String>,
    startPerson: String,
    pickedCategoryId: String?,
    onSave: (MoneyEntryEntity) -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onNewCategory: (kind: Int) -> Unit,
    onCreateAccount: (MoneyAccountEntity) -> Unit,
    onColumns: (Int) -> Unit,
    onCurrency: () -> Unit,
    /** The day a brand new entry starts on (today when null), e.g. from a day of the Calendar. */
    startDate: LocalDate? = null,
    /** False when an existing entry is being changed (no "Save & add another", no draft warning). */
    isNew: Boolean = initial == null,
) {
    val p = LocalPaper.current
    val pickDate = rememberDatePicker()
    val imeUp = WindowInsets.isImeVisible

    var tab by remember { mutableIntStateOf(initial?.kind ?: startKind) }
    var calc by remember { mutableStateOf(initial?.let { BcCalc.of(it.amount) } ?: BcCalc()) }
    var note by remember { mutableStateOf(initial?.name.orEmpty()) }
    var categoryId by remember { mutableStateOf(initial?.categoryId?.takeIf { it.isNotEmpty() }) }
    var expandedId by remember { mutableStateOf(categories.firstOrNull { it.id == categoryId }?.parentId?.takeIf { it.isNotEmpty() }) }
    var date by remember { mutableStateOf(parseDateOrNull(initial?.date.orEmpty()) ?: startDate ?: LocalDate.now()) }
    var accountId by remember { mutableStateOf(initial?.accountId.orEmpty()) }
    var toAccountId by remember { mutableStateOf(initial?.toAccountId.orEmpty()) }
    var tags by remember { mutableStateOf(initial?.tags.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }) }
    var person by remember { mutableStateOf(initial?.person ?: startPerson) }
    var source by remember { mutableIntStateOf(initial?.source ?: SOURCE_MINE) }
    var excludeBudget by remember { mutableStateOf(initial?.excludeFromBudget ?: false) }
    var paidBy by remember { mutableStateOf(initial?.paidBy.orEmpty()) }

    // 0 none, 1 account, 2 transfer from, 3 transfer to.
    var accountSheet by remember { mutableIntStateOf(0) }
    var showMore by remember { mutableStateOf(false) }
    var showTags by remember { mutableStateOf(false) }
    var showPerson by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val transfer = tab == KIND_TRANSFER
    val expense = tab == KIND_EXPENSE
    val visible = categories.filter { it.kind == tab && (!it.archived || it.id == categoryId) }
    val mains = visible.filter { it.parentId.isEmpty() }
    fun kidsOf(id: String) = visible.filter { it.parentId == id }

    LaunchedEffect(pickedCategoryId) {
        val made = categories.firstOrNull { it.id == pickedCategoryId } ?: return@LaunchedEffect
        categoryId = made.id
        expandedId = made.parentId.takeIf { it.isNotEmpty() }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(1800)
            toast = null
        }
    }

    val amount = calc.value()
    val canSave = amount > 0.0 && if (transfer) {
        accountId.isNotEmpty() && toAccountId.isNotEmpty() && accountId != toAccountId
    } else {
        categories.any { it.id == categoryId }
    }

    fun build(): MoneyEntryEntity? {
        if (!canSave) return null
        val category = categories.firstOrNull { it.id == categoryId }
        return MoneyEntryEntity(
            id = initial?.id ?: com.lifetracker.app.data.MoneyStats.newId(),
            date = date.toString(),
            kind = tab,
            categoryId = if (transfer) "" else category?.id.orEmpty(),
            name = note.trim().ifEmpty { if (transfer) "Transfer" else category?.name.orEmpty() },
            amount = amount,
            note = initial?.note.orEmpty(),
            itemId = initial?.itemId.orEmpty(),
            source = if (expense) source else SOURCE_MINE,
            paidBy = if (expense && source == SOURCE_OTHER) paidBy.trim() else "",
            person = if (!transfer && (!expense || source == SOURCE_MINE)) person.trim() else "",
            accountId = accountId,
            toAccountId = if (transfer) toAccountId else "",
            tags = tags.joinToString(","),
            excludeFromBudget = expense && excludeBudget,
        )
    }

    fun requestClose() {
        if (isNew && (amount > 0.0 || note.isNotBlank() || tags.isNotEmpty())) showDiscard = true else onDismiss()
    }

    fun switchTab(next: Int) {
        if (next == tab) return
        tab = next
        categoryId = null
        expandedId = null
        if (next != KIND_TRANSFER) toAccountId = ""
    }

    Dialog(
        onDismissRequest = ::requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        PaperBackground {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button, onClick = ::requestClose),
                        contentAlignment = Alignment.Center,
                    ) { PaperIcon(R.drawable.lc_chevron_left, size = 22.dp, tint = p.ink) }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        BcTabs(tab, ::switchTab)
                    }
                    if (transfer) {
                        Spacer(Modifier.size(44.dp))
                    } else {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button) { showOptions = true },
                            contentAlignment = Alignment.Center,
                        ) { PaperIcon(R.drawable.lc_ellipsis, size = 22.dp, tint = p.ink) }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Amount
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BcCardShape)
                            .background(p.surface)
                            .padding(start = 16.dp, top = 9.dp, end = 16.dp, bottom = 6.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                            BcCurrencyChip(currency, if (transfer) ({}) else onCurrency)
                        }
                        val shown = calc.display()
                        Row(modifier = Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(currency, fontSize = 21.sp, color = p.ink2)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                shown,
                                fontSize = when {
                                    shown.length <= 8 -> 33.sp
                                    shown.length <= 11 -> 28.sp
                                    shown.length <= 14 -> 22.sp
                                    else -> 18.sp
                                },
                                fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, softWrap = false,
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (calc.pending) "= " + BigDecimal(amount).setScale(2, RoundingMode.HALF_UP).toPlainString()
                                else "Calculate with + − × ÷",
                                fontSize = 11.sp, color = p.ink2,
                            )
                        }
                    }

                    if (transfer) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface),
                        ) {
                            BcMenuRow(
                                R.drawable.lc_wallet, "From Account",
                                accounts.firstOrNull { it.id == accountId }?.name ?: "Select Account",
                            ) { accountSheet = 2 }
                            Box(Modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
                                Box(Modifier.background(p.surface).padding(horizontal = 6.dp)) {
                                    PaperIcon(R.drawable.lc_arrow_down, size = 16.dp, tint = p.ink2)
                                }
                            }
                            BcMenuRow(
                                R.drawable.lc_wallet, "To Account",
                                accounts.firstOrNull { it.id == toAccountId }?.name ?: "Select Account",
                            ) { accountSheet = 3 }
                        }
                        Spacer(Modifier.weight(1f))
                    } else {
                        BcCategoryPanel(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            mains = mains,
                            kidsOf = ::kidsOf,
                            columns = columns,
                            selectedId = categoryId,
                            expandedId = expandedId,
                            categories = visible,
                            onMain = { c ->
                                if (kidsOf(c.id).isEmpty()) {
                                    categoryId = c.id
                                    expandedId = null
                                } else {
                                    expandedId = if (expandedId == c.id) null else c.id
                                }
                            },
                            onChild = { c ->
                                categoryId = c.id
                                expandedId = c.parentId
                            },
                            onMore = { showMore = true },
                            onNew = { onNewCategory(tab) },
                        )
                    }

                    // Details
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(BcSmallCardShape).background(p.surface).padding(horizontal = 12.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                            PaperIcon(R.drawable.lc_pencil_line, size = 16.dp, tint = p.ink2)
                            Spacer(Modifier.width(6.dp))
                            BasicTextField(
                                value = note,
                                onValueChange = { note = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, color = p.ink),
                                cursorBrush = SolidColor(p.ink),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (note.isEmpty()) Text("Note...", fontSize = 12.sp, color = p.ink2)
                                        inner()
                                    }
                                },
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!transfer) {
                                BcChip(
                                    R.drawable.lc_wallet,
                                    accounts.firstOrNull { it.id == accountId }?.name ?: "No Account",
                                    accountId.isNotEmpty(), { accountSheet = 1 },
                                    modifier = Modifier.weight(1f, fill = false), chevron = true, iconSize = 18.dp,
                                )
                            }
                            BcChip(
                                R.drawable.lc_calendar_days,
                                date.format(if (date.year == LocalDate.now().year) DATE_CHIP else DATE_CHIP_YEAR),
                                true, { pickDate(date) { date = it } },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            BcChip(
                                R.drawable.lc_tag,
                                when {
                                    tags.isEmpty() -> "Select Tags"
                                    tags.size == 1 -> tags.first()
                                    else -> tags.first() + " +" + (tags.size - 1)
                                },
                                tags.isNotEmpty(), { showTags = true },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (!transfer && (!expense || source == SOURCE_MINE)) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
                            Row(modifier = Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                                BcChip(
                                    R.drawable.lc_users,
                                    person.ifBlank { if (expense) "Spent from whose money" else "Received from" },
                                    person.isNotBlank(), { showPerson = true },
                                )
                            }
                        }
                    }
                }

                // Keypad and actions
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (!imeUp) {
                        val rows = listOf(
                            listOf("7", "8", "9", "÷"),
                            listOf("4", "5", "6", "×"),
                            listOf("1", "2", "3", "−"),
                            listOf(".", "0", "<", "+"),
                        )
                        rows.forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                row.forEach { key ->
                                    val op = key in listOf("÷", "×", "−", "+")
                                    BcKey(
                                        label = if (key == "<") null else key,
                                        icon = if (key == "<") R.drawable.lc_delete else null,
                                        operator = op,
                                        modifier = Modifier.weight(1f),
                                        onLongClick = if (key == "<") ({ calc = BcCalc() }) else null,
                                        onClick = {
                                            calc = when (key) {
                                                "." -> calc.dot()
                                                "<" -> calc.backspace()
                                                "−" -> calc.operator('-')
                                                "÷", "×", "+" -> calc.operator(key[0])
                                                else -> calc.digit(key[0])
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isNew && !transfer) {
                            Box(
                                modifier = Modifier
                                    .weight(100f).fillMaxHeight()
                                    .alpha(if (canSave) 1f else 0.45f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surface)
                                    .clickable(enabled = canSave, role = Role.Button) {
                                        build()?.let {
                                            onSave(it)
                                            calc = BcCalc()
                                            note = ""
                                            tags = emptyList()
                                            date = startDate ?: LocalDate.now()
                                            categoryId = null
                                            expandedId = null
                                            toast = "Saved. Choose another category."
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Text("Save & add another", fontSize = 12.sp, color = p.ink, maxLines = 1) }
                        }
                        Box(
                            modifier = Modifier
                                .weight(75f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                                .background(p.sun.copy(alpha = 0.32f))
                                .clickable(role = Role.Button) { calc = calc.evaluate() },
                            contentAlignment = Alignment.Center,
                        ) { Text("=", fontSize = 23.sp, fontWeight = FontWeight.Medium, color = p.ink) }
                        Row(
                            modifier = Modifier
                                .weight(160f).fillMaxHeight()
                                .alpha(if (canSave) 1f else 0.45f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.sun)
                                .clickable(enabled = canSave, role = Role.Button) { build()?.let { onSave(it); onDismiss() } },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (canSave) {
                                PaperIcon(R.drawable.lc_check, size = 17.dp, tint = p.ink)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                when {
                                    canSave -> "Save"
                                    transfer -> "Select Account"
                                    categoryId == null -> "Choose a category"
                                    else -> "Save"
                                },
                                fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 1,
                            )
                        }
                    }
                }
            }

            toast?.let { msg ->
                Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
                    Text(
                        msg, fontSize = 12.sp, color = p.bg,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.ink).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            if (accountSheet != 0) {
                val current = when (accountSheet) { 2 -> accountId; 3 -> toAccountId; else -> accountId }
                BcAccountSheet(
                    title = when (accountSheet) { 2 -> "From Account"; 3 -> "To Account"; else -> "Account" },
                    accounts = accounts,
                    selectedId = current,
                    noneLabel = if (accountSheet == 1) "No Account" else null,
                    onPick = { id ->
                        when (accountSheet) { 3 -> toAccountId = id; else -> accountId = id }
                        accountSheet = 0
                    },
                    onCreate = onCreateAccount,
                    onDismiss = { accountSheet = 0 },
                )
            }
            if (showMore) {
                BcMoreCategoriesSheet(
                    categories = visible,
                    selectedId = categoryId,
                    onConfirm = { id ->
                        categoryId = id
                        expandedId = categories.firstOrNull { it.id == id }?.parentId?.takeIf { it.isNotEmpty() }
                        showMore = false
                    },
                    onManage = { showMore = false; onNewCategory(tab) },
                    onDismiss = { showMore = false },
                )
            }
            if (showTags) BcTagSheet(knownTags, tags, { tags = it }, { showTags = false })
            if (showPerson) BcPersonSheet(expense, person, people, { person = it }, { showPerson = false })
            if (showOptions) {
                PaperDialog(
                    title = "More options",
                    onDismiss = { showOptions = false },
                    confirmText = "Done",
                    onConfirm = { showOptions = false },
                    dismissText = "Close",
                ) {
                    MonoLabel("Categories per row")
                    ChipFlow {
                        listOf(4, 5).forEach { n -> PaperPill("$n columns", columns == n, { onColumns(n) }) }
                    }
                    if (expense) DeductPicker(source, paidBy, { source = it }, { paidBy = it })
                    if (expense) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Exclude from budget", fontSize = 14.sp, color = p.ink)
                                Text("Doesn't count against your budget", fontSize = 11.sp, color = p.ink2)
                            }
                            Switch(excludeBudget, { excludeBudget = it })
                        }
                    }
                    if (onDelete != null) {
                        PaperButton("Delete this", { showOptions = false; onDelete() }, style = PaperButtonStyle.Danger, small = true)
                    }
                }
            }
            if (showDiscard) {
                PaperDialog(
                    title = "Discard this entry?",
                    onDismiss = { showDiscard = false },
                    confirmText = "Discard",
                    confirmStyle = PaperButtonStyle.Danger,
                    dismissText = "Keep editing",
                    onConfirm = { showDiscard = false; onDismiss() },
                ) {
                    Text("What you typed will be lost.", fontSize = 13.sp, color = p.ink2)
                }
            }
        }
    }
}

/** The Expense / Income / Transfer switch in the middle of the header. */
@Composable
private fun BcTabs(tab: Int, onTab: (Int) -> Unit) {
    val p = LocalPaper.current
    val items = listOf(KIND_EXPENSE to "Expense", KIND_INCOME to "Income", KIND_TRANSFER to "Transfer")
    Row(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(p.surface2)
            .padding(4.dp),
    ) {
        items.forEach { (kind, label) ->
            val on = tab == kind
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) p.surface else androidx.compose.ui.graphics.Color.Transparent)
                    .then(if (on) Modifier.border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(10.dp)) else Modifier)
                    .clickable(role = Role.Tab) { onTab(kind) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = if (on) p.ink else p.ink2,
                )
            }
        }
    }
}

/**
 * The category grid. It never scrolls: it works out how many full rows fit, always ends with a "More" tile, and keeps the
 * chosen or opened parent on screen. Opening a parent slides a strip with its children in under that row.
 */
@Composable
private fun BcCategoryPanel(
    modifier: Modifier,
    mains: List<MoneyCategoryEntity>,
    kidsOf: (String) -> List<MoneyCategoryEntity>,
    columns: Int,
    selectedId: String?,
    expandedId: String?,
    categories: List<MoneyCategoryEntity>,
    onMain: (MoneyCategoryEntity) -> Unit,
    onChild: (MoneyCategoryEntity) -> Unit,
    onMore: () -> Unit,
    onNew: () -> Unit,
) {
    val p = LocalPaper.current
    BoxWithConstraints(modifier = modifier.clip(BcCardShape).background(p.surface)) {
        if (mains.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("No categories", fontSize = 13.sp, color = p.ink2)
                PaperButton("+ New Category", onNew, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.padding(top = 8.dp))
            }
            return@BoxWithConstraints
        }
        val cols = if (columns == 5) 5 else 4
        val expanded = mains.firstOrNull { it.id == expandedId }
        val children = expanded?.let { kidsOf(it.id) }.orEmpty()
        val stripRows = (children.size + cols - 1) / cols
        val stripFull = if (children.isEmpty()) 0.dp else (12 + 16 + stripRows * 44 + (stripRows - 1) * 5).dp
        val strip = minOf(stripFull, 154.dp)
        val room = (maxHeight - 20.dp - strip).coerceAtLeast(0.dp)
        val rows = max(1, (room / 64.dp).toInt())
        val slots = rows * cols - 1
        val selectedParent = categories.firstOrNull { it.id == selectedId }?.parentId?.takeIf { it.isNotEmpty() }
        val activeId = expandedId ?: selectedParent ?: selectedId
        var shown = mains.take(slots)
        if (activeId != null && shown.none { it.id == activeId }) {
            mains.firstOrNull { it.id == activeId }?.let { shown = shown.dropLast(1) + it }
        }
        val cells: List<MoneyCategoryEntity?> = shown + listOf(null)
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 13.dp, vertical = 10.dp)) {
            cells.chunked(cols).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    row.forEach { cat ->
                        Box(modifier = Modifier.weight(1f)) {
                            if (cat == null) {
                                BcCatTile(
                                    name = if (cols == 5) "More" else "More categories", icon = "", selected = false, chevron = null,
                                    onClick = onMore, glyph = R.drawable.lc_grid_2x2,
                                )
                            } else {
                                val hasKids = kidsOf(cat.id).isNotEmpty()
                                BcCatTile(
                                    name = cat.name, icon = cat.icon,
                                    selected = cat.id == selectedId || selectedParent == cat.id,
                                    chevron = if (!hasKids) null else if (cat.id == expandedId) R.drawable.lc_chevron_up else R.drawable.lc_chevron_down,
                                    onClick = { onMain(cat) },
                                )
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
                if (expanded != null && row.any { it?.id == expanded.id }) {
                    Column(
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .fillMaxWidth()
                            .heightIn(max = 142.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.surface2)
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        children.chunked(cols).forEach { kids ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                kids.forEach { k ->
                                    BcSubChip(k, k.id == selectedId, { onChild(k) }, Modifier.weight(1f))
                                }
                                repeat(cols - kids.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
