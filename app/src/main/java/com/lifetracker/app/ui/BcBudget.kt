package com.lifetracker.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.BudgetOverview
import com.lifetracker.app.data.BudgetTone
import com.lifetracker.app.data.BudgetUsage
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.MoneyBudgetEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSheet
import kotlin.math.abs
import kotlin.math.roundToLong

private val WARNING = Color(0xFFD79B27)

/** The colour of a budget by how much of it is used: the paper accent, amber, then red. */
@Composable
private fun toneColor(tone: BudgetTone, normal: Color): Color {
    val p = LocalPaper.current
    return when (tone) {
        BudgetTone.Normal -> normal
        BudgetTone.Warning -> WARNING
        BudgetTone.Danger, BudgetTone.Exceeded -> p.bad
    }
}

/** "₹ 6,931.80", with a minus in front when negative. */
internal fun budgetMoney(value: Double, currency: String): String =
    (if (value < 0) "-" else "") + currency + " " + MoneyStats.twoDecimals(value, currency)

/** The same with no decimals: "₹ 87". */
private fun budgetWhole(value: Double, currency: String): String =
    (if (value < 0) "-" else "") + currency + " " + MoneyStats.twoDecimals(abs(value).roundToLong().toDouble(), currency).dropLast(3)

private fun percent(rate: Double): String = "${(rate * 100).roundToLong()}%"

private class BudgetEditing(val existing: MoneyBudgetEntity?, val startWithCategory: Boolean)

/** BeeCount's Budget page: the month's total budget as a ring, the category budgets under it, and the Home switch. */
@Composable
internal fun BcBudgetScreen(
    overview: BudgetOverview,
    currency: String,
    categories: List<MoneyCategoryEntity>,
    budgets: List<MoneyBudgetEntity>,
    showOnHome: Boolean,
    startDay: Int,
    onBack: () -> Unit,
    onSave: (categoryId: String, amount: Double, existing: MoneyBudgetEntity?) -> Unit,
    onDelete: (MoneyBudgetEntity) -> Unit,
    onShowOnHome: (Boolean) -> Unit,
    onStartDay: (Int) -> Unit,
) {
    val p = LocalPaper.current
    var editing by remember { mutableStateOf<BudgetEditing?>(null) }
    var pickDay by remember { mutableStateOf(false) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val total = overview.total

    Box(Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            BcPageHeader("Budget", onBack) {
                BcIconButton(R.drawable.lc_plus, { editing = BudgetEditing(null, startWithCategory = total != null) })
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (total == null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PaperIcon(R.drawable.lc_wallet, size = 48.dp, tint = p.ink2)
                        Spacer(Modifier.height(12.dp))
                        Text("No budget set yet", fontSize = 16.sp, color = p.ink)
                        Spacer(Modifier.height(14.dp))
                        PaperButton("Add Total Budget", { editing = BudgetEditing(null, startWithCategory = false) }, icon = R.drawable.lc_plus)
                    }
                } else {
                    BcBudgetOverviewCard(overview, total, currency, onEdit = { editing = BudgetEditing(total.budget, false) })
                }
                if (overview.categories.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Category Budgets", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
                            Text(
                                "Add", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink,
                                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { editing = BudgetEditing(null, true) }.padding(horizontal = 8.dp),
                            )
                        }
                        overview.categories.forEach { u ->
                            val category = categories.firstOrNull { it.id == u.budget.categoryId } ?: return@forEach
                            BcCategoryBudgetRow(u, category, currency) { editing = BudgetEditing(u.budget, true) }
                        }
                    }
                } else if (total != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).clickable(role = Role.Button) { editing = BudgetEditing(null, true) }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Add a budget for one category", fontSize = 13.sp, color = p.ink2, modifier = Modifier.weight(1f))
                        PaperIcon(R.drawable.lc_plus, size = 18.dp, tint = p.ink2)
                    }
                }
                Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(horizontal = 4.dp, vertical = 3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 53.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PaperIcon(R.drawable.lc_eye, size = 20.dp, tint = p.ink)
                        Text("Show budget on home", fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
                        com.lifetracker.app.ui.Switch(showOnHome, onShowOnHome)
                    }
                    BcHairline(start = 12)
                    BcMenuRow(R.drawable.lc_calendar_range, "Month starts on day", "$startDay. A budget month runs from this day to the day before the next.") { pickDay = true }
                }
                Spacer(Modifier.height(inset + 16.dp))
            }
        }

        editing?.let { e ->
            BcBudgetEditor(
                existing = e.existing,
                startWithCategory = e.startWithCategory,
                totalExists = total != null,
                currency = currency,
                categories = categories,
                budgets = budgets,
                onBack = { editing = null },
                onSave = { categoryId, amount -> onSave(categoryId, amount, e.existing); editing = null },
                onDelete = { b -> onDelete(b); editing = null },
            )
        }
    }

    if (pickDay) {
        PaperDialog(title = "Month starts on day", onDismiss = { pickDay = false }, confirmText = "Done", dismissText = "Close", onConfirm = { pickDay = false }) {
            Text("Budgets and \"days remaining\" follow this day. Use the day your money comes in.", fontSize = 12.sp, color = p.ink2)
            ChipFlow(maxLines = 8) { (1..28).forEach { d -> PaperPill(d.toString(), d == startDay, { onStartDay(d) }) } }
        }
    }
}

