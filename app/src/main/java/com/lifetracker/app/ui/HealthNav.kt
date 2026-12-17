package com.lifetracker.app.ui

/** Lets another page (the Timeline) open Health data on a particular page, such as one workout ("wo:<id>"). Read once, then cleared. */
object HealthNav {
    var initial: String = ""

    fun take(): String {
        val s = initial
        initial = ""
        return s
    }
}
