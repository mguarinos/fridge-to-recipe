package com.mguarinos.fridgetorecipe.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shapes Gemma 4 produced on a Pixel 10 Pro NPU when asked for amounts. */
class RecipeParserAmountsTest {
    @Test
    fun pairsDirectlyInsideTheListBecomeStrings() {
        val answer = """```json
{"recipes":[{"title":"Pollo","used":["pechuga de pollo": "500 g", "arroz": "200 g"],"missing":["sal"],""" +
            """"steps":["Cocer."],"minutes":40}]}
```"""
        val recipe = RecipeParser.parse(answer)!!.single()
        assertEquals(listOf("500 g pechuga de pollo", "200 g arroz"), recipe.used)
        assertEquals(listOf("sal"), recipe.missing)
    }

    @Test
    fun oneEntryObjectsWithUnquotedAmountsBecomeStrings() {
        val answer = """{"recipes":[{"title":"Pasta","used":[{"pasta":400g},{"ajo":3 dientes},""" +
            """{"pimienta":1 teaspoon},{"minutes":20}],"missing":[],"steps":["Cocer."],"minutes":20}]}"""
        val recipe = RecipeParser.parse(answer)!!.single()
        assertEquals(listOf("400g pasta", "3 dientes ajo", "1 teaspoon pimienta"), recipe.used)
        assertEquals(20, recipe.minutes)
    }

    @Test
    fun plainStringsAreLeftAlone() {
        val answer = """{"recipes":[{"title":"T","used":["2 huevos","1/2 cebolla"],"steps":["x"],"minutes":5}]}"""
        assertTrue(RecipeParser.parse(answer)!!.single().used == listOf("2 huevos", "1/2 cebolla"))
    }
}
