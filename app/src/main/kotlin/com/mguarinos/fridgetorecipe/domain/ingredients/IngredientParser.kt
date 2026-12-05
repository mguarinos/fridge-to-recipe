package com.mguarinos.fridgetorecipe.domain.ingredients

/** Public signature is used by the UI. */
object IngredientParser {
    const val MAX_CHIPS = 30
    const val MAX_LENGTH = 40

    private val SEPARATORS = charArrayOf(',', ';', '\n', ' ', ' ', '，', '；')
    private const val REMOVED = "\"`{}[]<>\\«»“”„‟‹›＂"
    private const val EDGE_QUOTES = "'‘’‚‛"
    private val SPACES = Regex(" {2,}")

    /** Splits free text into clean chips. */
    fun parse(text: String): List<String> = merge(emptyList(), listOf(text))

    /**
     * Adds [added] to [existing], applying splitting, cleaning, deduplication (ignoring case and
     * accents) and limits. The first spelling of a duplicate wins.
     */
    fun merge(existing: List<String>, added: List<String>): List<String> = (existing + added)
        .flatMap { it.split(*SEPARATORS) }
        .map { clean(it) }
        .filter { chip -> chip.any { it.isLetterOrDigit() || it.isSurrogate() } }
        .distinctBy { Normalizer.fold(it) }
        .take(MAX_CHIPS)

    /**
     * Makes one piece of text safe to show and to put in a prompt: removes control and invisible
     * characters, quotes, brackets and braces, collapses whitespace and truncates to [maxLength].
     * Apostrophes inside words are kept ("huile d'olive").
     */
    internal fun clean(text: String, maxLength: Int = MAX_LENGTH): String {
        val kept = StringBuilder(text.length)
        for (char in text) {
            when {
                char.isWhitespace() || char.isISOControl() -> kept.append(' ')
                char.category == CharCategory.FORMAT -> Unit
                char in REMOVED -> Unit
                else -> kept.append(char)
            }
        }
        val collapsed = trimEdges(kept.toString().replace(SPACES, " "))
        return trimEdges(truncate(collapsed, maxLength))
    }

    private fun trimEdges(text: String): String = text.trim { it == ' ' || it in EDGE_QUOTES }

    private fun truncate(text: String, maxLength: Int): String {
        if (text.length <= maxLength) return text
        val end = if (text[maxLength - 1].isHighSurrogate()) maxLength - 1 else maxLength
        return text.substring(0, end)
    }
}
