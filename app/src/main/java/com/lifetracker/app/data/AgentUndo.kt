package com.lifetracker.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What it takes to take an assistant action back, written down when the action runs: the rows it changed or removed (to put back) and
 * the ones it created (to remove). Money entries, meals, Timeline entries, habit checks and water can be undone; changes to books,
 * accounts, categories and the like cannot.
 */
object AgentUndo {
    /** The tools whose changes to money entries are found by comparing the entries before and after. */
    val MONEY_ENTRY_TOOLS = setOf("money_add", "money_edit", "money_delete", "money_bulk_edit", "money_bulk_delete", "money_item_log", "money_entry_move")
    val MEAL_TOOLS = setOf("food_log", "food_delete", "food_edit")

    class Builder {
        private val root = JSONObject()

        private fun list(key: String): JSONArray = root.optJSONArray(key) ?: JSONArray().also { root.put(key, it) }

        fun putEntries(rows: List<MoneyEntryEntity>) = rows.forEach { list("pe").put(entryJson(it)) }
        fun delEntries(ids: List<String>) = ids.forEach { list("de").put(it) }
        fun putMeals(rows: List<MealEntity>) = rows.forEach { list("pm").put(mealJson(it)) }
        fun delMeals(ids: List<String>) = ids.forEach { list("dm").put(it) }
        fun putTimeline(e: EntryEntity) { list("pt").put(timelineJson(e)) }
        fun delTimeline(id: Long) { list("dt").put(id) }

        /** The habit check of one day as it was ([before] null: there was none). */
        fun completion(habitId: String, date: String, before: CompletionEntity?) {
            val o = JSONObject().put("h", habitId).put("d", date)
            if (before != null) o.put("row", completionJson(before))
            list("co").put(o)
        }

        /** The weigh-in of one day as it was ([before] null: there was none). */
        fun weight(date: String, before: WeightEntity?) {
            val o = JSONObject().put("d", date)
            if (before != null) o.put("kg", before.kg)
            list("wt").put(o)
        }

        /** The water of one day as it was (0 when none was logged). */
        fun water(date: String, ml: Int) { root.put("water", JSONObject().put("d", date).put("ml", ml)) }

        fun build(): String = if (root.length() == 0) "" else root.toString()
    }

    suspend fun diffEntries(dao: MoneyDao, before: Map<String, MoneyEntryEntity>, b: Builder) {
        val after = dao.allEntries().associateBy { it.id }
        b.delEntries(after.keys.filter { it !in before })
        b.putEntries(before.values.filter { after[it.id] != it })
    }

    suspend fun diffMeals(dao: FoodDao, before: Map<String, MealEntity>, b: Builder) {
        val after = dao.allMeals().associateBy { it.id }
        b.delMeals(after.keys.filter { it !in before })
        b.putMeals(before.values.filter { after[it.id] != it })
    }

    /** Takes an action back; returns what was done, in words. */
    suspend fun apply(context: Context, undo: String): String {
        val o = runCatching { JSONObject(undo) }.getOrNull() ?: throw AgentException("There is nothing to undo here.")
        val db = AppDatabase.get(context)
        var put = 0
        var removed = 0

        val entries = o.optJSONArray("pe")?.let { a -> (0 until a.length()).map { entryFrom(a.getJSONObject(it)) } }.orEmpty()
        if (entries.isNotEmpty()) { db.moneyDao().upsertEntries(entries); put += entries.size }
        o.optJSONArray("de")?.let { a -> (0 until a.length()).forEach { db.moneyDao().deleteEntryById(a.getString(it)); removed += 1 } }

        val meals = o.optJSONArray("pm")?.let { a -> (0 until a.length()).map { mealFrom(a.getJSONObject(it)) } }.orEmpty()
        if (meals.isNotEmpty()) { db.foodDao().upsertMeals(meals); put += meals.size }
        o.optJSONArray("dm")?.let { a -> (0 until a.length()).forEach { db.foodDao().deleteMealById(a.getString(it)); removed += 1 } }

        o.optJSONArray("pt")?.let { a ->
            (0 until a.length()).forEach {
                val e = timelineFrom(a.getJSONObject(it))
                if (db.entryDao().byId(e.id) != null) db.entryDao().update(e) else db.entryDao().insert(e)
                put += 1
            }
        }
        o.optJSONArray("dt")?.let { a -> (0 until a.length()).forEach { db.entryDao().deleteById(a.getLong(it)); removed += 1 } }

        o.optJSONArray("co")?.let { a ->
            (0 until a.length()).forEach {
                val c = a.getJSONObject(it)
                val habitId = c.getString("h")
                val date = c.getString("d")
                val row = c.optJSONObject("row")
                if (row == null) db.habitDao().deleteCompletion(habitId, date) else db.habitDao().upsertCompletion(completionFrom(row))
                HabitSyncState(context).stamp(habitId)
                put += 1
            }
        }
        o.optJSONArray("wt")?.let { a ->
            (0 until a.length()).forEach {
                val w = a.getJSONObject(it)
                val d = w.getString("d")
                if (w.has("kg")) db.foodExtrasDao().setWeight(WeightEntity(d, w.getDouble("kg"))) else db.foodExtrasDao().deleteWeight(d)
                put += 1
            }
        }
        o.optJSONObject("water")?.let { w ->
            db.foodDao().upsertWater(listOf(WaterEntity(w.getString("d"), w.getInt("ml"))))
            put += 1
        }

        val parts = ArrayList<String>()
        if (put > 0) parts += "put back $put"
        if (removed > 0) parts += "removed $removed"
        return "Undone" + if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")"
    }

