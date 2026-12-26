package com.lifetracker.app.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.BatchEntity
import com.lifetracker.app.data.BatchMath
import com.lifetracker.app.data.FoodLogic
import com.lifetracker.app.data.Loggable
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.MealPlanEntity
import com.lifetracker.app.data.PackagedHit
import com.lifetracker.app.data.PlanMath
import com.lifetracker.app.data.SavedMealItem
import com.lifetracker.app.data.SavedMealItems
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.food.FoodShelf
import com.lifetracker.app.food.OnlineFood
import com.lifetracker.app.food.OnlineFoodException
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import kotlinx.coroutines.launch

private fun grams(value: Double) = Math.round(value).toString()

private fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }

/** A barcode number or a name, looked up on Open Food Facts, then how much of it. */
@Composable
internal fun PackagedFoodForm(board: FoodBoard, online: OnlineFood, add: (Loggable, Double, Boolean) -> Unit) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var words by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf<List<PackagedHit>>(emptyList()) }
    var picked by remember { mutableStateOf<Loggable?>(null) }
    var keep by remember { mutableStateOf(false) }

    fun ask(work: suspend () -> Unit) {
        busy = true
        said = null
        scope.launch {
            try {
                work()
            } catch (e: OnlineFoodException) {
                said = e.message
            } finally {
                busy = false
            }
        }
    }

    suspend fun open(code: String) {
        val food = online.lookup(code)
        if (food == null) said = "Open Food Facts has no numbers for that. Quick add takes your own." else picked = board.packaged(food)
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(words, "packaged-words", 260.dp) { words = it }
        PaperButton(
            "Look up",
            {
                val typed = words.trim()
                picked = null
                hits = emptyList()
                ask {
                    // All digits (spaces and dashes aside) is a barcode; anything with a letter is a name.
                    if (typed.none { it.isLetter() }) {
                        open(typed)
                    } else {
                        hits = online.search(typed)
                        if (hits.isEmpty()) said = "Nothing found by that name."
                    }
                }
            },
            Modifier.testTag("packaged-find"), small = true, enabled = !busy && words.isNotBlank(),
        )
    }
    Text("Type the barcode number or a name. Only that is sent, to Open Food Facts.", fontSize = 12.sp, color = p.ink2)
    if (busy) Text("Looking…", fontSize = 12.sp, color = p.ink2)
    said?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("packaged-said")) }
    val chosen = picked
    if (chosen != null) {
        Spacer(Modifier.height(8.dp))
        Text("Check the numbers against the pack: people type them in.", fontSize = 12.sp, color = p.ink2)
        PaperPill("Keep as my food", keep, { keep = !keep }, Modifier.testTag("packaged-keep"))
        Spacer(Modifier.height(6.dp))
        Amount(chosen, chosen.startAmount, FoodShelf(emptyList(), emptyList(), emptySet()), { _, _ -> }, { picked = null }, {}) { food, amount ->
            add(food, amount, keep)
        }
    } else {
        hits.forEach { hit ->
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !busy) { ask { open(hit.code) } }.padding(vertical = 5.dp).testTag("hit-${hit.code}"),
            ) {
                Text(hit.name, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                Text("${Math.round(hit.kcal)} kcal / 100 g", fontSize = 12.sp, color = p.ink2)
            }
        }
    }
}

/** Big pots you cooked once and eat bit by bit. */
@Composable
internal fun PrepCard(
    board: FoodBoard,
    date: LocalDate,
    search: (String) -> List<Loggable>,
    act: (suspend () -> Unit) -> Unit,
    done: (String, suspend () -> Unit) -> Unit,
) {
    val p = LocalPaper.current
    val batches by remember(board) { board.watchBatches() }.collectAsState(emptyList())
    var making by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf<String?>(null) }
    var mealType by remember { mutableStateOf(board.mealTypeNow()) }
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Meal prep", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.weight(1f))
            PaperButton(if (making) "Close" else "New batch", { making = !making }, Modifier.testTag("batch-new"), style = PaperButtonStyle.Ghost, small = true)
        }
        if (making) {
            BatchEditor(null, search) { name, items, cooked, portions ->
                making = false
                act { board.saveBatch(null, name, items, cooked, portions) }
            }
        }
        if (batches.isEmpty() && !making) Text("Cooked a big pot? Log it once, then say how much you ate.", fontSize = 12.sp, color = p.ink2)
        if (batches.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FoodLogic.MEAL_TYPES.forEach { type -> PaperPill(type.replaceFirstChar { it.uppercase() }, type == mealType, { mealType = type }) }
            }
        }
        batches.forEach { batch -> key(batch.id) {
            val total = BatchMath.totalGrams(batch)
            val portion = total / batch.portions.coerceAtLeast(1)
            var amount by remember { mutableStateOf("") }
            fun eat(how: Double) {
                val type = mealType
                act {
                    board.eatFromBatch(batch, how, type, date)?.let { meal -> done("Added ${meal.name}.") { board.putBack(batch, meal) } }
                }
                amount = ""
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(batch.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.weight(1f))
                Text(
                    if (BatchMath.finished(batch)) "Finished" else "${grams(batch.leftGrams)} of ${grams(total)} g left",
                    fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("batch-left-${batch.name}"),
                )
            }
            Meter(BatchMath.leftShare(batch).toFloat(), p.ink)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperButton("Eat a portion (${grams(portion)} g)", { eat(portion) }, Modifier.testTag("batch-portion-${batch.name}"), small = true)
                Field(amount, "batch-grams-${batch.name}", 80.dp) { amount = it }
                PaperButton("Eat g", { number(amount)?.let(::eat) }, style = PaperButtonStyle.Ghost, small = true, enabled = (number(amount) ?: 0.0) > 0)
                PaperButton("Change", { changing = if (changing == batch.id) null else batch.id }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Delete", { act { board.removeBatch(batch.id) } }, style = PaperButtonStyle.Ghost, small = true)
            }
            if (changing == batch.id) {
                BatchEditor(batch, search) { name, items, cooked, portions ->
                    changing = null
                    act { board.saveBatch(batch, name, items, cooked, portions) }
                }
            }
        } }
    }
}

