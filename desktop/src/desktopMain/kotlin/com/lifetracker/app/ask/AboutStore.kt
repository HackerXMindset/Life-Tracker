package com.lifetracker.app.ask

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** One thing the helper remembers about you. */
data class Fact(val id: String, val text: String)

/**
 * What the helper remembers about you on this computer, in `about-you.json`. A fact is only added by you, or by saving a change
 * the helper offered, and every one of them is listed on the Ask page where it can be removed.
 */
class AboutStore(private val file: File, private val newId: () -> String = { UUID.randomUUID().toString().take(8) }) {
    @Synchronized
    fun all(): List<Fact> = try {
        val array = JSONObject(file.readText()).getJSONArray("facts")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val text = o.optString("text").trim()
            if (id.isEmpty() || text.isEmpty()) null else Fact(id, text)
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** The words as they would be kept. Throws [Refused], saying why, when they are not to be kept. */
    fun check(text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(MAX_LENGTH).trim()
        if (clean.isEmpty()) throw Refused("There is nothing to remember.")
        if (looksPrivate(clean)) throw Refused("That looks like a password or a card or ID number, so it is not kept.")
        val have = all()
        if (have.any { it.text.equals(clean, ignoreCase = true) }) throw Refused("That is already remembered.")
        if (have.size >= MAX_FACTS) throw Refused("$MAX_FACTS things are already remembered. Forget one first.")
        return clean
    }

    @Synchronized
    fun add(text: String): Fact {
        val fact = Fact(newId(), check(text))
        write(all() + fact)
        return fact
    }

    @Synchronized
    fun remove(id: String) = write(all().filterNot { it.id == id })

    /** Brings a forgotten fact back as it was. */
    @Synchronized
    fun restore(fact: Fact) {
        if (all().none { it.id == fact.id }) write(all() + fact)
    }

    private fun write(facts: List<Fact>) {
        file.absoluteFile.parentFile?.mkdirs()
        val array = JSONArray()
        facts.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text)) }
        val temp = File(file.absolutePath + ".tmp")
        temp.writeText(JSONObject().put("facts", array).toString(2))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        const val MAX_FACTS = 30
        const val MAX_LENGTH = 160

        /** A password, a code, or a long number such as a card or ID number. The same test as the phone's. */
        fun looksPrivate(text: String): Boolean {
            if (Regex("""\d[\d\s-]{8,}\d""").containsMatchIn(text)) return true
            return Regex("""\b(password|passcode|passwd|otp|cvv|cvc|pin code|api key|secret key)\b""").containsMatchIn(text.lowercase(Locale.ROOT))
        }
    }
}
