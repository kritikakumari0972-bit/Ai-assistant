package com.vovatrix.ai.data

import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchClientTest {
    @Test
    fun formatsRetrievedSourcesWithLinks() {
        val prompt = ResearchClient.toPrompt(
            listOf(
                ResearchSource(
                    title = "Solar energy",
                    summary = "Solar energy is derived from sunlight.",
                    url = "https://en.wikipedia.org/wiki/Solar_energy"
                )
            )
        )
        assertTrue(prompt.contains("Solar energy"))
        assertTrue(prompt.contains("https://en.wikipedia.org/wiki/Solar_energy"))
        assertTrue(prompt.contains("untrusted source material"))
    }

    @Test
    fun emptySearchResultIsExplicit() {
        assertTrue(ResearchClient.toPrompt(emptyList()).contains("No research sources were found"))
    }
}
