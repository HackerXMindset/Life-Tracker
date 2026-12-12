package com.lifetracker.app.data

/**
 * Makes the calories of an AI-read meal come from the food database instead of the AI's own guess.
 *
 * The AI still decides WHAT was eaten and HOW MUCH (grams). For every food it named that can be found in the built-in list (Indian
 * Nutrient Databank, IFCT 2017, the base list), the numbers are taken from that list: per 100 g times the grams. A food that is not
 * found keeps the AI's own numbers and is not marked as coming from the database.
 *
 * A match is only used when it is safe:
 *  - the names agree (every word of the AI's name is in the database name, at most one extra word, other names such as "chapati" for
 *    roti count), or the AI picked the food from the shortlist we gave it (db_id) and the shortlist item exists;
 *  - raw and cooked are not mixed up: IFCT values are for raw food, so "boiled rice" is never read from a raw-rice row;
 *  - when the AI also gave its own calories for the item, the database must be within a factor of 2.5 of them. Anything further apart
 *    means the wrong row or the wrong state, so the AI's numbers are kept rather than trusting either blindly.
 */
object FoodGrounding {
    /** The database calories may be this many times the AI's, or one over this many, before the match is dropped. */
    const val MAX_RATIO = 2.5

    /** The share of the calories that must come from the database for a meal to be called a database meal. */
    const val DATABASE_SHARE = 0.95

    /** How many database foods the prompt lists for what was typed (and how many for each search), and how many with the foods you eat often. */
    const val SHORTLIST_MAX = 50
    private const val PER_QUERY = 12

    private val STOP = setOf(
        "with", "and", "of", "a", "an", "the", "in", "on", "home", "homemade", "made", "regular", "medium", "small", "large", "fresh",
        "some", "bowl", "plate", "cup", "piece", "pieces", "serving", "style", "type",
    )
    private val COOKED = setOf(
        "cooked", "boiled", "steamed", "fried", "roasted", "grilled", "baked", "curry", "tadka", "masala", "gravy", "sauteed",
        "stir", "tandoori", "bhuna", "fry", "tikka",
    )
    private val RAW = setOf("raw", "uncooked", "dry")

    /** Words that say how a food was made, not which food it is. A database name does not have to have them. */
    private val SOFT = setOf("cooked", "plain", "boiled", "steamed", "roasted", "baked", "grilled")

    /** Groups of the raw-food tables that are normally eaten as they are, so a plain name may be read from them. */
    private val EATEN_RAW = setOf(FoodCat.Fruit, FoodCat.Dairy, FoodCat.Nut, FoodCat.Oil, FoodCat.Spice, FoodCat.Drink, FoodCat.Sauce, FoodCat.Sweet, FoodCat.Pantry)

    private fun singular(w: String): String = if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w

