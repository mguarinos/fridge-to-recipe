package com.mguarinos.fridgetorecipe.domain

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.domain.language.LanguageDetector
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.parser.RecipeParser
import com.mguarinos.fridgetorecipe.domain.validator.RecipeValidator
import com.mguarinos.fridgetorecipe.ui.licences.Markdown
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android compiles regular expressions with ICU, which rejects patterns that the desktop JVM
 * accepts. This walks the text handling once on a device. No model is needed.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceParserTest {
    @Test
    fun brokenAmountsAreRepairedAndValidated() {
        val answer = """{"recipes":[{"title":"Pasta","used":[{"pasta":400g},{"minutes":20}],""" +
            """"missing":["sal"],"steps":["1. Cocer."],"minutes":"20-30 min"}]}"""
        val recipes = RecipeParser.parse(answer)!!
        assertEquals(listOf("400g pasta"), recipes.single().used)
        val request = RecipeRequest(listOf("pasta"), 30, 2, listOf("nueces"), listOf("sal"), AppLanguage.ES)
        assertEquals(1, RecipeValidator.validate(recipes, request).accepted.size)
        LanguageDetector.detect("Cocer la pasta en una olla con agua y sal.")
        Markdown.parse("# Title\n\n- [link](https://example.com)\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n---\n")
    }
}
