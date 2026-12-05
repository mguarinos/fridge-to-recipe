package com.mguarinos.fridgetorecipe.domain.ingredients

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import java.text.Normalizer as UnicodeNormalizer
import java.util.Locale

/**
 * Text normalisation for comparisons only; the text shown to the user is never changed.
 *
 * This is a deliberately simple filter (accent folding and naive plural handling). It is **not**
 * an allergen or food-safety guarantee.
 */
object Normalizer {
    private const val MIN_STEM = 2
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    /** Lowercase without accents or ligatures: "Œufs Brouillés" becomes "oeufs brouilles". */
    fun fold(text: String): String = UnicodeNormalizer.normalize(text, UnicodeNormalizer.Form.NFD)
        .replace(MARKS, "")
        .lowercase(Locale.ROOT)
        .replace("œ", "oe")
        .replace("æ", "ae")

    /** Folded words. Apostrophes and hyphens separate words. */
    fun words(text: String): List<String> = fold(text).split(NON_WORD).filter { it.isNotEmpty() }

    /**
     * The possible singular forms of a folded word, including the word itself. Several candidates
     * are returned because suffix rules alone cannot tell "olives" (olive) from "tomatoes" (tomato).
     */
    fun forms(word: String, language: AppLanguage): Set<String> {
        val forms = mutableSetOf(word)

        fun strip(suffix: String, replacement: String = "") {
            if (word.endsWith(suffix)) {
                val stem = word.dropLast(suffix.length) + replacement
                if (stem.length >= MIN_STEM) forms += stem
            }
        }
        strip("s")
        when (language) {
            AppLanguage.EN -> {
                strip("es")
                strip("ies", "y")
            }
            AppLanguage.FR -> strip("x")
            AppLanguage.ES -> {
                strip("es")
                strip("ces", "z")
            }
        }
        return forms
    }

    /** Whether two folded words are equal, allowing singular and plural differences. */
    fun sameWord(first: String, second: String, language: AppLanguage): Boolean {
        if (first == second) return true
        val secondForms = forms(second, language)
        return forms(first, language).any { it in secondForms }
    }

    fun samePhrase(first: List<String>, second: List<String>, language: AppLanguage): Boolean =
        first.size == second.size && first.indices.all { sameWord(first[it], second[it], language) }

    /** Whole-word search: whether [phrase] appears as consecutive words in [text]. */
    fun containsPhrase(text: List<String>, phrase: List<String>, language: AppLanguage): Boolean =
        phrase.isNotEmpty() &&
            (0..text.size - phrase.size).any { start ->
                samePhrase(text.subList(start, start + phrase.size), phrase, language)
            }
}
