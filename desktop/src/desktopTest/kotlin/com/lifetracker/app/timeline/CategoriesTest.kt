package com.lifetracker.app.timeline

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoriesTest {
    private val rules = CategoryRules()

    private fun program(process: String, ms: Long = 1000) = Segment(0, ms, process, null, null)
    private fun site(site: String, ms: Long = 1000) = Segment(0, ms, "brave.exe", site, null)

    @Test
    fun knownProgramsAndSitesHaveACategory() {
        assertEquals("Work", rules.of(program("Code.exe")).name)
        assertEquals("Friends", rules.of(program("WhatsApp.exe")).name)
        assertEquals("Movies and shows", rules.of(site("www.youtube.com")).name)
        assertEquals("Shopping", rules.of(site("amazon.in")).name)
    }

    @Test
    fun anythingElseIsNotSortedRatherThanGuessed() {
        assertEquals(Categories.NOT_SORTED, rules.of(program("mystery.exe")))
        assertEquals(Categories.NOT_SORTED, rules.of(site("example.org")))
        assertEquals(Categories.NOT_SORTED, rules.of(program("brave.exe")))
    }

    @Test
    fun aSiteTakesTheRuleAboveItAndTheClosestWins() {
        assertEquals("Study", rules.of(site("en.wikipedia.org")).name)
        assertEquals("Work", rules.of(site("docs.google.com")).name)
        val own = rules.with(CategoryRules.siteKey("google.com"), "Screen")
        assertEquals("Work", own.of(site("docs.google.com")).name)
        assertEquals("Screen and leisure", own.of(site("maps.google.com")).name)
        // A name that only ends the same way is a different site.
        assertEquals(Categories.NOT_SORTED, rules.of(site("notyoutube.com")))
    }

    @Test
    fun yourChoiceBeatsTheBuiltInOne() {
        val own = rules.with(CategoryRules.siteKey("www.YouTube.com"), "Study")
        assertEquals("Study", own.of(site("youtube.com")).name)
        assertEquals("Not sorted", own.with(CategoryRules.appKey("Code"), "").of(program("code.exe")).name)
    }

    @Test
    fun totalsByCategoryPutNotSortedLast() {
        val totals = categoryTotals(
            listOf(program("mystery.exe", 9000), program("code.exe", 2000), site("youtube.com", 3000), site("github.com", 500)),
            rules,
        )
        assertEquals(listOf("Movies and shows" to 3000L, "Work" to 2500L, "Not sorted" to 9000L), totals.map { it.first.name to it.second })
    }

    @Test
    fun theIdsAndColoursAreThePhonesOwn() {
        val phone = File("../app/src/main/java/com/lifetracker/app/data/ActivityTypes.kt").readText()
        for (c in Categories.ALL) {
            val line = phone.lineSequence().first { it.contains("ActivityTypeEntity(\"${c.id}\", \"${c.name}\",") }
            assertTrue(line.contains("0x%08XL".format(c.argb)), "${c.id} has another colour on the phone: $line")
        }
    }

    @Test
    fun choicesAreSavedAndReadBack() {
        val dir = Files.createTempDirectory("cats").toFile()
        val store = CategoryStore(File(dir, "sub/categories.json"))
        assertEquals(CategoryRules(), store.load())
        val own = rules.with("app:foo", "Study").with("site:a.com", "")
        assertTrue(store.save(own))
        assertTrue(store.save(own)) // saving over an existing file works too
        assertEquals(own, store.load())
        File(dir, "sub/categories.json").writeText("{ broken")
        assertEquals(CategoryRules(), store.load())
        File(dir, "sub/categories.json").writeText("""{"app:a": "NoSuchThing", "app:b": "Work"}""")
        assertEquals(mapOf("app:b" to "Work"), store.load().own)
        dir.deleteRecursively()
    }
}
