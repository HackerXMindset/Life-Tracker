package com.lifetracker.app.data

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * The meaning side of the memory: a vector for every fact (kept in its own settings file that a backup leaves out, because it can always be
 * made again), the lookup for one message, and the daily tidy. All of it is best effort: with no key, no network or a used-up allowance
 * the memory simply matches by words, as before.
 */
object AgentMemoryIndex {
    private const val PREFS = "agent_memory_vec"
    private const val DAY_MS = 86_400_000L
    private const val TIDY_EVERY_MS = 20 * 60 * 60 * 1000L
    private val tidyLock = Mutex()

    /** A fact's vector, with the tag of the model that made it and a mark of the text it was made from. */
    class Vec(val tag: String, val mark: Int, val v: FloatArray)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, Vec> {
        val o = runCatching { JSONObject(prefs(context).getString("vecs", null).orEmpty()) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Vec>()
        for (id in o.keys()) {
            val e = o.optJSONObject(id) ?: continue
            val v = AgentEmbed.unpack(e.optString("v"))
            if (v.isNotEmpty()) out[id] = Vec(e.optString("t"), e.optInt("m"), v)
        }
        return out
    }

    private fun save(context: Context, vecs: Map<String, Vec>) {
        val o = JSONObject()
        vecs.forEach { (id, x) -> o.put(id, JSONObject().put("t", x.tag).put("m", x.mark).put("v", AgentEmbed.pack(x.v))) }
        prefs(context).edit().putString("vecs", o.toString()).apply()
    }

    /** The mark of a fact's text: a vector made from other text is out of date. */
    fun mark(text: String): Int = text.trim().lowercase().hashCode()

    /** Vectors for the facts that have none (or an old one), in batches; the vectors of facts that are gone are dropped. Returns how many were made. */
    suspend fun sync(context: Context): Int {
        if (!AgentMemory.meaning(context)) return 0
        val facts = AgentMemory.load(context)
        val have = load(context).filterKeys { id -> facts.any { it.id == id } }
        val todo = facts.filter { f -> have[f.id]?.let { it.mark != mark(f.text) } ?: true }
        if (todo.isEmpty()) {
            if (have.size != load(context).size) save(context, have)
            return 0
        }
        val made = AgentEmbed.embed(context, todo.map { it.text }, query = false)
        val merged = HashMap(have)
        if (made != null && made.vectors.size == todo.size) todo.forEachIndexed { i, f -> merged[f.id] = Vec(made.tag, mark(f.text), made.vectors[i]) }
        save(context, merged)
        return if (made == null) 0 else todo.size
    }

    /**
     * The facts for [said]: by words always, and by meaning when a key allows it and the vectors were made by the same model as the one for
     * the message. Waits at most a few seconds for the message's vector.
     */
    suspend fun recall(context: Context, said: String, now: Long): List<MemoryFact> {
        val facts = AgentMemory.load(context)
        if (facts.isEmpty() || said.isBlank()) return emptyList()
        if (!AgentMemory.meaning(context) || said.trim().length < 8) return AgentMemory.relevant(facts, said, now)
        val vecs = load(context)
        if (vecs.isEmpty()) return AgentMemory.relevant(facts, said, now)
        val q = withTimeoutOrNull(4_000L) { AgentEmbed.embed(context, listOf(said.take(500)), query = true) }
        val qv = q?.vectors?.firstOrNull()
        if (q == null || qv == null) return AgentMemory.relevant(facts, said, now)
        val usable = vecs.filterValues { it.tag == q.tag }.mapValues { it.value.v }
        return AgentMemory.relevant(facts, said, now, query = qv, vectors = usable)
    }

    /**
     * Once a day (when the assistant is next used): drops repeats, asks a model to merge and settle contradictions when the list is long
     * enough, and makes vectors for new facts. Returns a line of what changed, or null when it did not run.
     */
    suspend fun tidyIfDue(context: Context, now: Long): String? {
        if (!AgentMemory.auto(context) || now - AgentMemory.lastTidy(context) < TIDY_EVERY_MS) return null
        if (!tidyLock.tryLock()) return null
        try {
            AgentMemory.setLastTidy(context, now)
            var facts = AgentMemory.load(context)
            if (facts.isEmpty()) return null
            sync(context)
            val before = facts.size
            val vecs = load(context).mapValues { it.value.v }
            val (deduped, _) = AgentMemory.dedupe(facts, vecs)
            if (deduped.size != facts.size) AgentMemory.update(context) { current -> AgentMemory.dedupe(current, vecs).first }
            facts = AgentMemory.load(context)
            if (AgentMemory.worthConsolidating(facts)) {
                val ops = AgentMemory.parseOps(FoodPhotoAi.ask(context, AgentMemory.consolidatePrompt(facts), null, false), max = 15)
                if (ops.isNotEmpty()) AgentMemory.update(context) { AgentMemory.merge(it, ops, now) { java.util.UUID.randomUUID().toString().take(6) } }
            }
            sync(context)
            val after = AgentMemory.load(context).size
            return if (after == before) "Memory checked: nothing to tidy." else "Memory tidied: $before facts became $after."
        } finally {
            tidyLock.unlock()
        }
    }
}
