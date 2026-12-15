package com.vovatrix.ai.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MemoryFact(
    val id: String,
    val text: String,
    val createdAt: Long
)

/** User-controlled local memory. Facts are never extracted or saved automatically. */
class MemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_memory", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<MemoryFact> {
        val raw = prefs.getString("facts_v1", "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val text = item.optString("text").trim()
                    if (text.isNotBlank()) {
                        add(
                            MemoryFact(
                                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                                text = text.take(MAX_FACT_CHARS),
                                createdAt = item.optLong("createdAt", 0L)
                            )
                        )
                    }
                }
            }.takeLast(MAX_FACTS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun add(text: String): MemoryFact {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(MAX_FACT_CHARS)
        require(clean.isNotBlank()) { "Memory cannot be empty." }
        val fact = MemoryFact(UUID.randomUUID().toString(), clean, System.currentTimeMillis())
        save((all() + fact).takeLast(MAX_FACTS))
        return fact
    }

    @Synchronized
    fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove("facts_v1").apply()
    }

    fun promptContext(): String {
        val facts = all()
        if (facts.isEmpty()) return ""
        return facts.joinToString(
            prefix = "User-approved memory facts (use only when relevant; do not infer new sensitive facts):\n",
            separator = "\n"
        ) { "- " + it.text }
    }

    private fun save(facts: List<MemoryFact>) {
        val array = JSONArray()
        facts.takeLast(MAX_FACTS).forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("text", it.text)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString("facts_v1", array.toString()).apply()
    }

    private companion object {
        const val MAX_FACTS = 60
        const val MAX_FACT_CHARS = 500
    }
}