/** Name, ingredients with their weights, what the pot weighs cooked, and how many portions it makes. */
@Composable
private fun BatchEditor(before: BatchEntity?, search: (String) -> List<Loggable>, save: (String, List<SavedMealItem>, Double, Int) -> Unit) {
    val p = LocalPaper.current
    var name by remember { mutableStateOf(before?.name.orEmpty()) }
    var items by remember { mutableStateOf(SavedMealItems.decode(before?.items.orEmpty())) }
    var cooked by remember { mutableStateOf(before?.cookedGrams?.takeIf { it > 0 }?.let(::grams).orEmpty()) }
    var portions by remember { mutableStateOf((before?.portions ?: 4).toString()) }
    var query by remember { mutableStateOf("") }
    Spacer(Modifier.height(8.dp))
    FormRow("Name") { Field(name, "batch-name", 260.dp) { name = it } }
    items.forEachIndexed { i, item ->
        key(i, item.foodId, item.name) {
            var weight by remember { mutableStateOf(amount(item.grams)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                Text(item.name, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                Field(weight, "batch-item-$i", 80.dp) { text ->
                    weight = text
                    number(text)?.let { g -> items = items.mapIndexed { n, old -> if (n == i) old.copy(grams = g) else old } }
                }
                Text("g", fontSize = 12.sp, color = p.ink2)
                PaperButton("Remove", { items = items.filterIndexed { n, _ -> n != i } }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
    }
    FormRow("Add food") { Field(query, "batch-search", 260.dp) { query = it } }
    if (query.isNotBlank()) {
        search(query).forEach { food ->
            Text(
                food.name, fontSize = 13.sp, color = p.ink,
                modifier = Modifier.fillMaxWidth().clickable {
                    items = items + SavedMealItem.of(FoodLogic.toMeal(food, food.startAmount, "", 0, FoodLogic.LUNCH))
                    query = ""
                }.padding(vertical = 4.dp).testTag("batch-result-${food.name}"),
            )
        }
    }
    FormRow("Cooked g") {
        Field(cooked, "batch-cooked", 90.dp) { cooked = it }
        Text("empty uses the raw total, ${grams(BatchMath.rawGrams(items))} g", fontSize = 12.sp, color = p.ink2)
    }
    FormRow("Portions") { Field(portions, "batch-portions", 90.dp) { portions = it } }
    PaperButton(
        "Save batch", { save(name, items, number(cooked) ?: 0.0, portions.trim().toIntOrNull() ?: 4) },
        Modifier.testTag("batch-save"), small = true, enabled = name.isNotBlank() && items.isNotEmpty(),
    )
}

/** A day of meals kept to be added again in one go. */
@Composable
internal fun PlansCard(board: FoodBoard, date: LocalDate, meals: List<MealEntity>, act: (suspend () -> Unit) -> Unit, added: (List<MealEntity>) -> Unit) {
    val p = LocalPaper.current
    val plans by remember(board) { board.watchPlans() }.collectAsState(emptyList())
    var keeping by remember { mutableStateOf(false) }
    var said by remember(date) { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Meal plans", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.weight(1f))
            if (meals.isNotEmpty()) {
                PaperButton("Save this day", { keeping = !keeping }, Modifier.testTag("plan-keep"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        if (keeping && meals.isNotEmpty()) {
            var name by remember { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(name, "plan-name", 220.dp) { name = it }
                PaperButton(
                    "Save",
                    {
                        val (chosen, today) = name to meals
                        keeping = false
                        act { board.planFromDay(chosen, today) }
                    },
                    Modifier.testTag("plan-save"), small = true, enabled = name.isNotBlank(),
                )
            }
        }
        if (plans.isEmpty() && !keeping) Text("Save a day you would eat again, then add it in one click.", fontSize = 12.sp, color = p.ink2)
        plans.forEach { plan ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(plan.name, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                Text("${plan.allItems.size} foods  ·  ${Math.round(PlanMath.kcal(plan))} kcal", fontSize = 12.sp, color = p.ink2)
                PaperButton(
                    "Add to day",
                    {
                        said = null
                        act {
                            val list = board.logPlan(plan, date)
                            if (list.isEmpty()) said = "Its meals already have food on this day, so nothing was added." else added(list)
                        }
                    },
                    Modifier.testTag("plan-log-${plan.name}"), small = true,
                )
                PaperButton("Delete", { act { board.removePlan(plan.id) } }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
        said?.let { Text(it, fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("plan-said")) }
    }
}
