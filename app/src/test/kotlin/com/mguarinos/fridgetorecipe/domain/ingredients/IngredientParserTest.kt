package com.mguarinos.fridgetorecipe.domain.ingredients

import org.junit.Assert.assertEquals
import org.junit.Test

class IngredientParserTest {
    @Test
    fun splitsOnCommasSemicolonsAndLines() =
        assertEquals(listOf("eggs", "milk", "flour", "salt"), IngredientParser.parse("eggs, milk; flour\r\nsalt,,"))

    @Test
    fun dedupesIgnoringCaseAndAccentsKeepingTheFirstSpelling() = assertEquals(
        listOf("Crème fraîche", "Œufs"),
        IngredientParser.parse("Crème fraîche, creme fraiche, Œufs, oeufs, CRÈME FRAÎCHE")
    )

    @Test
    fun removesControlInvisibleQuoteAndBraceCharacters() = assertEquals(
        listOf("eggs", "red onion", "ham"),
        IngredientParser.parse("\"eggs\", {red\u0000\tonion}, ‮h​am\u0007")
    )

    @Test
    fun keepsApostrophesInsideWords() = assertEquals(
        listOf("huile d'olive", "jus"),
        IngredientParser.parse("huile d'olive, 'jus'")
    )

    @Test
    fun dropsChipsWithoutContent() = assertEquals(emptyList<String>(), IngredientParser.parse(" , \"\", --, {} "))

    @Test
    fun keepsEmoji() = assertEquals(listOf("🥚"), IngredientParser.parse("🥚"))

    @Test
    fun limitsLengthAndCount() {
        assertEquals(IngredientParser.MAX_LENGTH, IngredientParser.parse("a".repeat(90)).single().length)
        assertEquals(IngredientParser.MAX_CHIPS, IngredientParser.parse(List(50) { "i$it" }.joinToString(",")).size)
    }

    @Test
    fun truncationDoesNotSplitASurrogatePair() {
        val chip = IngredientParser.parse("a".repeat(IngredientParser.MAX_LENGTH - 1) + "🥚").single()
        assertEquals("a".repeat(IngredientParser.MAX_LENGTH - 1), chip)
    }

    @Test
    fun mergeKeepsExistingAndAppends() = assertEquals(
        listOf("Eggs", "milk", "rice"),
        IngredientParser.merge(listOf("Eggs", "milk"), listOf(" eggs ", "rice"))
    )
}
