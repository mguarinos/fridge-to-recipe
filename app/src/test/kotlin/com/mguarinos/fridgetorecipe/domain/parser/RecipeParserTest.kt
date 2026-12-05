package com.mguarinos.fridgetorecipe.domain.parser

import com.mguarinos.fridgetorecipe.domain.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeParserTest {
    private val omelette =
        """{"title":"Omelette","used":["eggs"],"missing":["chives"],"steps":["Beat.","Fry."],"minutes":10}"""
    private val soup = """{"title":"Soup","used":["leek"],"missing":[],"steps":["Boil."],"minutes":25}"""
    private val envelope = """{"recipes":[$omelette]}"""
    private val expected = Recipe("Omelette", listOf("eggs"), listOf("chives"), listOf("Beat.", "Fry."), 10)

    private fun single(text: String): Recipe = RecipeParser.parse(text)!!.single()

    private fun withField(field: String): Recipe = single("""{"recipes":[{"title":"T","steps":["s"],$field}]}""")

    private fun titles(text: String) = RecipeParser.parse(text)?.map { it.title }

    @Test
    fun plainEnvelope() = assertEquals(expected, single(envelope))

    @Test
    fun jsonCodeFence() = assertEquals(expected, single("```json\n$envelope\n```"))

    @Test
    fun bareCodeFence() = assertEquals(expected, single("```\n$envelope\n```"))

    @Test
    fun unclosedCodeFence() = assertEquals(expected, single("```json\n$envelope"))

    @Test
    fun proseBefore() = assertEquals(expected, single("Sure! Here are your recipes:\n$envelope"))

    @Test
    fun proseAfter() = assertEquals(expected, single("$envelope\nEnjoy your meal {and} have fun."))

    @Test
    fun strayOpeningBraceInProse() = assertEquals(expected, single("Use { for sets. $envelope"))

    @Test
    fun strayClosingBraceInProse() = assertEquals(expected, single("Done } $envelope"))

    @Test
    fun balancedBracketsInProse() = assertEquals(expected, single("[Note] {tip} follows: $envelope"))

    @Test
    fun numberedReferenceInProse() = assertEquals(expected, single("See [1]. $envelope"))

    @Test
    fun bracesInsideStrings() {
        val recipe = withField(""""used":["a } b { c"]""")
        assertEquals(listOf("a } b { c"), recipe.used)
    }

    @Test
    fun escapedQuotesInsideStrings() {
        val recipe = withField(""""used":["say \"}\" twice"]""")
        assertEquals(listOf("say \"}\" twice"), recipe.used)
    }

    @Test
    fun bareArray() = assertEquals(listOf("Omelette", "Soup"), titles("[$omelette,$soup]"))

    @Test
    fun singleRecipeObject() = assertEquals(expected, single(omelette))

    @Test
    fun recipeWrapper() = assertEquals(expected, single("""{"recipe":$omelette}"""))

    @Test
    fun recipesAsSingleObject() = assertEquals(expected, single("""{"recipes":$omelette}"""))

    @Test
    fun severalSeparateObjects() = assertEquals(listOf("Omelette", "Soup"), titles("1. $omelette\n2. $soup"))

    @Test
    fun severalEnvelopes() = assertEquals(listOf("Omelette", "Soup"), titles("""$envelope {"recipes":[$soup]}"""))

    @Test
    fun echoedTemplateIsIgnored() {
        val template = """{"recipes":[{"title":"","used":[],"missing":[],"steps":[],"minutes":0}]}"""
        assertEquals(listOf("Omelette"), titles("$template\n$envelope"))
        assertNull(RecipeParser.parse(template))
    }

    @Test
    fun trailingCommaInArray() = assertEquals(listOf("eggs"), withField(""""used":["eggs",]""").used)

    @Test
    fun trailingCommaInObject() = assertEquals(expected, single("""{"recipes":[$omelette,],}"""))

    @Test
    fun unknownKeysIgnored() = assertEquals(5, withField(""""minutes":5,"difficulty":"easy","x":{"y":1}""").minutes)

    @Test
    fun missingFieldsDefault() {
        assertEquals(Recipe("T", steps = listOf("s")), single("""{"title":"T","steps":["s"]}"""))
    }

    @Test
    fun nullFieldsDefault() {
        val recipe = withField(""""used":null,"missing":null,"minutes":null""")
        assertEquals(Recipe("T", steps = listOf("s")), recipe)
    }

    @Test
    fun minutesAsString() = assertEquals(15, withField(""""minutes":"15"""").minutes)

    @Test
    fun minutesWithUnit() = assertEquals(15, withField(""""minutes":"15 min"""").minutes)

    @Test
    fun minutesInSpanish() = assertEquals(20, withField(""""minutes":"20 minutos"""").minutes)

    @Test
    fun fractionalMinutesRoundUp() = assertEquals(13, withField(""""minutes":12.5""").minutes)

    @Test
    fun hoursAreConvertedToMinutes() {
        assertEquals(60, withField(""""minutes":"1 hour"""").minutes)
        assertEquals(90, withField(""""minutes":"1 h 30"""").minutes)
    }

    @Test
    fun rangeOfMinutesTakesTheUpperEnd() = assertEquals(30, withField(""""minutes":"20-30"""").minutes)

    @Test
    fun negativeMinutesBecomeZero() = assertEquals(0, withField(""""minutes":-5""").minutes)

    @Test
    fun booleanMinutesBecomeZero() = assertEquals(0, withField(""""minutes":true""").minutes)

    @Test
    fun hugeMinutesStayHuge() = assertEquals(Int.MAX_VALUE, withField(""""minutes":1e300""").minutes)

    @Test
    fun usedAsString() = assertEquals(listOf("eggs"), withField(""""used":"eggs"""").used)

    @Test
    fun usedAsObjects() = assertEquals(listOf("egg 2"), withField(""""used":[{"name":"egg","quantity":"2"}]""").used)

    @Test
    fun numbersInListsBecomeText() = assertEquals(listOf("3"), withField(""""used":[3]""").used)

    @Test
    fun noneAndBlankItemsDropped() =
        assertEquals(emptyList<String>(), withField(""""missing":["None",""," "]""").missing)

    @Test
    fun stepsAsSingleStringSplitOnLines() {
        assertEquals(listOf("Chop.", "Fry."), single("""{"title":"T","steps":"1. Chop.\n2. Fry."}""").steps)
    }

    @Test
    fun stepNumbersRemovedButQuantitiesKept() {
        val steps = single("""{"title":"T","steps":["2) Stir.","1.5 cups of water go in."]}""").steps
        assertEquals(listOf("Stir.", "1.5 cups of water go in."), steps)
    }

    @Test
    fun stepsAsObjectsDropStepNumbers() {
        val steps = single("""{"title":"T","steps":[{"step":1,"text":"Chop."}]}""").steps
        assertEquals(listOf("Chop."), steps)
    }

    @Test
    fun wrongTypeForRecipes() {
        assertNull(RecipeParser.parse("""{"recipes":"none"}"""))
        assertNull(RecipeParser.parse("""{"recipes":3}"""))
        assertNull(RecipeParser.parse("""{"recipes":["a","b"]}"""))
    }

    @Test
    fun emptyRecipes() = assertNull(RecipeParser.parse("""{"recipes":[]}"""))

    @Test
    fun unrelatedJson() = assertNull(RecipeParser.parse("""{"error":"no idea"}"""))

    @Test
    fun emptyText() = assertNull(RecipeParser.parse(""))

    @Test
    fun onlyProse() = assertNull(RecipeParser.parse("I cannot help with that."))

    @Test
    fun truncatedEnvelopeKeepsCompleteRecipes() =
        assertTrue(RecipeParser.parse(envelope.dropLast(2)).orEmpty().isNotEmpty())

    @Test
    fun completeRecipeBeforeATruncatedOneIsRecovered() =
        assertEquals(1, RecipeParser.parse("""{"recipes":[$omelette,{"title":"So""")?.size)

    @Test
    fun truncatedInsideString() = assertNull(RecipeParser.parse("""{"recipes":[{"title":"Ome"""))

    @Test
    fun mismatchedBracketsKeepTheCompleteRecipe() =
        assertEquals(1, RecipeParser.parse("""{"recipes":[$omelette}]""")?.size)

    @Test
    fun missingCommaStillYieldsBothRecipes() =
        assertEquals(2, RecipeParser.parse("""{"recipes":[$omelette $soup]}""")?.size)

    @Test
    fun brokenObjectFollowedByValidOne() = assertEquals(listOf("Omelette"), titles("""{"title" "x"} $envelope"""))

    @Test
    fun deeplyNestedInputDoesNotCrash() = assertNull(RecipeParser.parse("[".repeat(50_000)))

    @Test
    fun frenchAccents() {
        val recipe = single(
            """{"recipes":[{"title":"Crème brûlée","used":["œufs"],"steps":["Préchauffez l'four."],"minutes":40}]}"""
        )
        assertEquals("Crème brûlée", recipe.title)
        assertEquals(listOf("œufs"), recipe.used)
    }

    @Test
    fun frenchProseAndGuillemets() {
        val text = "Voici une idée « rapide » :\n" +
            """{"title":"Poêlée d'été","steps":["Émincez les légumes « finement »."],"minutes":15}"""
        assertEquals(listOf("Émincez les légumes « finement »."), single(text).steps)
    }

    @Test
    fun spanishAccents() {
        val recipe = single(
            """¡Claro! {"recipes":[{"title":"Piña asada","used":["piña","limón"],"steps":["¿Listo? Ásala."]}]}"""
        )
        assertEquals(listOf("piña", "limón"), recipe.used)
        assertEquals(listOf("¿Listo? Ásala."), recipe.steps)
    }

    @Test
    fun unicodeEscapes() = assertEquals("Café", single("""{"title":"Café","steps":["s"]}""").title)

    @Test
    fun rawNewlineInsideStringDoesNotCrash() {
        val recipes = RecipeParser.parse("{\"title\":\"A\nB\",\"steps\":[\"s\"]}")
        assertTrue(recipes == null || recipes.single().title == "A B")
    }

    @Test
    fun recipeCountClamped() {
        val many = List(25) { omelette }.joinToString(",")
        assertEquals(RecipeParser.MAX_RECIPES, RecipeParser.parse("[$many]")!!.size)
    }

    @Test
    fun listsAndTextsClamped() {
        val items = List(100) { "\"i$it\"" }.joinToString(",")
        val long = "x".repeat(2_000)
        val recipe = single("""{"title":"$long","used":[$items],"missing":["$long"],"steps":[$items,"$long"]}""")
        assertEquals(RecipeParser.MAX_TITLE_LENGTH, recipe.title.length)
        assertEquals(RecipeParser.MAX_ITEMS, recipe.used.size)
        assertEquals(RecipeParser.MAX_ITEM_LENGTH, recipe.missing.single().length)
        assertEquals(RecipeParser.MAX_STEPS, recipe.steps.size)
    }

    @Test
    fun whitespaceCollapsed() = assertEquals("A B", single("""{"title":"  A \t  B ","steps":["s"]}""").title)
}
