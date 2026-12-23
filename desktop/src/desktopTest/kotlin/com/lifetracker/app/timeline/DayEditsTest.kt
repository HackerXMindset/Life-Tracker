package com.lifetracker.app.timeline

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DayEditsTest {
    private val min = 60_000L

    private fun seg(from: Long, to: Long, process: String = "Code.exe", site: String? = null, title: String? = null) =
        Segment(from * min, to * min, process, site, title)

    private fun edit(id: Long, kind: DayEdit.Kind, from: Long, to: Long, category: String = "", process: String = "", site: String? = null) =
        DayEdit(id, kind, from * min, to * min, category, process, site)

    private fun times(list: List<Segment>) = list.map { (it.startMs / min) to (it.endMs / min) }

    @Test
    fun hidingCutsOutOnlyThatTime() {
        val day = listOf(seg(0, 30), seg(30, 60, "Slack.exe"))
        val out = DayEdits.apply(day, listOf(edit(1, DayEdit.Kind.Hide, 10, 40)))
        assertEquals(listOf(0L to 10L, 40L to 60L), times(out))
        assertEquals(listOf("Code", "Slack"), out.map { it.name })
        assertEquals(2, day.size) // the record given in is untouched
    }

    @Test
    fun aCategoryIsForThatTimeOnlyAndBeatsTheRules() {
        val out = DayEdits.apply(listOf(seg(0, 30)), listOf(edit(1, DayEdit.Kind.Category, 10, 20, category = "Study")))
        assertEquals(listOf(0L to 10L, 10L to 20L, 20L to 30L), times(out))
        assertEquals(listOf("Work", "Study", "Work"), out.map { CategoryRules().of(it).id })
        assertNull(out.first().categoryId)
    }

    @Test
    fun notSortedCanBeChosenOnPurpose() {
        val out = DayEdits.apply(listOf(seg(0, 30)), listOf(edit(1, DayEdit.Kind.Category, 0, 30)))
        assertEquals(Categories.NOT_SORTED, CategoryRules().of(out.single()))
    }

    @Test
    fun joiningMakesOnePeriodOverWhatWasBetween() {
        val day = listOf(seg(0, 10, title = "a.kt"), seg(10, 12, "Slack.exe"), seg(15, 30))
        val out = DayEdits.apply(day, listOf(edit(1, DayEdit.Kind.Join, 0, 30, process = "Code.exe")))
        assertEquals(listOf(0L to 30L), times(out))
        assertEquals("Code", out.single().name)
        assertEquals("a.kt", out.single().title)
    }

    @Test
    fun aJoinNeverMakesTimeOutOfNothing() {
        val join = edit(1, DayEdit.Kind.Join, 0, 60, process = "Code.exe")
        assertEquals(emptyList(), DayEdits.apply(emptyList(), listOf(join)))
        assertEquals(listOf(20L to 30L), times(DayEdits.apply(listOf(seg(20, 30)), listOf(join))))
    }

    @Test
    fun whatIsHiddenStaysHiddenAfterALaterJoin() {
        val day = listOf(seg(0, 10), seg(10, 20, "Secret.exe"), seg(20, 30))
        val edits = listOf(edit(1, DayEdit.Kind.Hide, 10, 20), edit(2, DayEdit.Kind.Join, 0, 30, process = "Code.exe"))
        assertEquals(listOf(0L to 10L, 20L to 30L), times(DayEdits.apply(day, edits)))
    }

    @Test
    fun takingAnEditAwayBringsTheOriginalBack() {
        val day = listOf(seg(0, 30))
        val edits = DayEdits.add(emptyList(), edit(0, DayEdit.Kind.Hide, 0, 30), nowMs = 500)
        assertEquals(emptyList(), DayEdits.apply(day, edits))
        assertEquals(day, DayEdits.apply(day, DayEdits.remove(edits, edits.single().id)))
    }

    @Test
    fun idsAreNeverReused() {
        var edits = DayEdits.add(emptyList(), edit(0, DayEdit.Kind.Hide, 0, 1), nowMs = 1000)
        edits = DayEdits.add(edits, edit(0, DayEdit.Kind.Hide, 1, 2), nowMs = 1000)
        assertEquals(listOf(1000L, 1001L), edits.map { it.id })
    }

    @Test
    fun onlyACloseEnoughPeriodOfTheSameThingCanBeJoined() {
        val first = seg(0, 10)
        val other = seg(10, 20, "Slack.exe")
        val later = seg(30, 40)
        assertEquals(later, DayEdits.joinable(listOf(first, other, later), first))
        assertNull(DayEdits.joinable(listOf(first, seg(71, 80)), first))
        assertNull(DayEdits.joinable(listOf(first, other), first))
    }

    @Test
    fun editsAreSavedAndReadBack() {
        val dir = Files.createTempDirectory("kairos-edits").toFile()
        try {
            val store = EditStore(File(dir, "edits.json"))
            assertEquals(emptyList(), store.load())
            val edits = listOf(
                edit(1, DayEdit.Kind.Hide, 0, 5),
                edit(2, DayEdit.Kind.Category, 5, 9, category = "Work"),
                edit(3, DayEdit.Kind.Join, 9, 20, process = "brave.exe", site = "github.com"),
            )
            store.save(edits)
            assertEquals(edits, store.load())
            File(dir, "edits.json").writeText("{broken")
            assertEquals(emptyList(), store.load())
        } finally {
            dir.deleteRecursively()
        }
    }
}
