package com.lifetracker.app.plan

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ActivitiesTest {
    /** The log's activities are the phone's: read the phone's file and compare. */
    @Test
    fun theyMatchThePhone() {
        val phone = File("../app/src/main/java/com/lifetracker/app/data/ActivityTypes.kt").readText()
        val found = Regex("""ActivityTypeEntity\("(\w+)", "([^"]+)", 0x([0-9A-F]{8})L""").findAll(phone)
            .map { Activity(it.groupValues[1], it.groupValues[2], it.groupValues[3].toLong(16)) }
            .toList()
        assertEquals(found, Activities.ALL)
    }

    @Test
    fun anUnknownOneKeepsItsId() {
        assertEquals("Gardening", Activities.byId("Gardening").name)
    }
}
