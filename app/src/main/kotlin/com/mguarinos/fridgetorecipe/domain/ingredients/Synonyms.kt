package com.mguarinos.fridgetorecipe.domain.ingredients

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage

/** A small, intentionally incomplete list of different names for the same food. */
object Synonyms {
    private val groups: List<List<List<String>>> = listOf(
        // English
        listOf("scallion", "green onion", "spring onion"),
        listOf("courgette", "zucchini"),
        listOf("aubergine", "eggplant"),
        listOf("coriander", "cilantro"),
        listOf("prawn", "shrimp"),
        listOf("chickpea", "chick pea", "garbanzo", "garbanzo bean"),
        listOf("bell pepper", "capsicum"),
        listOf("peanut", "groundnut"),
        listOf("arugula", "rocket"),
        // French
        listOf("cacahuète", "cacahouète", "arachide"),
        listOf("oignon vert", "oignon nouveau", "ciboule", "cébette"),
        listOf("crevette", "gambas"),
        // Spanish
        listOf("cacahuete", "cacahuate", "maní"),
        listOf("patata", "papa"),
        listOf("gamba", "camarón", "langostino"),
        listOf("aguacate", "palta"),
        listOf("melocotón", "durazno"),
        listOf("fresa", "frutilla"),
        listOf("judía", "alubia", "frijol")
    ).map { group -> group.map(Normalizer::words) }

    /** [phrase] (folded words) followed by its synonyms. */
    fun expand(phrase: List<String>, language: AppLanguage): List<List<String>> {
        val synonyms = groups
            .filter { group -> group.any { Normalizer.samePhrase(it, phrase, language) } }
            .flatten()
        return (listOf(phrase) + synonyms).distinct()
    }
}
