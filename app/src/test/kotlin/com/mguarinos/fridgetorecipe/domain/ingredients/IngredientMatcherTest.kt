package com.mguarinos.fridgetorecipe.domain.ingredients

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage.EN
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage.ES
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage.FR
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientMatcherTest {
    private fun assertMentions(language: AppLanguage, food: String, vararg texts: String) = texts.forEach {
        assertTrue("'$it' should mention '$food'", IngredientMatcher.mentions(it, food, language))
    }

    private fun assertDoesNotMention(language: AppLanguage, food: String, vararg texts: String) = texts.forEach {
        assertFalse("'$it' should not mention '$food'", IngredientMatcher.mentions(it, food, language))
    }

    @Test
    fun englishPlurals() {
        assertMentions(EN, "egg", "2 Eggs", "an egg", "egg-free")
        assertMentions(EN, "eggs", "one egg")
        assertMentions(EN, "tomato", "Tomatoes")
        assertMentions(EN, "olives", "an olive")
        assertMentions(EN, "berry", "mixed berries")
        assertMentions(EN, "peanut butter", "Spread the peanut butters")
    }

    @Test
    fun wholeWordsOnly() {
        assertDoesNotMention(EN, "egg", "eggplant")
        assertDoesNotMention(EN, "ham", "shallot", "graham")
        assertDoesNotMention(FR, "ail", "volaille")
        assertDoesNotMention(ES, "pan", "panela")
    }

    @Test
    fun frenchPluralsAccentsAndLigatures() {
        assertMentions(FR, "œuf", "Battez les oeufs", "un Œuf")
        assertMentions(FR, "poireau", "des poireaux")
        assertMentions(FR, "crème", "CREMES")
        assertMentions(FR, "pomme de terre", "Pommes de terre sautées")
        assertMentions(FR, "ail", "une gousse d'ail")
    }

    @Test
    fun spanishPluralsAndAccents() {
        assertMentions(ES, "limón", "dos limones")
        assertMentions(ES, "nuez", "unas nueces")
        assertMentions(ES, "huevo", "Bate los huevos")
        assertMentions(ES, "champiñón", "champinones")
    }

    @Test
    fun broadNamesCoverTheirMembers() {
        assertMentions(EN, "nuts", "chopped walnuts", "100 g almonds", "peanut oil")
        assertMentions(EN, "dairy", "20 g butter", "grated Parmesan", "a splash of milk")
        assertMentions(EN, "gluten", "200 g spaghetti", "2 slices of bread")
        assertMentions(EN, "seafood", "6 prawns", "a salmon fillet")
        assertMentions(FR, "fruits à coque", "des amandes", "noisettes grillées")
        assertMentions(FR, "lactose", "200 ml de crème")
        assertMentions(ES, "frutos secos", "unas almendras")
        assertMentions(ES, "marisco", "200 g de gambas", "mejillones")
        assertMentions(ES, "productos lácteos", "queso rallado")
    }

    @Test
    fun broadNamesSkipLookalikes() {
        assertDoesNotMention(EN, "dairy", "peanut butter", "400 ml coconut milk")
        assertDoesNotMention(EN, "nuts", "a pinch of nutmeg", "coconut", "water chestnuts")
        assertDoesNotMention(FR, "noix", "noix de coco", "une pincée de noix de muscade")
        assertDoesNotMention(ES, "nueces", "nuez moscada")
        assertDoesNotMention(EN, "walnuts", "almonds")
    }

    @Test
    fun aLookalikeDoesNotHideTheRealThing() {
        assertMentions(EN, "dairy", "peanut butter and a knob of butter")
    }

    @Test
    fun synonyms() {
        assertMentions(EN, "scallions", "chopped green onion")
        assertMentions(EN, "green onion", "2 scallions")
        assertMentions(EN, "zucchini", "courgettes")
        assertMentions(FR, "cacahuètes", "huile d'arachide")
        assertMentions(ES, "cacahuete", "salsa de maní")
    }

    @Test
    fun blankFoodMentionsNothing() = assertDoesNotMention(EN, " ", "anything")

    @Test
    fun coveredItems() {
        assertTrue(IngredientMatcher.isCovered("2 large eggs", listOf("egg"), EN))
        assertTrue(IngredientMatcher.isCovered("200g rice", listOf("rice"), EN))
        assertTrue(IngredientMatcher.isCovered("tomatoes", listOf("cherry tomatoes"), EN))
        assertTrue(IngredientMatcher.isCovered("salt and pepper", listOf("salt", "pepper"), EN))
        assertTrue(IngredientMatcher.isCovered("zucchini", listOf("courgette"), EN))
        assertTrue(IngredientMatcher.isCovered("2 cuillères à soupe d'huile", listOf("huile d'olive"), FR))
        assertTrue(IngredientMatcher.isCovered("sel et poivre", listOf("sel", "poivre"), FR))
        assertTrue(IngredientMatcher.isCovered("2 dientes de ajo", listOf("ajo"), ES))
        assertTrue(IngredientMatcher.isCovered("sal y pimienta", listOf("sal", "pimienta"), ES))
        assertTrue(IngredientMatcher.isCovered("cloves", listOf("cloves"), EN))
    }

    @Test
    fun uncoveredItems() {
        assertFalse(IngredientMatcher.isCovered("rice vinegar", listOf("rice"), EN))
        assertFalse(IngredientMatcher.isCovered("olive", listOf("olive oil"), EN))
        assertFalse(IngredientMatcher.isCovered("salt and butter", listOf("salt"), EN))
        assertFalse(IngredientMatcher.isCovered("cloves", listOf("garlic"), EN))
        assertFalse(IngredientMatcher.isCovered("pommes de terre", listOf("pomme"), FR))
        assertFalse(IngredientMatcher.isCovered("queso", listOf("huevo"), ES))
    }
}