@Composable
private fun BcBudgetOverviewCard(overview: BudgetOverview, total: BudgetUsage, currency: String, onEdit: () -> Unit) {
    val p = LocalPaper.current
    val tone = total.tone
    val ringColor = toneColor(tone, p.sun)
    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(20.dp)) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly Budget", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
            Text(
                "Edit", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink,
                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onEdit).padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val ring = if (maxWidth < 290.dp) 104.dp else 128.dp
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 10.dp.toPx()
                        val inset = stroke / 2
                        val arc = Size(size.width - stroke, size.height - stroke)
                        drawArc(ringColor.copy(alpha = 0.14f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                        val sweep = 360f * total.rate.coerceIn(0.0, 1.0).toFloat()
                        if (sweep > 0f) drawArc(ringColor, -90f, sweep, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Butt))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Used", fontSize = 11.sp, color = p.ink2)
                        Spacer(Modifier.height(4.dp))
                        Text(percent(total.rate), fontSize = if (ring < 128.dp) 20.sp else 24.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text("Remaining", fontSize = 11.sp, color = p.ink2)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        budgetMoney(total.remaining, currency), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        color = if (total.remaining < 0) p.bad else p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Total Budget " + budgetMoney(total.budget.amount, currency), fontSize = 11.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        BcHairline()
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Used", fontSize = 11.sp, color = p.ink2)
                Spacer(Modifier.height(5.dp))
                Text(budgetMoney(total.used, currency), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(if (overview.daysRemaining == 1) "1 day remaining" else "${overview.daysRemaining} days remaining", fontSize = 11.sp, color = p.ink2)
                Spacer(Modifier.height(5.dp))
                Text("Daily available " + budgetWhole(overview.dailyAvailable, currency), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BcCategoryBudgetRow(u: BudgetUsage, category: MoneyCategoryEntity, currency: String, onClick: () -> Unit) {
    val p = LocalPaper.current
    val color = toneColor(u.tone, p.accent)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 2.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BcCategoryBox(category, 36)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(category.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(percent(u.rate), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
            }
            Spacer(Modifier.height(8.dp))
            BcBar(u.rate, color, 6)
            Spacer(Modifier.height(5.dp))
            Text(budgetWhole(u.used, currency) + " / " + budgetWhole(u.budget.amount, currency), fontSize = 12.sp, color = p.ink2)
        }
    }
}

/** A rounded progress bar: the fill covers [rate] (capped at all of it) of a track that is the same colour, faint. */
@Composable
internal fun BcBar(rate: Double, color: Color, heightDp: Int) {
    Box(Modifier.fillMaxWidth().height(heightDp.dp).clip(RoundedCornerShape((heightDp / 2f + 0.5f).dp)).background(color.copy(alpha = 0.14f))) {
        val f = rate.coerceIn(0.0, 1.0).toFloat()
        if (f > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(color))
    }
}

/** The strip on Home's summary card: what the month's budget is, what is left, and a thin bar. */
@Composable
internal fun BcBudgetStrip(usage: BudgetUsage, currency: String, hidden: Boolean, onClick: () -> Unit) {
    val p = LocalPaper.current
    val hide = "••••"
    val exceeded = usage.rate >= 1.0
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick)) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Monthly Budget " + if (hidden) hide else budgetMoney(usage.budget.amount, currency),
                fontSize = 11.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Text(
                "Remaining " + if (hidden) hide else budgetMoney(usage.remaining, currency),
                fontSize = 11.sp, color = if (exceeded) p.bad else p.ink2, maxLines = 1,
            )
            Spacer(Modifier.size(3.dp))
            PaperIcon(R.drawable.lc_chevron_right, size = 14.dp, tint = p.ink2)
        }
        Spacer(Modifier.height(8.dp))
        BcBar(usage.rate, if (exceeded) p.bad else p.sun, 4)
    }
}

