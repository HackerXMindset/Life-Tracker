package com.lifetracker.app.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.FastMath
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.NutrientEntity
import com.lifetracker.app.data.NutrientGroup
import com.lifetracker.app.data.NutrientMath
import com.lifetracker.app.data.SavedMealEntity
import com.lifetracker.app.data.SavedMealItems
import com.lifetracker.app.data.SupplementRules
import com.lifetracker.app.data.WeightEntity
import com.lifetracker.app.data.WeightMath
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** What the Food page remembers about you outside the database. */
data class FoodBody(val weightGoalKg: Double = 0.0, val fastStartMs: Long = 0, val fastGoalHours: Int = 16)

private val SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

private fun shortDay(date: String): String = runCatching { LocalDate.parse(date).format(SHORT_DAY) }.getOrDefault(date)

private fun positive(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

/** One decimal at most, two for small amounts such as copper. */
private fun short(value: Double): String =
    String.format(Locale.ROOT, if (value < 10) "%.2f" else "%.1f", value).trimEnd('0').trimEnd('.')

@Composable
private fun CardTitle(title: String, button: String? = null, tag: String = "", onClick: () -> Unit = {}) {
    val p = LocalPaper.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.weight(1f))
        if (button != null) PaperButton(button, onClick, Modifier.testTag(tag), style = PaperButtonStyle.Ghost, small = true)
    }
}

/** The saved meals, offered in Add food. */
@Composable
internal fun SavedMeals(
    board: FoodBoard,
    saved: List<SavedMealEntity>,
    mealType: String,
    date: LocalDate,
    act: (suspend () -> Unit) -> Unit,
    added: (List<MealEntity>) -> Unit,
) {
    val p = LocalPaper.current
    if (saved.isEmpty()) return
    Text("Saved meals", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ink2)
    saved.forEach { meal ->
        val items = SavedMealItems.decode(meal.items)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                meal.name, fontSize = 13.sp, color = p.ink,
                modifier = Modifier.weight(1f).clickable { act { added(board.logSaved(meal, mealType, date)) } }.testTag("saved-${meal.name}"),
            )
            Text("${items.size} foods  ·  ${Math.round(items.sumOf { it.kcal })} kcal", fontSize = 12.sp, color = p.ink2)
            Spacer(Modifier.width(8.dp))
            PaperButton("Remove", { act { board.forgetSaved(meal.id) } }, Modifier.testTag("saved-remove-${meal.name}"), style = PaperButtonStyle.Ghost, small = true)
        }
    }
    Spacer(Modifier.height(6.dp))
}

/** The day's vitamins and minerals against their daily targets. */
@Composable
internal fun VitaminsCard(board: FoodBoard, meals: List<MealEntity>, act: (suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    val nutrients by remember(board) { board.watchNutrients() }.collectAsState(emptyList())
    var editing by remember { mutableStateOf(false) }
    val totals = NutrientMath.dayTotals(meals)
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        CardTitle("Vitamins and minerals", if (editing) "Done" else "Choose", "vitamins-choose") { editing = !editing }
        val shown = NutrientMath.shown(nutrients, totals)
        if (!editing) {
            if (shown.isEmpty()) Text("Nothing to count yet on this day.", fontSize = 12.sp, color = p.ink2)
            var group = ""
            shown.forEach { n ->
                if (n.group != group) {
                    group = n.group
                    Spacer(Modifier.height(6.dp))
                    Text(NutrientGroup.label(group), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ink2)
                }
                val amount = totals[n.id] ?: 0.0
                val share = NutrientMath.fraction(amount, n.target)
                Spacer(Modifier.height(5.dp))
                Text(
                    "${n.name}  ${short(amount)} ${n.unit}" + (share?.let { "  ·  ${Math.round(it * 100)}%" } ?: ""),
                    fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("nutrient-${n.id}"),
                )
                if (share != null) Meter(share.toFloat(), p.ink)
            }
            val without = meals.count { NutrientMath.isMissing(it) }
            if (without > 0) {
                Spacer(Modifier.height(8.dp))
                Text("$without of ${meals.size} foods have no vitamin numbers, so the real totals are higher.", fontSize = 12.sp, color = p.ink2)
            }
        } else {
            Text("Switch on what you want to see. The number is the daily target.", fontSize = 12.sp, color = p.ink2)
            nutrients.forEach { n -> NutrientRow(board, n, act) }
        }
    }
}

