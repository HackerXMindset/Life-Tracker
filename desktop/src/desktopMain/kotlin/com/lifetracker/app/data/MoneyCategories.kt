package com.lifetracker.app.data

/** Rules for tidying categories. */
object MoneyCategories {
    /**
     * The categories of [all] that can be cleared away: nothing in [usedIds] uses them, and a main category also needs
     * every one of its sub-categories to be unused.
     */
    fun unused(all: List<MoneyCategoryEntity>, usedIds: Set<String>): List<MoneyCategoryEntity> {
        val free = all.filter { it.id !in usedIds }
        val freeIds = free.map { it.id }.toSet()
        return free.filter { c -> c.parentId.isNotEmpty() || all.filter { it.parentId == c.id }.all { it.id in freeIds } }
    }

    /** Moves the item at [index] of [list] to [target] (clamped) and returns the new order. */
    fun <T> move(list: List<T>, index: Int, target: Int): List<T> {
        if (index !in list.indices) return list
        val to = target.coerceIn(0, list.size - 1)
        val out = list.toMutableList()
        out.add(to, out.removeAt(index))
        return out
    }
}
