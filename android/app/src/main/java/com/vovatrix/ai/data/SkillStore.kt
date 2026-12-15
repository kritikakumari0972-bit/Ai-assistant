package com.vovatrix.ai.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class SkillTemplate(
    val id: String,
    val name: String,
    val instructions: String,
    val createdAt: Long
)

/**
 * Locally authored prompt templates. Skills are plain instructions only: they cannot
 * execute code, call apps, install packages or grant permissions.
 */
class SkillStore(context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_skills", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<SkillTemplate> {
        return try {
            val array = JSONArray(prefs.getString("skills_v1", "[]") ?: "[]")
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val name = item.optString("name").trim()
                    val instructions = item.optString("instructions").trim()
                    if (name.isNotBlank() && instructions.isNotBlank()) {
                        add(
                            SkillTemplate(
                                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                                name = name.take(MAX_NAME_CHARS),
                                instructions = instructions.take(MAX_INSTRUCTION_CHARS),
                                createdAt = item.optLong("createdAt")
                            )
                        )
                    }
                }
            }.sortedBy { it.name.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(name: String, instructions: String): SkillTemplate {
        val cleanName = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_CHARS)
        val cleanInstructions = instructions.trim().take(MAX_INSTRUCTION_CHARS)
        require(cleanName.isNotBlank()) { "Enter a skill name." }
        require(cleanInstructions.isNotBlank()) { "Enter skill instructions." }
        val previous = all().firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        val item = SkillTemplate(
            id = previous?.id ?: UUID.randomUUID().toString(),
            name = cleanName,
            instructions = cleanInstructions,
            createdAt = previous?.createdAt ?: System.currentTimeMillis()
        )
        val updated = all().filterNot { it.id == item.id } + item
        persist(updated)
        return item
    }

    @Synchronized
    fun remove(id: String) {
        persist(all().filterNot { it.id == id })
    }

    private fun persist(items: List<SkillTemplate>) {
        val array = JSONArray()
        items.takeLast(MAX_SKILLS).forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("instructions", it.instructions)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString("skills_v1", array.toString()).apply()
    }

    private companion object {
        const val MAX_SKILLS = 30
        const val MAX_NAME_CHARS = 48
        const val MAX_INSTRUCTION_CHARS = 3000
    }
}
