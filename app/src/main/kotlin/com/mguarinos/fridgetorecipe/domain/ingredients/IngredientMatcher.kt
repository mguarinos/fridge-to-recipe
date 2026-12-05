package com.mguarinos.fridgetorecipe.domain.ingredients

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage

/** Word-based matching between ingredient names. A convenience filter, not an allergen guarantee. */
object IngredientMatcher {
    /** Folded quantity, unit, article and description words in the three languages. */
    private val FILLER: Set<String> = (
        // English
        "a an the of some few more to taste optional fresh dried chopped sliced diced minced grated " +
            "cooked raw large small medium ripe finely cup cups tbsp tsp tablespoon tablespoons teaspoon " +
            "teaspoons gram grams g kg ml cl l oz lb pinch handful clove cloves slice slices can cans " +
            "piece pieces " +
            // French
            "un une des du de d la le les au aux quelques peu frais fraiche fraiches hache hachee " +
            "haches rape rapee coupe coupee gros grosse petit petite cuillere cuilleres soupe cafe " +
            "pincee gousse gousses tranche tranches boite boites gramme grammes facultatif " +
            // Spanish
            "uno unos unas el los al poco gusto fresco fresca frescos frescas picado picada " +
            "picados rallado rallada cortado cortada grande grandes pequeno pequena cucharada cucharadas " +
            "cucharadita cucharaditas taza tazas pizca diente dientes rebanada rebanadas lata latas " +
            "gramo gramos opcional"
        ).split(' ').toSet()

    /** Whether [text] names [food], a synonym of it or a member of the group it names, as whole words. */
    fun mentions(text: String, food: String, language: AppLanguage): Boolean {
        val phrase = Normalizer.words(food)
        if (phrase.isEmpty()) return false
        val groups = FoodGroups.named(phrase, language)
        // "Noix de coco" is no nut, although it contains the French word for one.
        val words = without(Normalizer.words(text), groups.flatMap { it.harmless }, language)
        return (listOf(phrase) + groups.flatMap { it.members })
            .any { name -> Synonyms.expand(name, language).any { Normalizer.containsPhrase(words, it, language) } }
    }

    /** [words] with every occurrence of the [phrases] blanked out. */
    private fun without(words: List<String>, phrases: List<List<String>>, language: AppLanguage): List<String> {
        val result = words.toMutableList()
        for (phrase in phrases) {
            for (start in 0..result.size - phrase.size) {
                val end = start + phrase.size
                if (Normalizer.samePhrase(result.subList(start, end), phrase, language)) {
                    for (index in start until end) result[index] = ""
                }
            }
        }
        return result
    }

    /**
     * Whether the model's ingredient [item] is covered by [allowed]. Quantities, units and common
     * descriptions are ignored ("2 large eggs" is "eggs"), a more general name is accepted
     * ("tomatoes" for "cherry tomatoes"), and a combination is accepted when every part is
     * ("salt and pepper").
     */
    fun isCovered(item: String, allowed: List<String>, language: AppLanguage): Boolean {
        val words = Normalizer.words(item)
        if (words.isEmpty()) return true
        val known = allowed.map { content(Normalizer.words(it)) }.filter { it.isNotEmpty() }

        fun covered(part: List<String>): Boolean {
            val wanted = content(part)
            return Synonyms.expand(wanted, language).any { name -> known.any { generalises(name, it, language) } }
        }
        if (covered(words)) return true
        val parts = item.split(',', '&', '+', '/')
            .flatMap { splitOnAnd(Normalizer.words(it), language) }
            .filter { it.isNotEmpty() }
        return parts.size > 1 && parts.all(::covered)
    }

    /** [name] equals [full], or is its head noun: the end in English, the start in French and Spanish. */
    private fun generalises(name: List<String>, full: List<String>, language: AppLanguage): Boolean {
        if (name.size > full.size) return false
        val head = if (language == AppLanguage.EN) full.takeLast(name.size) else full.take(name.size)
        return Normalizer.samePhrase(name, head, language)
    }

    /** The words that name the food. Falls back to all words when nothing else is left. */
    private fun content(words: List<String>): List<String> =
        words.filterNot { word -> word.first().isDigit() || word in FILLER }.ifEmpty { words }

    private fun splitOnAnd(words: List<String>, language: AppLanguage): List<List<String>> {
        val and = when (language) {
            AppLanguage.EN -> "and"
            AppLanguage.FR -> "et"
            AppLanguage.ES -> "y"
        }
        val parts = mutableListOf(mutableListOf<String>())
        words.forEach { if (it == and) parts.add(mutableListOf()) else parts.last().add(it) }
        return parts
    }
}
