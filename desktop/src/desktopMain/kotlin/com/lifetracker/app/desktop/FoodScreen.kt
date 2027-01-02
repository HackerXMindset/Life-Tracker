package com.lifetracker.app.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.FoodLibraryData
import com.lifetracker.app.data.FoodLogic
import com.lifetracker.app.data.FoodRef
import com.lifetracker.app.data.Loggable
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.food.AiKeyStore
import com.lifetracker.app.food.FoodAi
import com.lifetracker.app.food.FoodAssets
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.food.FoodDay
import com.lifetracker.app.food.FoodPhoto
import com.lifetracker.app.food.FoodShelf
import com.lifetracker.app.food.OnlineFood
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FOOD_DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private class FoodUndo(val words: String, val run: suspend () -> Unit)

private fun mealName(type: String) = type.replaceFirstChar { it.uppercase() }

private fun whole(value: Double) = Math.round(value).toString()

/** A typed number; blank is [blank], anything else that is not a number of 0 or more is null. */
private fun typed(text: String, blank: Double? = null): Double? =
    if (text.isBlank()) blank else text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }

/** The Food page: a day's totals, water, adding food from the phone's list or your own, and what you ate. */
@Composable
fun FoodScreen(
    board: FoodBoard,
    modifier: Modifier = Modifier,
    waterGoalMl: Int = 3000,
    glassMl: Int = 250,
    onWater: (Int, Int) -> Unit = { _, _ -> },
    body: FoodBody = FoodBody(),
    onBody: (FoodBody) -> Unit = {},
    online: OnlineFood = remember { OnlineFood() },
    ai: FoodAi = remember { FoodAi(AiKeyStore(File(AppDirs.base(), "ai-keys.bin"))) },
    pickPhoto: () -> File? = FoodPhoto::pick,
    aiOn: Boolean = true,
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var back by remember { mutableStateOf(0L) }
    val date = board.today().minusDays(back)
    val day by remember(board, date) { board.watchDay(date) }.collectAsState(null)
    val shelf by remember(board) { board.watchShelf() }.collectAsState(FoodShelf(emptyList(), emptyList(), emptySet()))
    val library by produceState<FoodLibraryData?>(null) { value = withContext(Dispatchers.IO) { FoodAssets.library } }
    var undo by remember { mutableStateOf<FoodUndo?>(null) }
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

    LaunchedEffect(board) { act { board.seedNutrients() } }

    fun added(meals: List<MealEntity>) {
        said = null
        val words = if (meals.size == 1) "Added ${meals.single().name}." else "Added ${meals.size} foods."
        undo = FoodUndo(words) { meals.forEach { board.delete(it) } }
    }

    val shown = day?.takeIf { it.date == date } ?: return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Totals(shown, board.today(), waterGoalMl, glassMl, { back += it }, { back = 0 }, { delta -> act { board.water(date, delta) } }) { kcal, protein, carbs, fat, water, glass ->
            onWater(water, glass)
            act { board.setGoal(date, kcal, protein, carbs, fat) }
        }
        said?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("food-said")) }
        undo?.let { u ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(u.words, fontSize = 13.sp, color = p.ink)
                PaperButton("Undo", { undo = null; act(u.run) }, Modifier.testTag("food-undo"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        AddFood(board, online, ai.takeIf { aiOn }, pickPhoto, library, shelf, date, ::act, ::added)
        Meals(shown.meals, board, ::act) { meal ->
            act {
                board.delete(meal)
                undo = FoodUndo("Deleted ${meal.name}.") { board.restore(meal) }
            }
        }
        PrepCard(board, date, { query -> library?.let { board.search(it, shelf, query, 8) }.orEmpty() }, ::act) { words, takeBack ->
            said = null
            undo = FoodUndo(words, takeBack)
        }
        PlansCard(board, date, shown.meals, ::act, ::added)
        VitaminsCard(board, shown.meals, ::act)
        SupplementsCard(board, date, ::act)
        WeightCard(board, date, body, onBody, ::act)
        FastingCard(board, body, onBody, ::act)
    }
}

@Composable
private fun Totals(
    day: FoodDay,
    today: LocalDate,
    waterGoalMl: Int,
    glassMl: Int,
    move: (Long) -> Unit,
    goToday: () -> Unit,
    water: (Int) -> Unit,
    saveGoals: (Double, Double, Double, Double, Int, Int) -> Unit,
) {
    val p = LocalPaper.current
    var editing by remember { mutableStateOf(false) }
    val goal = day.goal
    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("‹", { move(1) }, Modifier.testTag("food-back"), style = PaperButtonStyle.Ghost, small = true)
            Text(day.date.format(FOOD_DAY), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.testTag("food-date"))
            if (day.date.isBefore(today)) {
                PaperButton("›", { move(-1) }, Modifier.testTag("food-next"), style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Today", goToday, style = PaperButtonStyle.Ghost, small = true)
            }
            Spacer(Modifier.weight(1f))
            PaperButton(if (editing) "Close" else "Goals", { editing = !editing }, Modifier.testTag("food-goals"), style = PaperButtonStyle.Ghost, small = true)
        }
        Spacer(Modifier.height(10.dp))
        val kcalGoal = goal?.kcal?.takeIf { it > 0 }
        Text(
            whole(day.eaten.kcal) + (kcalGoal?.let { " of ${whole(it)}" } ?: "") + " kcal",
            fontWeight = FontWeight.Bold, fontSize = 22.sp, color = p.ink, modifier = Modifier.testTag("food-kcal"),
        )
        if (kcalGoal != null) {
            Spacer(Modifier.height(6.dp))
            Meter((day.eaten.kcal / kcalGoal).toFloat(), p.ink)
        }
        Spacer(Modifier.height(8.dp))
        fun part(name: String, eaten: Double, target: Double?) = "$name ${whole(eaten)}" + (target?.takeIf { it > 0 }?.let { "/${whole(it)}" } ?: "") + " g"
        Text(
            listOf(part("Protein", day.eaten.protein, goal?.protein), part("Carbs", day.eaten.carbs, goal?.carbs), part("Fat", day.eaten.fat, goal?.fat)).joinToString("  ·  "),
            fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("food-macros"),
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Water ${day.waterMl} of $waterGoalMl ml", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("food-water"))
            PaperButton("+$glassMl ml", { water(glassMl) }, Modifier.testTag("water-add"), small = true)
            PaperButton("−$glassMl", { water(-glassMl) }, Modifier.testTag("water-less"), style = PaperButtonStyle.Ghost, small = true)
        }
        Spacer(Modifier.height(6.dp))
        Meter(day.waterMl.toFloat() / waterGoalMl.coerceAtLeast(1), Color(0xFF2E86DE))
        if (editing) {
            fun shown(value: Double?) = value?.takeIf { it > 0 }?.let(::whole).orEmpty()
            var kcal by remember(day.date) { mutableStateOf(shown(goal?.kcal)) }
            var protein by remember(day.date) { mutableStateOf(shown(goal?.protein)) }
            var carbs by remember(day.date) { mutableStateOf(shown(goal?.carbs)) }
            var fat by remember(day.date) { mutableStateOf(shown(goal?.fat)) }
            var waterGoal by remember { mutableStateOf(waterGoalMl.toString()) }
            var glass by remember { mutableStateOf(glassMl.toString()) }
            var wrong by remember { mutableStateOf<String?>(null) }
            Spacer(Modifier.height(12.dp))
            FormRow("Calories") { Field(kcal, "goal-kcal", 90.dp) { kcal = it } }
            FormRow("Protein g") { Field(protein, "goal-protein", 90.dp) { protein = it } }
            FormRow("Carbs g") { Field(carbs, "goal-carbs", 90.dp) { carbs = it } }
            FormRow("Fat g") { Field(fat, "goal-fat", 90.dp) { fat = it } }
            FormRow("Water ml") { Field(waterGoal, "goal-water", 90.dp) { waterGoal = it } }
            FormRow("Glass ml") { Field(glass, "goal-glass", 90.dp) { glass = it } }
            PaperButton(
                "Save goals",
                {
                    val numbers = listOf(kcal, protein, carbs, fat).map { typed(it, 0.0) }
                    val w = waterGoal.trim().toIntOrNull()
                    val g = glass.trim().toIntOrNull()
                    if (numbers.any { it == null } || w == null || g == null) {
                        wrong = "Use numbers only."
                    } else {
                        val (k, pr, c, f) = numbers.map { it!! }
                        saveGoals(k, pr, c, f, w.coerceIn(500, 10_000), g.coerceIn(50, 2_000))
                        editing = false
                    }
                },
                Modifier.testTag("goal-save"), small = true,
            )
            wrong?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddFood(
    board: FoodBoard,
    online: OnlineFood,
    ai: FoodAi?,
    pickPhoto: () -> File?,
    library: FoodLibraryData?,
    shelf: FoodShelf,
    date: LocalDate,
    act: (suspend () -> Unit) -> Unit,
    added: (List<MealEntity>) -> Unit,
) {
    val p = LocalPaper.current
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Pair<Loggable, Double>?>(null) }
    var quick by remember { mutableStateOf(false) }
    var packaged by remember { mutableStateOf(false) }
    var described by remember { mutableStateOf(false) }
    var mealType by remember { mutableStateOf(board.mealTypeNow()) }
    var found by remember { mutableStateOf<List<Loggable>>(emptyList()) }
    val saved by remember(board) { board.watchSaved() }.collectAsState(emptyList())
    LaunchedEffect(query, library, shelf) {
        delay(120) // Let typing settle: the list is long.
        found = if (library == null) emptyList() else withContext(Dispatchers.Default) { board.search(library, shelf, query) }
    }

    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add food", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.weight(1f))
            if (ai != null) PaperPill("Describe or photo", described, { described = !described; packaged = false; quick = false; picked = null }, Modifier.testTag("food-describe"))
            PaperPill("Packaged food", packaged, { packaged = !packaged; described = false; quick = false; picked = null }, Modifier.testTag("food-packaged"))
            PaperPill("Quick add", quick, { quick = !quick; described = false; packaged = false; picked = null }, Modifier.testTag("food-quick"))
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FoodLogic.MEAL_TYPES.forEach { type -> PaperPill(mealName(type), type == mealType, { mealType = type }, Modifier.testTag("food-type-$type")) }
        }
        Spacer(Modifier.height(10.dp))
        if (described && ai != null) {
            DescribeFoodForm(board, ai, library, pickPhoto) { food, name, grams, kind ->
                val type = mealType
                act { added(listOf(board.logRead(food, name, grams, type, date, kind))) }
            }
        } else if (packaged) {
            PackagedFoodForm(board, online) { food, grams, keep ->
                val type = mealType
                packaged = false
                act { added(listOf(board.logPackaged(food, grams, type, date, keep))) }
            }
        } else if (quick) {
            var name by remember { mutableStateOf("") }
            var grams by remember { mutableStateOf("") }
            var kcal by remember { mutableStateOf("") }
            var protein by remember { mutableStateOf("") }
            var carbs by remember { mutableStateOf("") }
            var fat by remember { mutableStateOf("") }
            var keep by remember { mutableStateOf(false) }
            var wrong by remember { mutableStateOf<String?>(null) }
            FormRow("Name") { Field(name, "quick-name", 280.dp) { name = it; wrong = null } }
            FormRow("Grams") {
                Field(grams, "quick-grams", 90.dp) { grams = it; wrong = null }
                Text("may be left empty", fontSize = 12.sp, color = p.ink2)
            }
            FormRow("Calories") { Field(kcal, "quick-kcal", 90.dp) { kcal = it; wrong = null } }
            FormRow("Protein g") { Field(protein, "quick-protein", 90.dp) { protein = it; wrong = null } }
            FormRow("Carbs g") { Field(carbs, "quick-carbs", 90.dp) { carbs = it; wrong = null } }
            FormRow("Fat g") { Field(fat, "quick-fat", 90.dp) { fat = it; wrong = null } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperPill("Keep as my food", keep, { keep = !keep }, Modifier.testTag("quick-keep"))
                PaperButton(
                    "Add",
                    {
                        val numbers = listOf(grams, protein, carbs, fat).map { typed(it, 0.0) }
                        val energy = typed(kcal)
                        if (name.isBlank() || energy == null || numbers.any { it == null }) {
                            wrong = "Give it a name and calories. Use numbers only."
                        } else {
                            val (g, pr, c, f) = numbers.map { it!! }
                            val (n, type, kept) = Triple(name, mealType, keep)
                            act { board.quickAdd(n, g, energy, pr, c, f, type, date, kept)?.let { added(listOf(it)) } }
                            name = ""; grams = ""; kcal = ""; protein = ""; carbs = ""; fat = ""; keep = false
                        }
                    },
                    Modifier.testTag("quick-add"), small = true,
                )
            }
            wrong?.let { Text(it, fontSize = 13.sp, color = p.bad) }
        } else {
            Field(query, "food-search", 360.dp) { query = it; picked = null }
            Spacer(Modifier.height(8.dp))
            if (picked == null && query.isBlank()) SavedMeals(board, saved, mealType, date, act, added)
            val chosen = picked
            if (chosen != null) {
                Amount(chosen.first, chosen.second, shelf, { ref, on -> act { board.star(ref, on) } }, { picked = null }, { id -> picked = null; act { board.forget(id) } }) { food, grams ->
                    val type = mealType
                    picked = null
                    query = ""
                    act { added(listOf(board.log(food, grams, type, date))) }
                }
            } else if (query.isBlank()) {
                if (library == null) {
                    Text("Reading the food list…", fontSize = 12.sp, color = p.ink2)
                } else {
                    val recent = shelf.recent.distinctBy { it.name.trim().lowercase() }.take(8)
                    val starred = shelf.starred.mapNotNull { ref ->
                        library.byRef(ref)?.let { FoodLogic.of(it, library.microOf(it.id)) } ?: shelf.own.firstOrNull { it.id == ref }?.let { FoodLogic.of(it, emptyMap()) }
                    }
                    if (starred.isNotEmpty()) {
                        Text("Starred", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ink2)
                        starred.forEach { food -> FoodLine(food) { picked = food to food.startAmount } }
                    }
                    if (recent.isNotEmpty()) {
                        Text("Eaten lately", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ink2)
                        recent.forEach { meal -> FoodLine(FoodLogic.ofMeal(meal, library)) { picked = FoodLogic.ofMeal(meal, library) to meal.grams } }
                    }
                    if (starred.isEmpty() && recent.isEmpty() && saved.isEmpty()) Text("Type a food, such as roti, dal or banana.", fontSize = 12.sp, color = p.ink2)
                }
            } else {
                library?.let { lib -> lib.searchDishes(query).take(4).forEach { dish ->
                    Row(
                        Modifier.fillMaxWidth().clickable { val type = mealType; query = ""; act { added(board.logDish(lib, dish, type, date)) } }
                            .padding(vertical = 5.dp).testTag("dish-${dish.id}"),
                    ) {
                        Text("Dish: ${dish.name}", fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                        Text("adds its parts", fontSize = 12.sp, color = p.ink2)
                    }
                } }
                found.forEach { food -> FoodLine(food) { picked = food to food.startAmount } }
                if (found.isEmpty()) Text("Nothing found. Quick add takes your own numbers.", fontSize = 12.sp, color = p.ink2)
            }
        }
    }
}

/** How much of the picked food, then Add. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Amount(
    food: Loggable,
    start: Double,
    shelf: FoodShelf,
    star: (String, Boolean) -> Unit,
    cancel: () -> Unit,
    forget: (String) -> Unit,
    add: (Loggable, Double) -> Unit,
) {
    val p = LocalPaper.current
    var cooked by remember(food) { mutableStateOf(false) }
    val used = if (cooked) food.cooked() else food
    var grams by remember(food) { mutableStateOf(amount(start)) }
    val number = typed(grams)?.takeIf { it > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(used.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("food-picked"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(grams, "food-amount", 90.dp) { grams = it }
            Text(used.unit, fontSize = 13.sp, color = p.ink)
            if (used.hasPortion) {
                listOf(0.5, 1.0, 2.0).forEach { count ->
                    val size = used.portionGrams * count
                    PaperPill(FoodLogic.portionText(used, size).orEmpty(), number == size, { grams = amount(size) }, Modifier.testTag("food-portion-$count"))
                }
            }
            if (food.canCook) PaperPill("Cooked weight", cooked, { cooked = !cooked }, Modifier.testTag("food-cooked"))
        }
        if (number != null) {
            val k = number / 100
            Text(
                "${whole(used.per100.kcal * k)} kcal  ·  protein ${whole(used.per100.protein * k)} g  ·  carbs ${whole(used.per100.carbs * k)} g  ·  fat ${whole(used.per100.fat * k)} g",
                fontSize = 13.sp, color = p.ink2,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Add", { number?.let { add(used, it) } }, Modifier.testTag("food-add"), small = true, enabled = number != null)
            PaperButton("Cancel", cancel, style = PaperButtonStyle.Ghost, small = true)
            if (food.ref.isNotEmpty()) {
                val on = food.ref in shelf.starred
                PaperPill(if (on) "★ Starred" else "☆ Star", on, { star(food.ref, !on) }, Modifier.testTag("food-star"))
            }
            if (FoodRef.isMine(food.ref)) PaperButton("Remove my food", { forget(food.ref) }, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

@Composable
private fun FoodLine(food: Loggable, onClick: () -> Unit) {
    val p = LocalPaper.current
    val photo by produceState<ImageBitmap?>(null, food.photoAsset) {
        value = food.photoAsset?.let { path ->
            withContext(Dispatchers.IO) {
                runCatching { FoodAssets.bytes(path)?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() } }.getOrNull()
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp).testTag("food-result-${food.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(Wobble.Small).background(p.surface2)) {
            photo?.let { Image(it, null, Modifier.size(32.dp), contentScale = ContentScale.Crop) }
        }
        Spacer(Modifier.width(10.dp))
        Text(food.name, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
        Text("${whole(food.per100.kcal)} kcal / 100 ${food.unit}", fontSize = 12.sp, color = p.ink2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Meals(meals: List<MealEntity>, board: FoodBoard, act: (suspend () -> Unit) -> Unit, delete: (MealEntity) -> Unit) {
    val p = LocalPaper.current
    var changing by remember { mutableStateOf<String?>(null) }
    var keeping by remember { mutableStateOf<String?>(null) }
    if (meals.isEmpty()) {
        PaperCard(Modifier.fillMaxWidth(), shadow = false) {
            Text("Nothing logged on this day.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("food-empty"))
        }
        return
    }
    FoodLogic.MEAL_TYPES.forEach { type ->
        val these = meals.filter { it.mealType == type }
        if (these.isEmpty()) return@forEach
        PaperCard(Modifier.fillMaxWidth(), shadow = false) {
            Row {
                Text(mealName(type), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.weight(1f))
                Text("${whole(these.sumOf { it.kcal })} kcal", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("food-total-$type"))
                Spacer(Modifier.width(8.dp))
                PaperButton("Save meal", { keeping = if (keeping == type) null else type }, Modifier.testTag("meal-keep-$type"), style = PaperButtonStyle.Ghost, small = true)
            }
            if (keeping == type) {
                var name by remember(type) { mutableStateOf("") }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field(name, "keep-name", 220.dp) { name = it }
                    PaperButton(
                        "Save",
                        {
                            val chosen = name
                            keeping = null
                            act { board.saveAs(chosen, these) }
                        },
                        Modifier.testTag("keep-save"), small = true, enabled = name.isNotBlank(),
                    )
                }
            }
            these.forEach { meal ->
                Spacer(Modifier.height(8.dp))
                RightClickMenu({
                    listOf(MenuChoice("Change this food") { changing = meal.id }, MenuChoice("Delete this food") { delete(meal) })
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(meal.name, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("meal-${meal.name}"))
                            Text("${amount(meal.grams)} g  ·  ${whole(meal.kcal)} kcal  ·  protein ${whole(meal.protein)} g", fontSize = 12.sp, color = p.ink2)
                        }
                        PaperButton(
                            "Change", { changing = if (changing == meal.id) null else meal.id },
                            Modifier.testTag("meal-change-${meal.name}"), style = PaperButtonStyle.Ghost, small = true,
                        )
                        PaperButton("Delete", { delete(meal) }, Modifier.testTag("meal-delete-${meal.name}"), style = PaperButtonStyle.Ghost, small = true)
                    }
                }
                if (changing == meal.id) {
                    var grams by remember(meal.id) { mutableStateOf(amount(meal.grams)) }
                    var newType by remember(meal.id) { mutableStateOf(meal.mealType) }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Field(grams, "meal-grams", 90.dp) { grams = it }
                        Text("g", fontSize = 13.sp, color = p.ink)
                        FoodLogic.MEAL_TYPES.forEach { t -> PaperPill(mealName(t), t == newType, { newType = t }) }
                        PaperButton(
                            "Save",
                            {
                                typed(grams)?.takeIf { it > 0 }?.let { g ->
                                    val chosen = newType
                                    changing = null
                                    act { board.change(meal, g, chosen) }
                                }
                            },
                            Modifier.testTag("meal-save"), small = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Meter(ratio: Float, color: Color) {
    val p = LocalPaper.current
    Box(Modifier.fillMaxWidth().height(10.dp).clip(Wobble.Small).background(p.surface2)) {
        val filled = ratio.coerceIn(0f, 1f)
        if (filled > 0f) Box(Modifier.fillMaxWidth(filled).fillMaxHeight().background(color))
    }
}