    // ---- rows as JSON ----

    private fun JSONObject.str(k: String) = optString(k)

    fun entryJson(e: MoneyEntryEntity): JSONObject = JSONObject()
        .put("id", e.id).put("date", e.date).put("kind", e.kind).put("cat", e.categoryId).put("name", e.name).put("amt", e.amount)
        .put("note", e.note).put("item", e.itemId).put("src", e.source).put("by", e.paidBy).put("who", e.person)
        .put("acc", e.accountId).put("to", e.toAccountId).put("tags", e.tags).put("ex", e.excludeFromBudget).put("led", e.ledgerId)

    fun entryFrom(o: JSONObject) = MoneyEntryEntity(
        id = o.str("id"), date = o.str("date"), kind = o.optInt("kind"), categoryId = o.str("cat"), name = o.str("name"), amount = o.optDouble("amt"),
        note = o.str("note"), itemId = o.str("item"), source = o.optInt("src"), paidBy = o.str("by"), person = o.str("who"),
        accountId = o.str("acc"), toAccountId = o.str("to"), tags = o.str("tags"), excludeFromBudget = o.optBoolean("ex"), ledgerId = o.str("led"),
    )

    fun mealJson(m: MealEntity): JSONObject = JSONObject()
        .put("id", m.id).put("date", m.date).put("min", m.minuteOfDay).put("type", m.mealType).put("name", m.name).put("g", m.grams)
        .put("kcal", m.kcal100).put("carbs", m.carbs100).put("fat", m.fat100).put("prot", m.protein100).put("src", m.source).put("raw", m.raw)
        .put("food", m.foodId).put("fiber", m.fiber100).put("sugar", m.sugar100).put("sodium", m.sodium100).put("sat", m.sat100)
        .put("mono", m.mono100).put("poly", m.poly100).put("animal", m.animal100).put("amino", m.amino).put("extra", m.extra)

    fun mealFrom(o: JSONObject) = MealEntity(
        id = o.str("id"), date = o.str("date"), minuteOfDay = o.optInt("min"), mealType = o.str("type"), name = o.str("name"), grams = o.optDouble("g"),
        kcal100 = o.optDouble("kcal"), carbs100 = o.optDouble("carbs"), fat100 = o.optDouble("fat"), protein100 = o.optDouble("prot"),
        source = o.str("src"), raw = o.str("raw"), foodId = o.str("food"), fiber100 = o.optDouble("fiber"), sugar100 = o.optDouble("sugar"),
        sodium100 = o.optDouble("sodium"), sat100 = o.optDouble("sat"), mono100 = o.optDouble("mono"), poly100 = o.optDouble("poly"),
        animal100 = o.optDouble("animal"), amino = o.str("amino"), extra = o.str("extra"),
    )

    fun timelineJson(e: EntryEntity): JSONObject {
        val o = JSONObject().put("id", e.id).put("date", e.date).put("start", e.startMinute).put("cat", e.category).put("title", e.title).put("note", e.note)
        e.endMinute?.let { o.put("end", it) }
        return o
    }

    fun timelineFrom(o: JSONObject) = EntryEntity(
        id = o.getLong("id"), date = o.str("date"), startMinute = o.optInt("start"), endMinute = if (o.has("end")) o.optInt("end") else null,
        category = o.str("cat"), title = o.str("title"), note = o.str("note"),
    )

    fun completionJson(c: CompletionEntity): JSONObject {
        val o = JSONObject().put("h", c.habitId).put("d", c.date).put("n", c.count).put("marks", c.marks).put("steps", c.steps)
        c.minuteOfDay?.let { o.put("min", it) }
        return o
    }

    fun completionFrom(o: JSONObject) = CompletionEntity(
        habitId = o.str("h"), date = o.str("d"), count = o.optDouble("n"), minuteOfDay = if (o.has("min")) o.optInt("min") else null,
        marks = o.str("marks"), steps = o.str("steps"),
    )
}
