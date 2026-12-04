package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyManageTest {
    private fun entry(tags: String) = MoneyEntryEntity(
        id = "e", date = "2026-12-01", kind = KIND_EXPENSE, categoryId = "c", name = "x", amount = 1.0,
        note = "", itemId = "", source = 0, paidBy = "", tags = tags,
    )

    private fun cat(id: String, parent: String = "") = MoneyCategoryEntity(id, id, 0xFF000000, KIND_EXPENSE, 0, false, "", parent)

    @Test fun splitsAndJoinsTags() {
        assertEquals(listOf("a", "b"), MoneyTags.split(" a, b ,,a"))
        assertEquals("a,b", MoneyTags.join(listOf("a", " b", "a", "")))
    }

    @Test fun countsTagsOverEntries() {
        val counts = MoneyTags.counts(listOf(entry("a,b"), entry("a"), entry("")))
        assertEquals(2, counts["a"])
        assertEquals(1, counts["b"])
    }

    @Test fun renameMergesWithAnExistingTag() {
        assertEquals("x,b", MoneyTags.rename("a,b", "a", "x"))
        assertEquals("B", MoneyTags.rename("a,b", "a", "B"))
        assertEquals("b", MoneyTags.remove("a,b", "A"))
    }

    @Test fun namesAreChecked() {
        assertEquals("Tag name is required", MoneyTags.problem("  ", emptyList()))
        assertEquals("Tag name already exists", MoneyTags.problem("Food", listOf("food")))
        assertEquals("Tag name is too long", MoneyTags.problem("x".repeat(21), emptyList()))
        assertNotNull(MoneyTags.problem("a,b", emptyList()))
        assertNull(MoneyTags.problem("Trip", listOf("Food")))
    }

    @Test fun paletteHasTwentyAndWraps() {
        assertEquals(20, MoneyTags.PALETTE.size)
        assertEquals(MoneyTags.PALETTE[0], MoneyTags.colorAt(20))
        assertEquals(MoneyTags.PALETTE[19], MoneyTags.colorAt(-1))
    }

    @Test fun unusedKeepsAParentWhoseChildIsUsed() {
        val all = listOf(cat("p"), cat("k1", "p"), cat("k2", "p"), cat("lonely"), cat("q"), cat("q1", "q"))
        val goes = MoneyCategories.unused(all, usedIds = setOf("k1", "q")).map { it.id }.toSet()
        // p stays (k1 is used), k1 stays, k2 goes, lonely goes, q stays (used), q1 goes.
        assertEquals(setOf("k2", "lonely", "q1"), goes)
    }

    @Test fun movesAnItem() {
        assertEquals(listOf("c", "a", "b"), MoneyCategories.move(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("b", "a", "c"), MoneyCategories.move(listOf("a", "b", "c"), 0, 1))
        assertEquals(listOf("a", "b", "c"), MoneyCategories.move(listOf("a", "b", "c"), 5, 0))
        assertEquals(listOf("b", "c", "a"), MoneyCategories.move(listOf("a", "b", "c"), 0, 9))
    }

    @Test fun searchFindsTags() {
        val e = entry("trip,work")
        assertEquals(true, MoneyStats.matches(e, "Food", "trip"))
        assertEquals(false, MoneyStats.matches(e, "Food", "holiday"))
    }
}
