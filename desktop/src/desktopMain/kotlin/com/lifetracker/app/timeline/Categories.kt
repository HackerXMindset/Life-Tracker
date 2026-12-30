package com.lifetracker.app.timeline

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/** A label for time. The ids, names and colours are the phone's built-in activities, so the two can be matched up later. */
data class Category(val id: String, val name: String, val argb: Long)

object Categories {
    val ALL: List<Category> = listOf(
        Category("Work", "Work", 0xFF3F51B5L),
        Category("Study", "Study", 0xFF17785AL),
        Category("Reading", "Reading", 0xFF2E9E6BL),
        Category("Creative", "Creative", 0xFFB05FC2L),
        Category("Shows", "Movies and shows", 0xFF7A4FB5L),
        Category("Friends", "Friends", 0xFFD6457FL),
        Category("Shopping", "Shopping", 0xFF6BA32AL),
        Category("Screen", "Screen and leisure", 0xFF8A5FC2L),
    )

    /** What anything without a rule is, instead of guessing. Its id is empty. */
    val NOT_SORTED = Category("", "Not sorted", 0xFF9A8F80L)

    fun byId(id: String?): Category = ALL.firstOrNull { it.id == id } ?: NOT_SORTED
}

/**
 * Which category a program or website belongs to: the person's own choices first, then a short built-in list.
 *
 * Keys are `app:<program name>` and `site:<site>`. A site also takes the rule of the sites above it (mail.example.com takes
 * example.com's), and the closest rule wins. Rules are applied when a day is read, so changing one relabels the past too.
 */
data class CategoryRules(val own: Map<String, String> = emptyMap()) {
    fun ofKey(key: String): Category {
        for (k in chain(key)) {
            own[k]?.let { return Categories.byId(it) }
            BUILT_IN[k]?.let { return Categories.byId(it) }
        }
        return Categories.NOT_SORTED
    }

    fun of(segment: Segment): Category = segment.categoryId?.let { Categories.byId(it) } ?: ofKey(key(segment.process, segment.site))

    /** A copy with [key] set to [categoryId]; an empty id means "Not sorted", even against a built-in rule. */
    fun with(key: String, categoryId: String): CategoryRules = CategoryRules(own + (key to categoryId))

    /** A copy without your own choice for [key], so the built-in list decides again. */
    fun without(key: String): CategoryRules = CategoryRules(own - key)

    private fun chain(key: String): List<String> {
        if (!key.startsWith(SITE)) return listOf(key)
        val parts = key.removePrefix(SITE).split('.')
        // Stop before the last part alone: "com" is not a site.
        return if (parts.size < 2) listOf(key) else (0..parts.size - 2).map { SITE + parts.drop(it).joinToString(".") }
    }

    companion object {
        private const val SITE = "site:"

        fun appKey(programName: String): String = "app:" + programName.lowercase()

        fun siteKey(site: String): String = SITE + site.lowercase().removePrefix("www.")

        fun key(process: String, site: String?): String = if (site != null) siteKey(site) else appKey(DayView.programName(process))

        private val BUILT_IN: Map<String, String> = buildMap {
            fun apps(id: String, vararg names: String) = names.forEach { put(appKey(it), id) }
            fun sites(id: String, vararg names: String) = names.forEach { put(siteKey(it), id) }
            apps(
                "Work", "code", "idea64", "studio64", "devenv", "pycharm64", "webstorm64", "clion64", "windowsterminal", "powershell",
                "pwsh", "cmd", "winword", "excel", "powerpnt", "outlook", "olk", "ms-teams", "teams", "slack", "claude",
            )
            apps("Study", "anki", "obsidian")
            apps("Reading", "acrord32", "acrobat", "sumatrapdf", "kindle", "calibre")
            apps("Creative", "figma", "photoshop", "illustrator", "blender", "obs64", "krita", "gimp", "resolve", "adobe premiere pro")
            apps("Shows", "vlc", "mpv", "netflix")
            apps("Friends", "whatsapp", "whatsapp.root", "telegram", "discord", "signal")
            apps("Screen", "steam", "steamwebhelper", "epicgameslauncher")
            sites(
                "Work", "github.com", "gitlab.com", "stackoverflow.com", "claude.ai", "chatgpt.com", "gemini.google.com",
                "mail.google.com", "docs.google.com", "drive.google.com", "calendar.google.com",
            )
            sites("Study", "wikipedia.org", "coursera.org", "khanacademy.org", "udemy.com", "pw.live", "nptel.ac.in")
            sites("Reading", "medium.com", "substack.com")
            sites("Creative", "figma.com", "canva.com")
            sites("Shows", "youtube.com", "netflix.com", "primevideo.com", "hotstar.com", "jiohotstar.com", "twitch.tv", "crunchyroll.com")
            sites("Friends", "web.whatsapp.com", "web.telegram.org", "discord.com", "messenger.com")
            sites("Shopping", "amazon.in", "amazon.com", "flipkart.com", "myntra.com", "meesho.com")
            sites("Screen", "instagram.com", "reddit.com", "x.com", "twitter.com", "facebook.com")
        }
    }
}

/** Time per category, most first; "Not sorted" always comes last. */
fun categoryTotals(segments: List<Segment>, rules: CategoryRules): List<Pair<Category, Long>> =
    segments.groupBy { rules.of(it) }
        .map { (category, list) -> category to list.sumOf { it.durationMs } }
        .sortedWith(compareBy<Pair<Category, Long>> { it.first == Categories.NOT_SORTED }.thenByDescending { it.second })

/** The person's own choices, kept in `categories.json`. A missing or broken file means "no choices yet". */
class CategoryStore(private val file: File) {
    fun load(): CategoryRules = try {
        val json = JSONObject(file.readText())
        CategoryRules(json.keySet().associateWith { json.optString(it, "") }.filterValues { it.isEmpty() || Categories.byId(it).id == it })
    } catch (e: Exception) {
        CategoryRules()
    }

    /** Written beside the old file and then moved over it, so a crash cannot leave half a file. Returns false if it could not. */
    fun save(rules: CategoryRules): Boolean = try {
        file.absoluteFile.parentFile?.mkdirs()
        val temp = File(file.absolutePath + ".tmp")
        temp.writeText(JSONObject(rules.own).toString(2))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        true
    } catch (e: Exception) {
        false
    }
}
