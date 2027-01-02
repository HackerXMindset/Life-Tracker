package com.lifetracker.app.ask

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AboutStoreTest {
    private val dir = Files.createTempDirectory("about").toFile()
    private var next = 0
    private fun store() = AboutStore(File(dir, "about-you.json")) { "f${++next}" }

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    @Test
    fun factsAreKeptForgottenAndBroughtBack() {
        val fact = store().add("  Nanu   is my grandfather ")
        assertEquals("Nanu is my grandfather", store().all().single().text)
        store().remove(fact.id)
        assertTrue(store().all().isEmpty())
        store().restore(fact)
        store().restore(fact)
        assertEquals(listOf(fact), store().all())
    }

    @Test
    fun secretsRepeatsAndTooManyAreRefused() {
        assertFailsWith<Refused> { store().add("my password is hunter2") }
        assertFailsWith<Refused> { store().add("card 4111 1111 1111 1111") }
        assertFailsWith<Refused> { store().add("   ") }
        store().add("likes tea")
        assertFailsWith<Refused> { store().add("Likes tea") }
        repeat(AboutStore.MAX_FACTS - 1) { store().add("fact $it") }
        assertFailsWith<Refused> { store().add("one more") }
        assertEquals(AboutStore.MAX_FACTS, store().all().size)
    }

    @Test
    fun aBrokenFileMeansNothingIsRemembered() {
        File(dir, "about-you.json").writeText("{not json")
        assertTrue(store().all().isEmpty())
    }
}
