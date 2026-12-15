package com.vovatrix.ai.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ChatMessage(
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val id: String = java.util.UUID.randomUUID().toString(),
    val attachmentPath: String? = null,
    val attachmentName: String? = null,
    val attachmentMimeType: String? = null
)

data class AiSettings(
    val provider: String = "gemini",
    val model: String = "gemini-2.5-flash",
    val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    val apiKey: String = "",
    val speakReplies: Boolean = false,
    val fallbackModel: String = ""
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_settings", Context.MODE_PRIVATE)
    private val keyVault = ApiKeyVault(context)

    fun load(): AiSettings {
        val provider = prefs.getString("provider", "gemini") ?: "gemini"
        val fallbackModel = if (provider == "gemini") "gemini-2.5-flash" else "gpt-4o-mini"
        val fallbackUrl = if (provider == "gemini") {
            "https://generativelanguage.googleapis.com/v1beta"
        } else {
            "https://api.openai.com/v1"
        }
        return AiSettings(
            provider = provider,
            model = prefs.getString("model", fallbackModel) ?: fallbackModel,
            baseUrl = prefs.getString("base_url", fallbackUrl) ?: fallbackUrl,
            apiKey = keyVault.read(),
            speakReplies = prefs.getBoolean("speak_replies", false),
            fallbackModel = prefs.getString("fallback_model", "") ?: ""
        )
    }

    fun save(settings: AiSettings) {
        keyVault.write(settings.apiKey)
        prefs.edit()
            .putString("provider", settings.provider)
            .putString("model", settings.model)
            .putString("base_url", settings.baseUrl)
            .putBoolean("speak_replies", settings.speakReplies)
            .putString("fallback_model", settings.fallbackModel)
            .apply()
    }
}

/**
 * API keys are encrypted with AES-GCM using a non-exportable Android Keystore key.
 * There is deliberately no plaintext fallback if Keystore encryption fails.
 */
private class ApiKeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_secret_store", Context.MODE_PRIVATE)

    fun write(value: String) {
        if (value.isBlank()) {
            prefs.edit().remove("api_key_v1").apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val packed = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + "." +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString("api_key_v1", packed).apply()
    }

    fun read(): String {
        val packed = prefs.getString("api_key_v1", null) ?: return ""
        return try {
            val pieces = packed.split(".", limit = 2)
            if (pieces.size != 2) return ""
            val iv = Base64.decode(pieces[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(pieces[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            prefs.edit().remove("api_key_v1").apply()
            ""
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "com.vovatrix.ai.api-key.v1"
    }
}

class ChatStorage(context: Context) {
    private val file = File(context.filesDir, "conversation-v1.json")

    fun load(): List<ChatMessage> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val role = item.optString("role")
                    val text = item.optString("text")
                    val attachmentPath = item.optString("attachmentPath").ifBlank { null }
                    if ((role == "user" || role == "assistant") && (text.isNotBlank() || attachmentPath != null)) {
                        add(
                            ChatMessage(
                                role = role,
                                text = text,
                                timestamp = item.optLong("timestamp", System.currentTimeMillis()),
                                id = item.optString("id").ifBlank {
                                    java.util.UUID.randomUUID().toString()
                                },
                                attachmentPath = attachmentPath,
                                attachmentName = item.optString("attachmentName").ifBlank { null },
                                attachmentMimeType = item.optString("attachmentMimeType").ifBlank { null }
                            )
                        )
                    }
                }
            }.takeLast(MAX_MESSAGES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(messages: List<ChatMessage>) {
        val array = JSONArray()
        messages.takeLast(MAX_MESSAGES).forEach { message ->
            array.put(
                JSONObject()
                    .put("role", message.role)
                    .put("text", message.text.take(MAX_MESSAGE_CHARS))
                    .put("timestamp", message.timestamp)
                    .put("id", message.id)
                    .put("attachmentPath", message.attachmentPath)
                    .put("attachmentName", message.attachmentName)
                    .put("attachmentMimeType", message.attachmentMimeType)
            )
        }
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.writeText(array.toString(), Charsets.UTF_8)
        if (!temporary.renameTo(file)) {
            file.writeText(array.toString(), Charsets.UTF_8)
            temporary.delete()
        }
    }

    private companion object {
        const val MAX_MESSAGES = 80
        const val MAX_MESSAGE_CHARS = 16000
    }
}
