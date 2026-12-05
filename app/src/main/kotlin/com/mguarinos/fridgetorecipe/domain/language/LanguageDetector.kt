package com.mguarinos.fridgetorecipe.domain.language

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import java.text.Normalizer
import java.util.Locale

/** Public signature is used by evaluation. A stopword-ratio detector for the three app languages. */
object LanguageDetector {
    private const val MIN_HITS = 2
    private const val MIN_RATIO = 0.08
    private const val MIN_LEAD = 1.5

    private val NON_LETTER = Regex("[^\\p{L}]+")

    // Mostly words that belong to one language; "de", "la", "a" or "en" would not tell them apart.
    private val stopwords: Map<AppLanguage, Set<String>> = mapOf(
        AppLanguage.EN to
            "the and with of to in for until then add it is are your you or from into over on at " +
            "heat cook stir serve them this that some pan well about when while before after",
        AppLanguage.FR to
            "le les des du et avec dans pour puis jusqu une au aux sur est sont votre vous ou ce cette " +
            "ajoutez ajouter faites faire cuire mélangez servez poêle feu pendant ensuite bien " +
            "quelques œufs oeufs coupez versez à il elle ne pas plus très",
        AppLanguage.ES to
            "el los las y con del una por para hasta luego añade añadir agrega cocina cocinar " +
            "mezcla sirve sartén fuego durante después bien minutos huevos corta vierte al " +
            "su sus es son o lo se como más muy"
    ).mapValues { (_, words) -> words.split(' ').toSet() }

    /** Null when the text gives no clear signal. */
    fun detect(text: String): AppLanguage? {
        val words = Normalizer.normalize(text, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .split(NON_LETTER)
            .filter { it.isNotEmpty() }
        val scores = stopwords
            .map { (language, known) -> language to words.count { it in known } }
            .sortedByDescending { it.second }
        val (language, hits) = scores[0]
        val runnerUp = scores[1].second
        val clear = hits >= MIN_HITS && hits >= words.size * MIN_RATIO && hits >= runnerUp * MIN_LEAD
        return language.takeIf { clear }
    }
}
