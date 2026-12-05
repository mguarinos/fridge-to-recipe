package com.mguarinos.fridgetorecipe.domain.parser

import com.mguarinos.fridgetorecipe.domain.model.Recipe
import kotlin.math.ceil
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads recipes from model output. Accepts the requested envelope, a bare array or single recipe
 * objects, surrounded by any prose or code fences. Unknown keys are ignored, wrong types are
 * converted where the meaning is clear, and sizes are clamped. Broken or cut-off JSON is not
 * repaired, apart from trailing commas, but complete recipe objects inside it are recovered.
 */
object RecipeParser {
    const val MAX_RECIPES = 10
    const val MAX_ITEMS = 40
    const val MAX_STEPS = 30
    const val MAX_TITLE_LENGTH = 120
    const val MAX_ITEM_LENGTH = 80
    const val MAX_STEP_LENGTH = 600
    private const val MAX_INPUT_LENGTH = 100_000
    private const val MAX_NESTING = 64
    private const val MAX_DEPTH = 6

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json { allowTrailingComma = true }

    private const val NUMBER = """(\d{1,6}(?:[.,]\d+)?)"""
    private const val MINUTE_UNIT = """(?:m|mn|min|mins|minute|minutes|minuto|minutos)"""
    private const val HOUR_UNIT = """(?:h|hr|hrs|hour|hours|heure|heures|hora|horas)"""
    private const val ABOUT = """(?:about|around|approx\.?|environ|aprox\.?|unos|~)?"""

    /** "20", "20 min", "about 20 minutes" and ranges such as "20-30", where the upper end counts. */
    private val MINUTES = Regex(
        """\s*$ABOUT\s*(?:$NUMBER\s*(?:-|–|to|à|a)\s*)?$NUMBER\s*$MINUTE_UNIT?\.?\s*""",
        RegexOption.IGNORE_CASE
    )

    /** "1 hour", "1.5 h", "1 h 30 min". */
    private val HOURS = Regex(
        """\s*$ABOUT\s*$NUMBER\s*$HOUR_UNIT\.?\s*(?:(?:and|et|y)?\s*(\d{1,2})\s*$MINUTE_UNIT?\.?)?\s*""",
        RegexOption.IGNORE_CASE
    )
    private val STEP_NUMBER = Regex("""^\d{1,2}[.)]\s+""")
    private val SPACES = Regex("""\s+""")

    /**
     * Ingredient lists as some models write them when asked for amounts: pairs directly inside the
     * array, or one-entry objects, often with unquoted amounts.
     */
    private val AMOUNT_LIST = Regex("\"(used|missing)\"\\s*:\\s*\\[([^\\[\\]]*)\\]")
    private val AMOUNT_OBJECT = Regex("\\{\\s*\"([^\"\\{\\}]+)\"\\s*:\\s*\"?([^\"\\{\\}]*?)\"?\\s*\\}")
    private val AMOUNT_PAIR = Regex("\"([^\"]+)\"\\s*:\\s*\"?([^\",]*[^\",\\s])\"?")

    /** Rewrites those shapes as the plain strings that were asked for: "500 g rice". */
    private fun repairAmounts(text: String): String = AMOUNT_LIST.replace(text) { list ->
        fun entry(match: MatchResult): String {
            val (name, amount) = match.destructured
            // Some answers slip the cooking time into the list.
            return when (name) {
                "minutes" -> "\"\""
                "name", "item", "ingredient" -> "\"${amount.trim()}\""
                else -> "\"${amount.trim()} ${name.trim()}\""
            }
        }
        val objects = AMOUNT_OBJECT.replace(list.groupValues[2], ::entry)
        // Larger objects are valid JSON of their own: only pairs lying directly in the list are rewritten.
        if ('{' in objects) {
            list.value
        } else {
            "\"${list.groupValues[1]}\":[${AMOUNT_PAIR.replace(objects, ::entry)}]"
        }
    }

    /** Null when the text holds no readable recipe. */
    fun parse(text: String): List<Recipe>? {
        // Repaired first: the JSON reader accepts some unquoted amounts and would lose their names.
        val input = repairAmounts(text.take(MAX_INPUT_LENGTH))
        val recipes = scan(input).ifEmpty { salvage(input) }
        return recipes.take(MAX_RECIPES).ifEmpty { null }
    }

    private fun scan(input: String): List<Recipe> {
        val recipes = mutableListOf<Recipe>()
        var index = 0
        while (index < input.length && recipes.size < MAX_RECIPES) {
            if (input[index] != '{' && input[index] != '[') {
                index++
                continue
            }
            val end = closingIndex(input, index)
            val element = end?.let { decode(input.substring(index, it + 1)) }
            if (element != null) {
                recipes += recipesIn(element)
                index = end + 1
            } else if (looksLikeJson(input, index)) {
                // Broken or truncated JSON: do not pick fragments out of it.
                index = end?.plus(1) ?: input.length
            } else {
                // A stray bracket in prose.
                index++
            }
        }
        return recipes
    }

