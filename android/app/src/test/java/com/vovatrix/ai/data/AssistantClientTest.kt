package com.vovatrix.ai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AssistantClientTest {
    @Test
    fun appendsChatCompletionsToBaseUrl() {
        assertEquals(
            "https://api.example.test/v1/chat/completions",
            AssistantClient.openAiChatUrl("https://api.example.test/v1/")
        )
    }

    @Test
    fun keepsFullChatCompletionsUrl() {
        assertEquals(
            "https://api.example.test/v1/chat/completions",
            AssistantClient.openAiChatUrl("https://api.example.test/v1/chat/completions")
        )
    }

    @Test
    fun rejectsPlainHttpEndpoints() {
        assertThrows(IllegalArgumentException::class.java) {
            AssistantClient.openAiChatUrl("http://example.test/v1")
        }
    }
}