    /** The words of a name: lower case, no accents, no punctuation, plural endings dropped, filler words removed. */
    fun words(name: String): List<String> =
        FoodLibrary.fold(name).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in STOP && it.toIntOrNull() == null }.map { singular(it) }

    /** A database name as one or more word sets: the part before the bracket, and the other names inside brackets ("Chapati (Roti)"). */
    private fun variants(name: String): List<Set<String>> {
        val primary = name.substringBefore('(')
        val inside = Regex("\\(([^)]*)\\)").findAll(name).map { it.groupValues[1] }.toList()
        return (listOf(primary) + inside).map { words(it).toSet() }.filter { it.isNotEmpty() }
    }

    private fun covers(candidate: Set<String>, word: String, aliases: Map<String, Set<String>>): Boolean =
        word in candidate || (aliases[word]?.any { a -> a in candidate || singular(a) in candidate } ?: false)

    /** Whether a database food may stand for [wanted] given the state the AI named: raw tables are not used for cooked food. */
    private fun stateOk(f: LibraryFood, cooked: Boolean, raw: Boolean): Boolean {
        // The IFCT table is of raw food. A plain name is read from it only for foods that are eaten as they are.
        if (f.id.startsWith("ifct-") || isRawPk(f) || isRawUsda(f)) return raw || (!cooked && eatenRaw(f))
        // A USDA row that says it is cooked is not used when the AI said the food was raw.
        if (raw && isUsda(f) && USDA_DONE.containsMatchIn(f.name)) return false
        // The other Pakistani rows are cooked foods (boiled rice, chapati) or things with no raw form (milk, oil, sugar).
        if (f.id.startsWith("pk-") && raw) return false
        return true
    }

    /** Whether a raw-table row of a food that people eat as it is (a plain "cucumber" or "tomato" is fine from a raw row). */
    private fun eatenRaw(f: LibraryFood): Boolean = f.cat in EATEN_RAW || words(f.name).any { it in EATEN_RAW_NAMES }

    private val EATEN_RAW_NAMES = setOf("cucumber", "tomato", "onion", "lettuce", "radish", "carrot", "salad", "lemon", "lime", "coriander", "mint")

    private val USDA_RAW = Regex("\\b(raw|uncooked)\\b", RegexOption.IGNORE_CASE)
    private val USDA_DONE = Regex("\\b(cooked|boiled|fried|roasted|baked|grilled|broiled|steamed|stewed|braised|sauteed|simmered|microwaved|heated)\\b", RegexOption.IGNORE_CASE)

    private fun isUsda(f: LibraryFood) = f.id.startsWith("sr-") || f.id.startsWith("fndds-")

    /** A row of the USDA tables that is of the raw food: its name says raw or uncooked and nothing says it was cooked. */
    fun isRawUsda(f: LibraryFood): Boolean = isUsda(f) && USDA_RAW.containsMatchIn(f.name) && !USDA_DONE.containsMatchIn(f.name)

    private val PK_COOKED = Regex("\\b(cooked|boiled|fried)\\b", RegexOption.IGNORE_CASE)
    private val PK_RAW_CATS = setOf(FoodCat.Fruit, FoodCat.Veg, FoodCat.Meat, FoodCat.Fish, FoodCat.Egg, FoodCat.Grain, FoodCat.Legume, FoodCat.Nut)

    /** A row of the Pakistani table that is of the raw food: its name does not say cooked, boiled or fried, and it is a kind of food that is cooked. */
    fun isRawPk(f: LibraryFood): Boolean = f.id.startsWith("pk-") && f.cat in PK_RAW_CATS && !PK_COOKED.containsMatchIn(f.name)

    /** The numbers per 100 g to use for [f]: a food that has a cooked form is taken cooked unless the AI said raw. */
    private fun per100For(f: LibraryFood, raw: Boolean): Per100 =
        if (f.canCook && !raw) f.per100.dividedBy(f.cookedYield) else f.per100

    /** The best database food for [name], or null when none is a clear match. */
    fun match(name: String, lib: FoodLibraryData): LibraryFood? {
        val q = words(name)
        if (q.isEmpty()) return null
        val cooked = q.any { it in COOKED }
        val raw = q.any { it in RAW }
        val asked = q.filter { it !in RAW && it !in SOFT }
        if (asked.isEmpty()) return null
        val soft = q.filter { it in SOFT }.toSet()
        var best: LibraryFood? = null
        var bestScore = Double.MAX_VALUE
        for (f in lib.foods) {
            // A typical-recipe estimate is not a measurement, so it never stands in for database numbers.
            if (f.approx || !stateOk(f, cooked, raw)) continue
            for (v in variants(f.name)) {
                if (!asked.all { covers(v, it, lib.aliases) }) continue
                val extras = v.count { w -> w !in soft && asked.none { a -> a == w || lib.aliases[a]?.contains(w) == true } }
                if (extras > 1) continue
                val order = when {
                    f.id.startsWith("indb-") -> 0.0
                    f.id.startsWith("ifct-") -> 2.0
                    else -> 1.0
                }
                val score = extras * 10 + order + v.size / 100.0 - v.count { it in soft } * 0.5
                if (score < bestScore) { best = f; bestScore = score }
            }
        }
        return best
    }

    /** What the database says for [grams] of [f]. */
    private class Taken(val food: LibraryFood, val per: Per100, val micro: Map<String, Double>, val grams: Double) {
        val kcal = per.kcal * grams / 100
        fun part(v: Double) = v * grams / 100
    }

    private fun ratioOk(db: Double, ai: Double): Boolean = ai <= 0 || (db / ai <= MAX_RATIO && ai / db <= MAX_RATIO)

    /**
     * [food] with the calories (and the other numbers) of every item that was found in the database replaced by the database's. Returns
     * [food] itself when nothing was found.
     */
    fun ground(food: PhotoFood, lib: FoodLibraryData): PhotoFood {
        val single = food.items.isEmpty()
        val items = if (single) {
            listOf(PhotoItem(food.name, food.servingGrams, food.kcal, food.protein, food.carbs, food.fat))
        } else food.items
        val taken = arrayOfNulls<Taken>(items.size)
        items.forEachIndexed { i, item ->
            if (item.grams <= 0) return@forEachIndexed
            val q = words(item.name)
            val raw = q.any { it in RAW }
            val cooked = q.any { it in COOKED }
            val byId = item.dbId.takeIf { it.isNotBlank() }?.let { lib.food(it.removePrefix(FoodRef.LIBRARY).trim()) }?.takeIf { stateOk(it, cooked, raw) }
            val chosen = byId?.takeIf { !it.approx } ?: match(item.name, lib) ?: return@forEachIndexed
            val per = per100For(chosen, raw)
            val micro = lib.microOf(chosen.id).let { m -> if (chosen.canCook && !raw) m.mapValues { it.value / chosen.cookedYield } else m }
            val t = Taken(chosen, per, micro, item.grams)
            // The database is within reach of what the AI saw, or the AI gave no calories to compare with.
            if (!ratioOk(t.kcal, item.kcal)) {
                // The AI's own pick from the shortlist was too far off; try the name match once before giving up.
                val byName = if (byId != null) match(item.name, lib)?.takeIf { it.id != chosen.id } else null
                if (byName != null) {
                    val p2 = per100For(byName, raw)
                    val t2 = Taken(byName, p2, lib.microOf(byName.id), item.grams)
                    if (ratioOk(t2.kcal, item.kcal)) taken[i] = t2
                }
                return@forEachIndexed
            }
            taken[i] = t
        }
        if (taken.all { it == null }) return food

        val aiKcalTotal = items.sumOf { it.kcal }
        val aiKcalUngrounded = items.withIndex().filter { taken[it.index] == null }.sumOf { it.value.kcal }
        val ungroundedCount = taken.count { it == null }
        // The part of the AI's whole-meal numbers (fibre, sugar, vitamins ...) that belongs to the items we could not find.
        val share = when {
            ungroundedCount == 0 -> 0.0
            aiKcalTotal > 0 -> aiKcalUngrounded / aiKcalTotal
            else -> ungroundedCount.toDouble() / items.size
        }
        fun groundedSum(pick: (Taken) -> Double) = taken.filterNotNull().sumOf(pick)
        val newItems = items.mapIndexed { i, item ->
            val t = taken[i] ?: return@mapIndexed item
            item.copy(
                grams = item.grams, kcal = t.kcal, protein = t.part(t.per.protein), carbs = t.part(t.per.carbs), fat = t.part(t.per.fat),
                fromDb = true, dbId = t.food.id,
            )
        }
        val kcal = newItems.sumOf { it.kcal }
        val dbKcal = groundedSum { it.kcal }
        val micro = LinkedHashMap<String, Double>()
        for ((k, v) in food.micro) if (v * share > 0) micro[k] = v * share
        for (t in taken.filterNotNull()) for ((k, v) in t.micro) micro[k] = (micro[k] ?: 0.0) + t.part(v)
        return food.copy(
            kcal = kcal,
            protein = groundedSum { it.part(it.per.protein) } + food.protein * share,
            carbs = groundedSum { it.part(it.per.carbs) } + food.carbs * share,
            fat = groundedSum { it.part(it.per.fat) } + food.fat * share,
            fiber = groundedSum { it.part(it.per.fiber) } + food.fiber * share,
            sugar = groundedSum { it.part(it.per.sugar) } + food.sugar * share,
            sodiumMg = groundedSum { it.part(it.per.sodiumMg) } + food.sodiumMg * share,
            sat = groundedSum { it.part(it.per.sat) } + food.sat * share,
            mono = groundedSum { it.part(it.per.mono) } + food.mono * share,
            poly = groundedSum { it.part(it.per.poly) } + food.poly * share,
            micro = micro,
            // A cooked dish from the databank already has the oil of its recipe in it; only the part for the unmatched foods stays.
            cookingFatG = (food.cookingFatG * share).coerceAtMost(food.fat),
            items = if (single) emptyList() else newItems,
            dbShare = if (kcal > 0) (dbKcal / kcal).coerceIn(0.0, 1.0) else 0.0,
        )
    }

    private val QUESTION_STOP = STOP + setOf("had", "ate", "eat", "have", "for", "my", "i", "to", "at", "it", "is", "was", "then", "about", "like", "also", "got", "took")

    /**
     * A short list of database foods that may be what the user typed, to put in the prompt: "id | name | kcal | macros per 100 g | usual serving". Foods that are
     * raw tables are marked, so the AI does not pick them for cooked food. Empty when nothing in [text] is in the list.
     */
    fun shortlist(text: String, lib: FoodLibraryData, limit: Int = SHORTLIST_MAX): List<LibraryFood> {
        val ws = FoodLibrary.fold(text).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && it !in QUESTION_STOP && it.toIntOrNull() == null }
        if (ws.isEmpty()) return emptyList()
        val queries = LinkedHashSet<String>()
        ws.zipWithNext { a, b -> queries += "$a $b" }
        queries += ws
        val out = LinkedHashMap<String, LibraryFood>()
        for (q in queries) {
            for (f in lib.search(q, null, PER_QUERY)) {
                out.putIfAbsent(f.id, f)
                if (out.size >= limit) return out.values.toList()
            }
        }
        return out.values.toList()
    }

    /**
     * The database foods this person logs most (the ones eaten at [mealType] first, then the newest), never hand-estimated rows. Most
     * people eat the same few foods at home, so this is what a photo with no note most likely shows.
     */
    fun habitList(meals: List<MealEntity>, lib: FoodLibraryData, mealType: String, limit: Int = 20): List<LibraryFood> =
        meals.filter { FoodRef.isLibrary(it.foodId) }
            .groupBy { it.foodId }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<MealEntity>>> { e -> e.value.count { it.mealType == mealType } }
                    .thenByDescending { it.value.size },
            )
            .mapNotNull { lib.byRef(it.key) }
            .filter { !it.approx }
            .take(limit)

    /** breakfast, lunch, snack or dinner for an hour of the day. */
    fun mealAt(hour: Int): String = when (hour) {
        in 5..10 -> "breakfast"
        in 11..15 -> "lunch"
        in 16..18 -> "snack"
        else -> "dinner"
    }

    /** One line of the prompt: id | name [raw] | kcal | protein, carbs, fat, fibre per 100 g | usual serving. */
    fun line(f: LibraryFood): String {
        val p = f.per100
        fun g(v: Double) = if (v >= 10) Math.round(v).toString() else (Math.round(v * 10) / 10.0).toString()
        val serving = f.portion?.takeIf { f.portionGrams > 0 }?.let { " | 1 ${it.one} = ${Math.round(f.portionGrams)} g" } ?: ""
        return "${f.id} | ${f.name}${if (isRaw(f)) " [raw]" else ""} | ${Math.round(p.kcal)} kcal | P ${g(p.protein)} C ${g(p.carbs)} F ${g(p.fat)} fibre ${g(p.fiber)} per 100 g$serving"
    }

    private fun isRaw(f: LibraryFood) = f.id.startsWith("ifct-") || f.canCook || isRawPk(f) || isRawUsda(f)

    /**
     * The paragraph for the prompt, or "" when there is no shortlist. The foods that match [text] come first, then the [habit] foods
     * (marked *), so a photo sent without a note still gets database foods to choose from.
     */
    fun promptBlock(text: String, lib: FoodLibraryData, habit: List<LibraryFood> = emptyList()): String {
        val own = habit.map { it.id }.toSet()
        val list = (shortlist(text, lib) + habit).distinctBy { it.id }.take(SHORTLIST_MAX + 20)
        if (list.isEmpty()) return ""
        val lines = list.joinToString("\n") { f ->
            line(f) + if (f.id in own) " *" else ""
        }
        return "\n\nFOOD DATABASE. These foods are in the app's food database (id | name | calories | protein, carbs, fat, fibre per 100 g | usual serving). " +
            "For each item, if one of them is the same food in the same state (raw or cooked; Indian and Pakistani versions of a dish are different foods), " +
            "copy its id into db_id, otherwise db_id is null. Never pick a [raw] food for something that was cooked. " +
            (if (own.isNotEmpty()) "Foods marked * are ones this person eats often, so they are likely, but only pick one if it is what the photo or text shows. " else "") +
            "The app takes the calories of an item with a db_id from the database, so choose carefully. Still give your own weight and calories for every item.\n" + lines
    }
}
