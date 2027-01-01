package com.lifetracker.app.data

import org.json.JSONObject

/**
 * One row of a backup file to and from the database, for the tables both the phone and the PC hold. Kept apart from
 * [BackupCodec] so the Windows app reads and writes exactly what the phone does.
 */
object BackupRows {
    /** The version of the backup file format; see [BackupCodec]. */
    const val FORMAT_VERSION = 42

    fun entryJson(e: EntryEntity) = JSONObject()
        .put("id", e.id).put("date", e.date).put("startMinute", e.startMinute)
        .put("endMinute", e.endMinute ?: JSONObject.NULL)
        .put("category", e.category).put("title", e.title).put("note", e.note)

    fun entry(o: JSONObject) = EntryEntity(
        id = o.getLong("id"),
        date = o.getString("date"),
        startMinute = o.getInt("startMinute"),
        endMinute = o.intOrNull("endMinute"),
        category = o.getString("category"),
        title = o.getString("title"),
        note = o.optString("note", ""),
    )

    fun habitJson(h: HabitEntity) = JSONObject()
        .put("id", h.id).put("name", h.name).put("icon", h.icon).put("category", h.category)
        .put("color", h.color).put("kind", h.kind).put("quantKind", h.quantKind)
        .put("unitLabel", h.unitLabel).put("target", h.target).put("step", h.step)
        .put("anyAmount", h.anyAmount).put("startMinute", h.startMinute)
        .put("durationMinutes", h.durationMinutes).put("startedOn", h.startedOn)
        .put("archived", h.archived).put("sortOrder", h.sortOrder).put("raw", h.raw)
        .also { if (h.deletedAt != 0L) it.put("deletedAt", h.deletedAt); if (h.clearedAt != 0L) it.put("clearedAt", h.clearedAt) }

    fun habit(o: JSONObject) = HabitEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        icon = o.getString("icon"),
        category = o.getString("category"),
        color = o.getLong("color"),
        kind = o.getInt("kind"),
        quantKind = o.getInt("quantKind"),
        unitLabel = o.getString("unitLabel"),
        target = o.getDouble("target"),
        step = o.getDouble("step"),
        anyAmount = o.getBoolean("anyAmount"),
        startMinute = o.getInt("startMinute"),
        durationMinutes = o.getInt("durationMinutes"),
        startedOn = o.getString("startedOn"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        raw = o.getString("raw"),
        deletedAt = o.optLong("deletedAt", 0L),
        clearedAt = o.optLong("clearedAt", 0L),
    )

    fun completionJson(c: CompletionEntity) = JSONObject()
        .put("habitId", c.habitId).put("date", c.date).put("count", c.count)
        .put("minuteOfDay", c.minuteOfDay ?: JSONObject.NULL)
        .put("marks", c.marks)
        .put("steps", c.steps)

    fun completion(o: JSONObject) = CompletionEntity(
        habitId = o.getString("habitId"),
        date = o.getString("date"),
        count = o.getDouble("count"),
        minuteOfDay = o.intOrNull("minuteOfDay"),
        marks = o.optString("marks", ""),
        steps = o.optString("steps", ""),
    )

    fun categoryJson(c: CategoryEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("color", c.color).put("sortOrder", c.sortOrder)

    fun category(o: JSONObject) = CategoryEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        sortOrder = o.getInt("sortOrder"),
    )

    fun todoTagJson(t: TodoTagEntity) = JSONObject()
        .put("id", t.id).put("name", t.name).put("color", t.color).put("kind", t.kind)
        .put("sortOrder", t.sortOrder)