    /** Whole recipes (a title and steps) inside an answer that is broken as a whole. */
    private fun salvage(input: String): List<Recipe> {
        val found = mutableListOf<Recipe>()
        var index = input.indexOf('{')
        while (index >= 0 && found.size < MAX_RECIPES) {
            val end = closingIndex(input, index)
            val element = end?.let { decode(input.substring(index, it + 1)) } as? JsonObject
            val recipe = element?.takeIf { "title" in it && "steps" in it }?.let(::recipe)
            if (recipe != null && recipe.steps.isNotEmpty()) {
                found += recipe
                index = input.indexOf('{', end + 1)
            } else {
                index = input.indexOf('{', index + 1)
            }
        }
        return found
    }

    /** Index of the bracket closing the one at [start], ignoring brackets inside strings. */
    private fun closingIndex(text: String, start: Int): Int? {
        val expected = ArrayDeque<Char>()
        var inString = false
        var index = start
        while (index < text.length) {
            val char = text[index]
            if (inString) {
                if (char == '\\') {
                    index++
                } else if (char == '"') {
                    inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> expected.addLast('}')
                    '[' -> expected.addLast(']')
                    '}', ']' -> {
                        if (expected.removeLastOrNull() != char) return null
                        if (expected.isEmpty()) return index
                    }
                }
                if (expected.size > MAX_NESTING) return null
            }
            index++
        }
        return null
    }

    private fun looksLikeJson(text: String, start: Int): Boolean {
        var index = start + 1
        while (index < text.length && text[index].isWhitespace()) index++
        return index < text.length && text[index] in "\"{["
    }

    private fun decode(candidate: String): JsonElement? = try {
        json.parseToJsonElement(candidate)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun recipesIn(element: JsonElement): List<Recipe> = when (element) {
        is JsonArray -> element.filterIsInstance<JsonObject>().flatMap(::recipesIn)
        is JsonObject -> when (val nested = element["recipes"]) {
            null -> listOfNotNull(recipe(element["recipe"] as? JsonObject ?: element))
            is JsonArray -> nested.filterIsInstance<JsonObject>().mapNotNull(::recipe)
            is JsonObject -> listOfNotNull(recipe(nested))
            else -> emptyList()
        }
        else -> emptyList()
    }

    /** Null for objects that are not recipes, including an echo of the empty template. */
    private fun recipe(source: JsonObject): Recipe? {
        val recipe = Recipe(
            title = clip(strings(source["title"]).joinToString(" "), MAX_TITLE_LENGTH),
            used = items(source["used"]),
            missing = items(source["missing"]),
            steps = steps(source["steps"]),
            minutes = minutes(source["minutes"])
        )
        val empty = recipe.title.isEmpty() && recipe.steps.isEmpty() && recipe.used.isEmpty()
        return recipe.takeUnless { empty }
    }

    private fun items(element: JsonElement?): List<String> = strings(element)
        .map { clip(it, MAX_ITEM_LENGTH) }
        .filter { it.isNotEmpty() && !it.equals("none", ignoreCase = true) }
        .take(MAX_ITEMS)

    private fun steps(element: JsonElement?): List<String> = strings(element, skipNumbers = true)
        .flatMap { it.split('\n') }
        .map { clip(it.trim().replace(STEP_NUMBER, ""), MAX_STEP_LENGTH) }
        .filter { it.isNotEmpty() }
        .take(MAX_STEPS)

    /**
     * All text in [element]: a string, a list, or objects such as {"name": "egg"}.
     * [skipNumbers] drops numeric fields of objects, such as a step number.
     */
    private fun strings(element: JsonElement?, skipNumbers: Boolean = false, depth: Int = 0): List<String> {
        if (depth > MAX_DEPTH) return emptyList()
        return when (element) {
            null, JsonNull -> emptyList()
            is JsonPrimitive -> listOf(element.content)
            is JsonArray -> element.flatMap { strings(it, skipNumbers, depth + 1) }
            is JsonObject -> {
                val parts = element.values
                    .filterNot { skipNumbers && it is JsonPrimitive && it.content.toDoubleOrNull() != null }
                    .flatMap { strings(it, skipNumbers, depth + 1) }
                if (parts.isEmpty()) emptyList() else listOf(parts.joinToString(" "))
            }
        }
    }

    /**
     * Zero (which the validator rejects) unless the value is clearly a duration, so that
     * "1 hour" is never read as one minute. Fractions round up.
     */
    private fun minutes(element: JsonElement?): Int {
        val primitive = element as? JsonPrimitive ?: return 0
        val number = if (primitive.isString) duration(primitive.content) else primitive.content.toDoubleOrNull()
        return if (number == null || !number.isFinite() || number <= 0) 0 else ceil(number).toInt()
    }

    private fun duration(text: String): Double? {
        fun value(group: String) = group.replace(',', '.').toDoubleOrNull()
        MINUTES.matchEntire(text)?.let { return value(it.groupValues[2]) }
        val match = HOURS.matchEntire(text) ?: return null
        val hours = value(match.groupValues[1]) ?: return null
        return hours * 60 + (value(match.groupValues[2]) ?: 0.0)
    }

    private fun clip(text: String, maxLength: Int): String {
        val clean = text.replace(SPACES, " ").filterNot { it.isISOControl() }.trim()
        if (clean.length <= maxLength) return clean
        val end = if (clean[maxLength - 1].isHighSurrogate()) maxLength - 1 else maxLength
        return clean.substring(0, end).trimEnd()
    }
}
