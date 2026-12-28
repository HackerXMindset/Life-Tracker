package com.lifetracker.app.money

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.lifetracker.app.data.CategoryEntity
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.SOURCE_OTHER
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class MoneyBoardTest {
    private val today = LocalDate.of(2026, 12, 28)

    private fun board(db: KairosDatabase) = MoneyBoard(db.moneyDao()) { today }

    private fun withBoard(block: suspend (MoneyBoard, KairosDatabase) -> Unit) {
        val file = File.createTempFile("money", ".db")
        val db = KairosDb.open(file)
        try {
            runBlocking { block(board(db), db) }
        } finally {
            db.close()
            file.delete()
        }
    }

    private suspend fun MoneyBoard.book() = watch().first()

    private fun draft(amount: String, category: String = "x-food") = EntryDraft(amount = amount, categoryId = category, date = "2026-12-28")

    @Test
    fun sumsAreWorkedOutLikeThePhonesKeypadAndRubbishIsRefused() {
        assertEquals(1250.0, typedAmount("1,250"))
        assertEquals(75.5, typedAmount("45.5+30"))
        assertEquals(30.0, typedAmount("10+5*2")) // Left to right, as on the phone.
        assertEquals(25.0, typedAmount("100 / 4"))
        for (wrong in listOf("", "abc", "12a", "1..2", "1.234", "+5", "5+", "-5", "0")) assertNull(typedAmount(wrong), wrong)
    }

    @Test
    fun aFormThatIsNotFinishedSaysWhatIsMissing() = withBoard { board, _ ->
        board.start()
        val categories = board.book().categories
        assertEquals("Choose a category.", draft("10", "").build(null, categories).problem)
        assertNotNull(draft("x").build(null, categories).problem)
        assertNotNull(draft("10").copy(date = "yesterday").build(null, categories).problem)
        assertEquals("Choose two different accounts.", draft("10").copy(kind = KIND_TRANSFER, accountId = "a", toAccountId = "a").build(null, categories).problem)
        // An income category cannot be used for spending.
        assertEquals("Choose a category.", draft("10", "i-salary").build(null, categories).problem)
    }

    @Test
    fun anEntryIsNamedAfterItsCategoryAndOthersMoneyStaysOutOfTheBalance() = withBoard { board, db ->
        board.start()
        val categories = board.book().categories
        val mine = draft("120").copy(tags = "trip, Trip, lunch", person = "Maa").build(null, categories).entry!!
        assertEquals("Food", mine.name)
        assertEquals("trip,lunch", mine.tags)
        val theirs = draft("500").copy(source = SOURCE_OTHER, paidBy = "Maa", person = "ignored").build(null, categories).entry!!
        assertEquals("", theirs.person)
        board.save(mine)
        board.save(theirs)
        val totals = MoneyStats.totals(board.book().entries)
        assertEquals(120.0, totals.spent)
        assertEquals(500.0, totals.paidByOthers)
        assertEquals(listOf("trip", "lunch"), db.moneyDao().allTags().map { it.name })

        // Changing an entry keeps what the form does not show.
        val kept = EntryDraft.of(mine.copy(itemId = "item-1", excludeFromBudget = true)).copy(amount = "99")
            .build(mine.copy(itemId = "item-1", excludeFromBudget = true), categories).entry!!
        assertEquals(mine.id, kept.id)
        assertEquals("item-1", kept.itemId)
        assertTrue(kept.excludeFromBudget)
        assertEquals(99.0, kept.amount)
    }

    @Test
    fun aMonthlyItemIsAddedOnceAMonthAndADeletedEntryStaysDeleted() = withBoard { board, _ ->
        board.start()
        val rent = MoneyItemEntity(
            "rent", "Rent", KIND_EXPENSE, "x-bills", 8000.0, MoneyItemEntity.MONTHLY, 5, "2026-11-01", "", "", false, -1,
        )
        board.saveItem(rent, logNow = false)
        assertEquals(listOf("2026-12-05", "2026-11-05"), board.book().entries.map { it.date })
        assertEquals(0, board.postDue())
        board.delete(board.book().entries.first())
        assertEquals(0, board.postDue())
        assertEquals(1, board.book().entries.size)
    }

    @Test
    fun aQuickItemLogsTodayAndAccountsFollowTheEntries() = withBoard { board, _ ->
        board.start()
        board.saveAccount(MoneyAccountEntity("cash", "Cash", "cash", 0xFF000000L, -1, false, 1000.0))
        board.saveAccount(MoneyAccountEntity("bank", "Bank", "bank", 0xFF000000L, -1, false, 0.0))
        val lassi = MoneyItemEntity("lassi", "Lassi", KIND_EXPENSE, "x-food", 40.0, MoneyItemEntity.OFTEN, 0, "", "", "", false, -1)
        board.saveItem(lassi, logNow = false)
        assertEquals("2026-12-28", board.log(lassi).date)
        val move = EntryDraft(kind = KIND_TRANSFER, amount = "300", date = "2026-12-28", accountId = "cash", toAccountId = "bank")
        board.save(move.build(null, board.book().categories).entry!!)
        val book = board.book()
        assertEquals(700.0, MoneyStats.accountBalance(book.account("cash")!!, book.entries))
        assertEquals(300.0, MoneyStats.accountBalance(book.account("bank")!!, book.entries))

        board.deleteAccount(book.account("bank")!!)
        assertEquals("", board.book().entries.first { it.kind == KIND_TRANSFER }.toAccountId)
    }

    @Test
    fun aCategoryInUseIsHiddenAndAnUnusedOneIsDeleted() = withBoard { board, _ ->
        board.start()
        board.save(draft("10").build(null, board.book().categories).entry!!)
        assertFalse(board.removeCategory(board.book().category("x-food")!!))
        assertTrue(board.book().category("x-food")!!.archived)
        assertTrue(board.removeCategory(board.book().category("x-study")!!))
        assertNull(board.book().category("x-study"))
        // Starting again does not bring a deleted starter category back.
        board.start()
        assertNull(board.book().category("x-study"))
    }

    @Test
    fun theFoodDatabaseGainsTheMoneyTablesWithoutLosingAnything() {
        val file = File.createTempFile("oldmoney", ".db")
        try {
            var db = KairosDb.open(file)
            runBlocking { db.habitDao().upsertCategories(listOf(CategoryEntity("c1", "Mind", 0, 0))) }
            db.close()
            val connection = BundledSQLiteDriver().open(file.absolutePath)
            listOf("money_categories", "money_items", "money_entries", "money_ledgers", "money_budgets", "money_accounts", "money_tags")
                .forEach { connection.execSQL("DROP TABLE `$it`") }
            connection.execSQL("PRAGMA user_version = 3")
            connection.close()

            db = KairosDb.open(file)
            runBlocking {
                assertEquals(listOf("Mind"), db.habitDao().allCategories().map { it.name })
                val board = board(db)
                board.start()
                board.save(draft("10").build(null, board.book().categories).entry!!)
                assertEquals(1, board.book().entries.size)
            }
            db.close()
        } finally {
            file.delete()
        }
    }

    @Test
    fun aBookKeepsItsOwnEntriesAndBudgetsAndDeletingItLeavesTheMainOne() = withBoard { board, db ->
        board.start()
        val categories = board.book().categories
        board.save(draft("100").build(null, categories).entry!!)
        val trip = board.saveLedger(null, "Goa", "$", 500.0)
        board.save(draft("40").build(null, categories).entry!!.copy(ledgerId = trip))
        board.saveBudget("", "", 1000.0)
        board.saveBudget(trip, "", 200.0)
        board.saveBudget(trip, "", 300.0)

        val open = board.watch(trip).first()
        assertEquals(trip, open.ledger)
        assertEquals(listOf(40.0), open.entries.map { it.amount })
        assertEquals(listOf(300.0), open.budgets.map { it.amount })
        // Accounts count the money in every book.
        assertEquals(2, open.everyEntry.size)
        assertEquals(listOf(100.0), board.book().entries.map { it.amount })

        board.deleteLedger(trip)
        board.deleteLedger("")
        val after = board.watch(trip).first()
        assertEquals("", after.ledger)
        assertEquals(listOf(100.0), after.everyEntry.map { it.amount })
        assertEquals(listOf(1000.0), db.moneyDao().allBudgets().map { it.amount })
    }

    @Test
    fun deletingTheTotalBudgetTakesTheCategoryOnesWithIt() = withBoard { board, db ->
        board.start()
        board.saveBudget("", "", 1000.0)
        board.saveBudget("", "x-food", 300.0)
        board.deleteBudget(board.book().budgets.first { it.categoryId == "x-food" })
        assertEquals(1, db.moneyDao().allBudgets().size)
        board.saveBudget("", "x-food", 300.0)
        board.deleteBudget(board.book().budgets.first { it.categoryId.isEmpty() })
        assertTrue(db.moneyDao().allBudgets().isEmpty())
    }

    @Test
    fun renamingATagFollowsItsEntriesAndDeletingItKeepsThem() = withBoard { board, db ->
        board.start()
        val categories = board.book().categories
        board.save(draft("10").copy(tags = "trip, lunch").build(null, categories).entry!!)
        board.saveTag("Goa", 0xFF2196F3, "trip")
        assertEquals("Goa,lunch", board.book().entries.single().tags)
        assertEquals(listOf("Goa", "lunch"), db.moneyDao().allTags().map { it.name })
        board.deleteTag("Goa")
        assertEquals("lunch", board.book().entries.single().tags)
    }
}