    fun todoTag(o: JSONObject) = TodoTagEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        kind = o.getString("kind"),
        sortOrder = o.getInt("sortOrder"),
    )

    fun todoJson(t: TodoEntity) = JSONObject()
        .put("id", t.id).put("text", t.text).put("done", t.done)
        .put("date", t.date ?: JSONObject.NULL).put("minutes", t.minutes ?: JSONObject.NULL)
        .put("estimate", t.estimate ?: JSONObject.NULL).put("priority", t.priority)
        .put("project", t.project).put("createdAt", t.createdAt)
        .put("doneAt", t.doneAt ?: JSONObject.NULL).put("raw", t.raw)

    fun todo(o: JSONObject) = TodoEntity(
        id = o.getString("id"),
        text = o.getString("text"),
        done = o.getBoolean("done"),
        date = o.textOrNull("date"),
        minutes = o.intOrNull("minutes"),
        estimate = o.intOrNull("estimate"),
        priority = o.getInt("priority"),
        project = o.getString("project"),
        createdAt = o.getString("createdAt"),
        doneAt = o.textOrNull("doneAt"),
        raw = o.getString("raw"),
    )

    fun noteJson(n: NoteEntity) = JSONObject()
        .put("id", n.id).put("habitId", n.habitId).put("date", n.date).put("type", n.type)
        .put("text", n.text).put("minutes", n.minutes ?: JSONObject.NULL).put("createdAt", n.createdAt)
        .also { if (n.deletedAt != 0L) it.put("deletedAt", n.deletedAt) }

    fun note(o: JSONObject) = NoteEntity(
        id = o.getString("id"),
        habitId = o.getString("habitId"),
        date = o.getString("date"),
        type = o.getInt("type"),
        text = o.getString("text"),
        minutes = o.intOrNull("minutes"),
        createdAt = o.getString("createdAt"),
        deletedAt = o.optLong("deletedAt", 0L),
    )

    fun mealJson(m: MealEntity): JSONObject {
        val o = JSONObject()
            .put("id", m.id).put("date", m.date).put("minuteOfDay", m.minuteOfDay).put("mealType", m.mealType)
            .put("name", m.name).put("grams", m.grams).put("kcal100", m.kcal100).put("carbs100", m.carbs100)
            .put("fat100", m.fat100).put("protein100", m.protein100).put("source", m.source).put("raw", m.raw)
        // Version 34: where the meal came from and its extra numbers; left out when empty.
        if (m.foodId.isNotEmpty()) o.put("foodId", m.foodId)
        if (m.fiber100 != 0.0) o.put("fiber100", m.fiber100)
        if (m.sugar100 != 0.0) o.put("sugar100", m.sugar100)
        if (m.sodium100 != 0.0) o.put("sodium100", m.sodium100)
        if (m.sat100 != 0.0) o.put("sat100", m.sat100)
        if (m.mono100 != 0.0) o.put("mono100", m.mono100)
        if (m.poly100 != 0.0) o.put("poly100", m.poly100)
        if (m.animal100 != 0.0) o.put("animal100", m.animal100)
        if (m.amino.isNotEmpty()) o.put("amino", m.amino)
        if (m.extra.isNotEmpty()) o.put("extra", m.extra)
        return o
    }

    fun meal(o: JSONObject) = MealEntity(
        id = o.getString("id"),
        date = o.getString("date"),
        minuteOfDay = o.getInt("minuteOfDay"),
        mealType = o.getString("mealType"),
        name = o.getString("name"),
        grams = o.getDouble("grams"),
        kcal100 = o.getDouble("kcal100"),
        carbs100 = o.getDouble("carbs100"),
        fat100 = o.getDouble("fat100"),
        protein100 = o.getDouble("protein100"),
        source = o.getString("source"),
        raw = o.getString("raw"),
        foodId = o.optString("foodId", ""),
        fiber100 = o.optDouble("fiber100", 0.0),
        sugar100 = o.optDouble("sugar100", 0.0),
        sodium100 = o.optDouble("sodium100", 0.0),
        sat100 = o.optDouble("sat100", 0.0),
        mono100 = o.optDouble("mono100", 0.0),
        poly100 = o.optDouble("poly100", 0.0),
        animal100 = o.optDouble("animal100", 0.0),
        amino = o.optString("amino", ""),
        extra = o.optString("extra", ""),
    )

    fun foodJson(f: FoodEntity): JSONObject {
        val o = JSONObject().put("id", f.id).put("name", f.name).put("kcal100", f.kcal100).put("protein100", f.protein100)
            .put("carbs100", f.carbs100).put("fat100", f.fat100)
        fun opt(key: String, v: Double) { if (v != 0.0) o.put(key, v) }
        opt("fiber100", f.fiber100); opt("sugar100", f.sugar100); opt("sodium100", f.sodium100); opt("sat100", f.sat100)
        opt("mono100", f.mono100); opt("poly100", f.poly100); opt("animal100", f.animal100)
        if (f.amino.isNotEmpty()) o.put("amino", f.amino)
        if (f.liquid) o.put("liquid", true)
        if (f.portionKind.isNotEmpty()) o.put("portionKind", f.portionKind)
        opt("portionGrams", f.portionGrams)
        if (f.category.isNotEmpty()) o.put("category", f.category)
        opt("cookedYield", f.cookedYield)
        if (f.createdMs != 0L) o.put("createdMs", f.createdMs)
        if (f.deletedMs != 0L) o.put("deletedMs", f.deletedMs)
        return o
    }

    fun food(o: JSONObject) = FoodEntity(
        id = o.getString("id"), name = o.getString("name"), kcal100 = o.getDouble("kcal100"),
        protein100 = o.getDouble("protein100"), carbs100 = o.getDouble("carbs100"), fat100 = o.getDouble("fat100"),
        fiber100 = o.optDouble("fiber100", 0.0), sugar100 = o.optDouble("sugar100", 0.0),
        sodium100 = o.optDouble("sodium100", 0.0), sat100 = o.optDouble("sat100", 0.0), mono100 = o.optDouble("mono100", 0.0),
        poly100 = o.optDouble("poly100", 0.0), animal100 = o.optDouble("animal100", 0.0), amino = o.optString("amino", ""),
        liquid = o.optBoolean("liquid", false), portionKind = o.optString("portionKind", ""),
        portionGrams = o.optDouble("portionGrams", 0.0), category = o.optString("category", ""),
        cookedYield = o.optDouble("cookedYield", 0.0), createdMs = o.optLong("createdMs", 0L), deletedMs = o.optLong("deletedMs", 0L),
    )

    fun nutrientJson(n: NutrientEntity) = JSONObject()
        .put("id", n.id).put("name", n.name).put("unit", n.unit).put("group", n.group).put("target", n.target)
        .put("hidden", n.hidden).put("builtIn", n.builtIn).put("sortOrder", n.sortOrder)

    fun nutrient(o: JSONObject) = NutrientEntity(
        id = o.getString("id"), name = o.getString("name"), unit = o.getString("unit"), group = o.getString("group"),
        target = o.optDouble("target", 0.0), hidden = o.optBoolean("hidden", false), builtIn = o.optBoolean("builtIn", false),
        sortOrder = o.optInt("sortOrder", 0),
    )

    fun foodNutrientJson(n: FoodNutrientEntity) =
        JSONObject().put("foodRef", n.foodRef).put("nutrientId", n.nutrientId).put("amount100", n.amount100)

    fun foodNutrient(o: JSONObject) =
        FoodNutrientEntity(o.getString("foodRef"), o.getString("nutrientId"), o.getDouble("amount100"))

    fun supplementJson(s: SupplementEntity): JSONObject {
        val o = JSONObject().put("id", s.id).put("name", s.name)
        if (s.dose.isNotEmpty()) o.put("dose", s.dose)
        if (s.atMinute >= 0) o.put("atMinute", s.atMinute)
        if (s.weekdays != 0) o.put("weekdays", s.weekdays)
        if (s.everyDays > 1) o.put("everyDays", s.everyDays)
        if (s.fromDate.isNotEmpty()) o.put("fromDate", s.fromDate)
        if (s.untilDate.isNotEmpty()) o.put("untilDate", s.untilDate)
        if (s.sortOrder != 0) o.put("sortOrder", s.sortOrder)
        if (s.archived) o.put("archived", true)
        return o
    }

    fun supplement(o: JSONObject) = SupplementEntity(
        id = o.getString("id"), name = o.getString("name"), dose = o.optString("dose", ""), atMinute = o.optInt("atMinute", -1),
        weekdays = o.optInt("weekdays", 0), everyDays = o.optInt("everyDays", 1), fromDate = o.optString("fromDate", ""),
        untilDate = o.optString("untilDate", ""), sortOrder = o.optInt("sortOrder", 0), archived = o.optBoolean("archived", false),
    )

    fun takenJson(t: SupplementTakenEntity) =
        JSONObject().put("supplementId", t.supplementId).put("date", t.date).put("minuteOfDay", t.minuteOfDay)

    fun taken(o: JSONObject) = SupplementTakenEntity(o.getString("supplementId"), o.getString("date"), o.optInt("minuteOfDay", 0))

    fun weightJson(w: WeightEntity) = JSONObject().put("date", w.date).put("kg", w.kg)

    fun weight(o: JSONObject) = WeightEntity(o.getString("date"), o.getDouble("kg"))

    fun fastJson(f: FastEntity) =
        JSONObject().put("id", f.id).put("startMs", f.startMs).put("endMs", f.endMs).put("goalHours", f.goalHours)

    fun fast(o: JSONObject) = FastEntity(o.getString("id"), o.getLong("startMs"), o.getLong("endMs"), o.optInt("goalHours", 16))

    fun batchJson(b: BatchEntity): JSONObject {
        val o = JSONObject().put("id", b.id).put("name", b.name).put("items", b.items).put("createdMs", b.createdMs)
            .put("leftGrams", b.leftGrams).put("portions", b.portions)
        if (b.cookedGrams > 0) o.put("cookedGrams", b.cookedGrams)
        if (b.deletedMs != 0L) o.put("deletedMs", b.deletedMs)
        return o
    }

    fun batch(o: JSONObject) = BatchEntity(
        id = o.getString("id"), name = o.getString("name"), items = o.optString("items", ""), createdMs = o.optLong("createdMs", 0L),
        cookedGrams = o.optDouble("cookedGrams", 0.0), leftGrams = o.optDouble("leftGrams", 0.0), portions = o.optInt("portions", 4),
        deletedMs = o.optLong("deletedMs", 0L),
    )

    fun planJson(p: MealPlanEntity): JSONObject {
        val o = JSONObject().put("id", p.id).put("name", p.name)
        if (p.breakfast.isNotEmpty()) o.put("breakfast", p.breakfast)
        if (p.lunch.isNotEmpty()) o.put("lunch", p.lunch)
        if (p.dinner.isNotEmpty()) o.put("dinner", p.dinner)
        if (p.snack.isNotEmpty()) o.put("snack", p.snack)
        if (p.createdMs != 0L) o.put("createdMs", p.createdMs)
        if (p.deletedMs != 0L) o.put("deletedMs", p.deletedMs)
        return o
    }

    fun plan(o: JSONObject) = MealPlanEntity(
        id = o.getString("id"), name = o.getString("name"), breakfast = o.optString("breakfast", ""), lunch = o.optString("lunch", ""),
        dinner = o.optString("dinner", ""), snack = o.optString("snack", ""), createdMs = o.optLong("createdMs", 0L),
        deletedMs = o.optLong("deletedMs", 0L),
    )

    fun trackerJson(t: FoodTrackerEntity): JSONObject {
        val o = JSONObject().put("id", t.id).put("name", t.name).put("color", t.color)
        if (t.icon.isNotEmpty()) o.put("icon", t.icon)
        if (t.sortOrder != 0) o.put("sortOrder", t.sortOrder)
        if (t.archived) o.put("archived", true)
        return o
    }

    fun tracker(o: JSONObject) = FoodTrackerEntity(
        id = o.getString("id"), name = o.getString("name"), icon = o.optString("icon", ""), color = o.optLong("color", 0xFF5B5FC7L),
        sortOrder = o.optInt("sortOrder", 0), archived = o.optBoolean("archived", false),
    )

    fun trackerEventJson(e: TrackerEventEntity): JSONObject {
        val o = JSONObject().put("id", e.id).put("trackerId", e.trackerId).put("date", e.date).put("minuteOfDay", e.minuteOfDay)
        if (e.note.isNotEmpty()) o.put("note", e.note)
        return o
    }

    fun trackerEvent(o: JSONObject) =
        TrackerEventEntity(o.getString("id"), o.getString("trackerId"), o.getString("date"), o.optInt("minuteOfDay", 0), o.optString("note", ""))

    fun foodFavouriteJson(f: FoodFavouriteEntity) = JSONObject().put("foodId", f.foodId).put("addedMs", f.addedMs)

    fun foodFavourite(o: JSONObject) = FoodFavouriteEntity(foodId = o.getString("foodId"), addedMs = o.optLong("addedMs", 0L))

    fun savedMealJson(m: SavedMealEntity): JSONObject {
        val o = JSONObject().put("id", m.id).put("name", m.name).put("items", m.items)
        if (m.color != 0L) o.put("color", m.color)
        if (m.createdMs != 0L) o.put("createdMs", m.createdMs)
        if (m.deletedMs != 0L) o.put("deletedMs", m.deletedMs)
        return o
    }

    fun savedMeal(o: JSONObject) = SavedMealEntity(
        id = o.getString("id"), name = o.getString("name"), items = o.getString("items"), color = o.optLong("color", 0L),
        createdMs = o.optLong("createdMs", 0L), deletedMs = o.optLong("deletedMs", 0L),
    )

    fun goalJson(g: FoodGoalEntity) = JSONObject()
        .put("date", g.date).put("kcal", g.kcal).put("carbs", g.carbs).put("fat", g.fat).put("protein", g.protein)

    fun goal(o: JSONObject) = FoodGoalEntity(
        date = o.getString("date"),
        kcal = o.getDouble("kcal"),
        carbs = o.getDouble("carbs"),
        fat = o.getDouble("fat"),
        protein = o.getDouble("protein"),
    )

    fun waterJson(w: WaterEntity) = JSONObject().put("date", w.date).put("ml", w.ml)

    fun waterRow(o: JSONObject) = WaterEntity(date = o.getString("date"), ml = o.getInt("ml"))

    fun moneyCategoryJson(c: MoneyCategoryEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("color", c.color).put("kind", c.kind)
        .put("sortOrder", c.sortOrder).put("archived", c.archived)
        .also {
            if (c.icon.isNotEmpty()) it.put("icon", c.icon)
            if (c.parentId.isNotEmpty()) it.put("parentId", c.parentId)
        }

    fun moneyCategory(o: JSONObject) = MoneyCategoryEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        kind = o.getInt("kind"),
        sortOrder = o.getInt("sortOrder"),
        archived = o.getBoolean("archived"),
        icon = o.optString("icon", ""),
        parentId = o.optString("parentId", ""),
    )

    fun moneyLedgerJson(l: MoneyLedgerEntity) = JSONObject()
        .put("id", l.id).put("name", l.name).put("currency", l.currency).put("startBalance", l.startBalance).put("sortOrder", l.sortOrder)

    fun moneyLedger(o: JSONObject) = MoneyLedgerEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        currency = o.optString("currency", "₹"),
        startBalance = o.optDouble("startBalance", 0.0),
        sortOrder = o.optInt("sortOrder", 0),
    )

    fun moneyBudgetJson(b: MoneyBudgetEntity) = JSONObject()
        .put("id", b.id).put("categoryId", b.categoryId).put("amount", b.amount).put("createdAt", b.createdAt)
        .also { if (b.ledgerId.isNotEmpty()) it.put("ledgerId", b.ledgerId) }

    fun moneyBudget(o: JSONObject) = MoneyBudgetEntity(
        id = o.getString("id"),
        categoryId = o.optString("categoryId", ""),
        amount = o.getDouble("amount"),
        createdAt = o.optLong("createdAt", 0L),
        ledgerId = o.optString("ledgerId", ""),
    )

    fun moneyTagJson(t: MoneyTagEntity) = JSONObject()
        .put("name", t.name).put("color", t.color).put("sortOrder", t.sortOrder)

    fun moneyTag(o: JSONObject) = MoneyTagEntity(
        name = o.getString("name"),
        color = o.optLong("color", 0xFF2196F3L),
        sortOrder = o.optInt("sortOrder", 0),
    )

    fun moneyAccountJson(a: MoneyAccountEntity) = JSONObject()
        .put("id", a.id).put("name", a.name).put("type", a.type).put("color", a.color)
        .put("sortOrder", a.sortOrder).put("archived", a.archived).put("startBalance", a.startBalance)

    fun moneyAccount(o: JSONObject) = MoneyAccountEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        type = o.optString("type", "other"),
        color = o.optLong("color", 0xFF6B6B6BL),
        sortOrder = o.optInt("sortOrder", 0),
        archived = o.optBoolean("archived", false),
        startBalance = o.optDouble("startBalance", 0.0),
    )

    fun moneyItemJson(i: MoneyItemEntity) = JSONObject()
        .put("id", i.id).put("name", i.name).put("kind", i.kind).put("categoryId", i.categoryId)
        .put("amount", i.amount).put("type", i.type).put("chargeDay", i.chargeDay)
        .put("startDate", i.startDate).put("endDate", i.endDate).put("lastPosted", i.lastPosted)
        .put("archived", i.archived).put("sortOrder", i.sortOrder)
        .also { if (i.source != SOURCE_MINE) it.put("source", i.source); if (i.paidBy.isNotEmpty()) it.put("paidBy", i.paidBy) }

    fun moneyItem(o: JSONObject) = MoneyItemEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        kind = o.getInt("kind"),
        categoryId = o.getString("categoryId"),
        amount = o.getDouble("amount"),
        type = o.getInt("type"),
        chargeDay = o.getInt("chargeDay"),
        startDate = o.getString("startDate"),
        endDate = o.getString("endDate"),
        lastPosted = o.getString("lastPosted"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        source = o.optInt("source", SOURCE_MINE),
        paidBy = o.optString("paidBy", ""),
    )

    fun activityJson(a: ActivityTypeEntity) = JSONObject()
        .put("id", a.id).put("name", a.name).put("color", a.color).put("goalMinutes", a.goalMinutes)
        .put("goalKind", a.goalKind).put("archived", a.archived).put("sortOrder", a.sortOrder).put("icon", a.icon)

    fun activity(o: JSONObject) = ActivityTypeEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        goalMinutes = o.getInt("goalMinutes"),
        goalKind = o.getInt("goalKind"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        icon = o.optString("icon", ""),
    )

    fun moneyEntryJson(e: MoneyEntryEntity) = JSONObject()
        .put("id", e.id).put("date", e.date).put("kind", e.kind).put("categoryId", e.categoryId)
        .put("name", e.name).put("amount", e.amount).put("note", e.note).put("itemId", e.itemId)
        .also {
            if (e.source != SOURCE_MINE) it.put("source", e.source)
            if (e.paidBy.isNotEmpty()) it.put("paidBy", e.paidBy)
            if (e.person.isNotEmpty()) it.put("person", e.person)
            if (e.accountId.isNotEmpty()) it.put("accountId", e.accountId)
            if (e.toAccountId.isNotEmpty()) it.put("toAccountId", e.toAccountId)
            if (e.tags.isNotEmpty()) it.put("tags", e.tags)
            if (e.excludeFromBudget) it.put("excludeFromBudget", true)
            if (e.ledgerId.isNotEmpty()) it.put("ledgerId", e.ledgerId)
        }

    fun moneyEntry(o: JSONObject) = MoneyEntryEntity(
        id = o.getString("id"),
        date = o.getString("date"),
        kind = o.getInt("kind"),
        categoryId = o.getString("categoryId"),
        name = o.getString("name"),
        amount = o.getDouble("amount"),
        note = o.getString("note"),
        itemId = o.getString("itemId"),
        source = o.optInt("source", SOURCE_MINE),
        paidBy = o.optString("paidBy", ""),
        person = o.optString("person", ""),
        accountId = o.optString("accountId", ""),
        toAccountId = o.optString("toAccountId", ""),
        tags = o.optString("tags", ""),
        excludeFromBudget = o.optBoolean("excludeFromBudget", false),
        ledgerId = o.optString("ledgerId", ""),
    )

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else getString(key)
    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
}