@Composable
private fun NutrientRow(board: FoodBoard, n: NutrientEntity, act: (suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    var target by remember(n.id) { mutableStateOf(if (n.target > 0) short(n.target) else "") }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(n.name, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
        Field(target, "target-${n.id}", 80.dp) { text ->
            target = text
            val value = if (text.isBlank()) 0.0 else text.trim().toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }
            if (value != null) act { board.changeNutrient(n, target = value) }
        }
        Text(n.unit, fontSize = 12.sp, color = p.ink2, modifier = Modifier.width(28.dp))
        PaperPill(if (n.hidden) "Off" else "On", !n.hidden, { act { board.changeNutrient(n, hidden = !n.hidden) } }, Modifier.testTag("show-${n.id}"))
    }
}

/** Tablets and powders, ticked off day by day. */
@Composable
internal fun SupplementsCard(board: FoodBoard, date: LocalDate, act: (suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    val all by remember(board) { board.watchSupplements() }.collectAsState(emptyList())
    val taken by remember(board, date) { board.watchTaken(date) }.collectAsState(emptyList())
    var adding by remember { mutableStateOf(false) }
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        CardTitle("Supplements", if (adding) "Close" else "Add", "supp-new") { adding = !adding }
        val due = all.filter { SupplementRules.dueOn(it, date) }
        if (due.isEmpty() && !adding) Text("None for this day.", fontSize = 12.sp, color = p.ink2)
        due.forEach { s ->
            val on = taken.any { it.supplementId == s.id }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperPill(if (on) "✓ Taken" else "Take", on, { act { board.take(s, date, !on) } }, Modifier.testTag("supp-${s.name}"))
                Text(listOf(s.name, s.dose).filter { it.isNotEmpty() }.joinToString("  ·  "), fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                Text(SupplementRules.summary(s), fontSize = 12.sp, color = p.ink2)
                if (adding) PaperButton("Delete", { act { board.removeSupplement(s) } }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
        if (adding) {
            var name by remember { mutableStateOf("") }
            var dose by remember { mutableStateOf("") }
            var days by remember { mutableStateOf(0) }
            Spacer(Modifier.height(10.dp))
            FormRow("Name") { Field(name, "supp-name", 220.dp) { name = it } }
            FormRow("Dose") { Field(dose, "supp-dose", 120.dp) { dose = it } }
            FormRow("Days") {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, label ->
                    val bit = SupplementRules.bit(i + 1)
                    PaperPill(label, days and bit != 0, { days = days xor bit })
                }
            }
            Text("No day picked means every day.", fontSize = 12.sp, color = p.ink2)
            PaperButton(
                "Save",
                {
                    val (n, d, w) = Triple(name, dose, days)
                    act { board.addSupplement(n, d, w) }
                    name = ""; dose = ""; days = 0
                },
                Modifier.testTag("supp-save"), small = true, enabled = name.isNotBlank(),
            )
        }
    }
}

/** Weigh-ins: one a day, with the trend and the distance to your goal. */
@Composable
internal fun WeightCard(board: FoodBoard, date: LocalDate, body: FoodBody, onBody: (FoodBody) -> Unit, act: (suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    val weights by remember(board) { board.watchWeights() }.collectAsState(emptyList())
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        CardTitle("Body weight")
        val latest = weights.lastOrNull()
        if (latest != null) {
            val trend = WeightMath.kgPerWeek(weights, board.today())
            Text(
                listOfNotNull(
                    "${short(latest.kg)} kg on ${shortDay(latest.date)}",
                    trend?.let { (if (it > 0) "+" else "") + String.format(Locale.ROOT, "%.1f", it) + " kg a week" },
                    WeightMath.toGoal(latest.kg, body.weightGoalKg),
                ).joinToString("  ·  "),
                fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("weight-now"),
            )
            WeightLine(weights.takeLast(60))
        }
        val here = weights.firstOrNull { it.date == date.toString() }
        var kg by remember(date, here?.kg) { mutableStateOf(here?.let { short(it.kg) } ?: "") }
        var goal by remember { mutableStateOf(if (body.weightGoalKg > 0) short(body.weightGoalKg) else "") }
        Spacer(Modifier.height(8.dp))
        FormRow("Kg") {
            Field(kg, "weight-kg", 90.dp) { kg = it }
            PaperButton(
                "Save", { positive(kg)?.let { value -> act { board.weigh(date, value) } } },
                Modifier.testTag("weight-save"), small = true, enabled = positive(kg)?.let { it in 20.0..500.0 } == true,
            )
            if (here != null) PaperButton("Delete", { act { board.unweigh(here.date) } }, style = PaperButtonStyle.Ghost, small = true)
        }
        FormRow("Goal kg") {
            Field(goal, "weight-goal", 90.dp) {
                goal = it
                val value = if (it.isBlank()) 0.0 else positive(it)
                if (value != null) onBody(body.copy(weightGoalKg = value))
            }
        }
    }
}

@Composable
private fun WeightLine(weights: List<WeightEntity>) {
    val p = LocalPaper.current
    if (weights.size < 2) return
    val days = weights.map { runCatching { LocalDate.parse(it.date).toEpochDay() }.getOrDefault(0L) }
    val low = weights.minOf { it.kg }
    val high = weights.maxOf { it.kg }
    Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(70.dp)) {
        fun at(i: Int) = Offset(
            x = (days[i] - days.first()).toFloat() / (days.last() - days.first()).coerceAtLeast(1) * size.width,
            y = if (high == low) size.height / 2 else ((high - weights[i].kg) / (high - low)).toFloat() * size.height,
        )
        for (i in 1 until weights.size) drawLine(p.ink, at(i - 1), at(i), strokeWidth = 2.dp.toPx())
    }
}

/** An intermittent fasting timer. */
@Composable
internal fun FastingCard(board: FoodBoard, body: FoodBody, onBody: (FoodBody) -> Unit, act: (suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    val fasts by remember(board) { board.watchFasts() }.collectAsState(emptyList())
    var nowMs by remember { mutableStateOf(board.nowMs()) }
    val running = body.fastStartMs > 0
    LaunchedEffect(running) {
        while (running) {
            nowMs = board.nowMs()
            delay(15_000)
        }
    }
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        CardTitle("Fasting")
        if (running) {
            val done = FastMath.progress(body.fastStartMs, nowMs, body.fastGoalHours)
            Text(
                "${FastMath.clock(nowMs - body.fastStartMs)} of ${body.fastGoalHours} h" + if (done >= 1) "  ·  goal reached" else "",
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.testTag("fast-clock"),
            )
            Meter(done.toFloat(), p.ink)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(
                    "End fast",
                    {
                        val (start, goal) = body.fastStartMs to body.fastGoalHours
                        onBody(body.copy(fastStartMs = 0))
                        act { board.endFast(start, goal) }
                    },
                    Modifier.testTag("fast-end"), small = true,
                )
                PaperButton("Cancel", { onBody(body.copy(fastStartMs = 0)) }, style = PaperButtonStyle.Ghost, small = true)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(12, 14, 16, 18, 20).forEach { hours ->
                    PaperPill("$hours h", hours == body.fastGoalHours, { onBody(body.copy(fastGoalHours = hours)) }, Modifier.testTag("fast-$hours"))
                }
                PaperButton("Start", { nowMs = board.nowMs(); onBody(body.copy(fastStartMs = board.nowMs())) }, Modifier.testTag("fast-start"), small = true)
            }
        }
        val streak = FastMath.streak(fasts)
        if (streak > 1) Text("$streak in a row reached the goal", fontSize = 12.sp, color = p.ink2)
        fasts.take(5).forEach { f ->
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${FastMath.clock(f.endMs - f.startMs)} of ${f.goalHours} h" + if (FastMath.reached(f)) "  ✓" else "",
                    fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f),
                )
                PaperButton("Delete", { act { board.removeFast(f.id) } }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
    }
}