/** Add or change one budget. Only the amount can change afterwards; the kind and category are fixed. */
@Composable
private fun BcBudgetEditor(
    existing: MoneyBudgetEntity?,
    startWithCategory: Boolean,
    totalExists: Boolean,
    currency: String,
    categories: List<MoneyCategoryEntity>,
    budgets: List<MoneyBudgetEntity>,
    onBack: () -> Unit,
    onSave: (categoryId: String, amount: Double) -> Unit,
    onDelete: (MoneyBudgetEntity) -> Unit,
) {
    val p = LocalPaper.current
    val context = LocalContext.current
    val editing = existing != null
    var category by remember { mutableStateOf(if (existing != null) existing.categoryId.isNotEmpty() else startWithCategory || totalExists) }
    var categoryId by remember { mutableStateOf(existing?.categoryId.orEmpty()) }
    var amountText by remember { mutableStateOf(existing?.amount?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    val budgeted = budgets.map { it.categoryId }.toSet()
    val choices = categories.filter { it.kind == KIND_EXPENSE && it.parentId.isEmpty() && !it.archived && it.id !in budgeted }
    val chosen = categories.firstOrNull { it.id == categoryId }

    Column(modifier = Modifier.fillMaxSize().background(p.bg).statusBarsPadding()) {
        BcPageHeader(if (editing) "Edit Budget" else "Add Budget", onBack) {
            if (existing != null) BcIconButton(R.drawable.lc_trash, { askDelete = true })
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!editing && !totalExists) {
                Column(Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(12.dp)) {
                    BcSegments(listOf("Total Budget", "Category Budget"), if (category) 1 else 0, { category = it == 1 })
                }
            }
            if (category) {
                Column(Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(horizontal = 4.dp, vertical = 3.dp)) {
                    BcMenuRow(
                        R.drawable.lc_grid_2x2, "Select Category", chosen?.name ?: "Select budget category",
                    ) { if (!editing) picking = true }
                }
            }
            Column(Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(16.dp)) {
                Text("Budget Amount", fontSize = 14.sp, color = p.ink2)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$currency ", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = p.ink2)
                    Box(Modifier.weight(1f)) {
                        if (amountText.isEmpty()) Text("Enter budget amount", fontSize = 18.sp, color = p.ink2)
                        BasicTextField(
                            value = amountText,
                            onValueChange = { v ->
                                val ok = v.count { it == '.' } <= 1 && v.all { it.isDigit() || it == '.' } && v.substringAfter('.', "").length <= 2 && v.length <= 12
                                if (ok) { amountText = v; error = null }
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = p.ink),
                            cursorBrush = SolidColor(p.ink),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 12.sp, color = p.bad)
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, top = 8.dp, bottom = 12.dp).navPad()) {
            PaperButton(
                "Save",
                {
                    val amount = amountText.toDoubleOrNull()
                    when {
                        amount == null || amount <= 0.0 -> error = "Enter budget amount"
                        category && categoryId.isEmpty() -> Toast.makeText(context, "Select budget category", Toast.LENGTH_SHORT).show()
                        else -> {
                            Toast.makeText(context, "Budget saved", Toast.LENGTH_SHORT).show()
                            onSave(if (category) categoryId else "", amount)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.lc_check,
            )
        }
    }

    if (picking) {
        PaperSheet(onDismiss = { picking = false }) {
            Text("Select Category", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.padding(bottom = 8.dp))
            if (choices.isEmpty()) {
                Text("Every category already has a budget.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    choices.forEach { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable { categoryId = c.id; picking = false }.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BcCategoryBox(c, 32)
                            Text(c.name, fontSize = 14.sp, color = p.ink)
                        }
                    }
                }
            }
        }
    }

    if (askDelete && existing != null) {
        PaperDialog(
            title = "Delete",
            onDismiss = { askDelete = false },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            onConfirm = {
                askDelete = false
                Toast.makeText(context, "Budget deleted", Toast.LENGTH_SHORT).show()
                onDelete(existing)
            },
        ) {
            Text(
                if (existing.categoryId.isEmpty() && budgets.any { it.categoryId.isNotEmpty() }) "Delete this budget? The category budgets are deleted with it."
                else "Delete this budget?",
                fontSize = 13.sp, color = p.ink,
            )
        }
    }
}

@Composable
private fun Modifier.navPad(): Modifier =
    this.padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
