package com.mguarinos.fridgetorecipe.ui.licences

/** The small part of Markdown that a notices file needs. Anything else is shown as text. */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Bullet(val text: String) : MarkdownBlock
    data class TableRow(val cells: List<String>, val header: Boolean) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
}

/** A run of text, linked when [url] is set. */
data class MarkdownSpan(val text: String, val url: String? = null)

object Markdown {
    private val heading = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
    private val bullet = Regex("^\\s*[-*+]\\s+(.*)$")
    private val tableDivider = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val comment = Regex("(?s)<!--.*?-->")
    private val link = Regex("\\[([^\\]]*)\\]\\(([^)\\s]+)\\)|<(https?://[^>\\s]+)>|(https?://[^\\s<>()|]+)")

    fun parse(source: String): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraph = StringBuilder()
        var code: StringBuilder? = null

        fun flush() {
            if (paragraph.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraph.toString())
                paragraph.clear()
            }
        }

        // Comments are for maintainers, not readers.
        val lines = source.replace(comment, "").lines()
        lines.forEachIndexed { index, line ->
            val open = code
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> if (open == null) {
                    flush()
                    code = StringBuilder()
                } else {
                    blocks += MarkdownBlock.Code(open.toString().trimEnd('\n'))
                    code = null
                }

                open != null -> open.appendLine(line)

                trimmed.isEmpty() || rule.matches(line) -> flush()

                heading.matches(trimmed) -> {
                    flush()
                    val (marks, text) = heading.find(trimmed)!!.destructured
                    blocks += MarkdownBlock.Heading(marks.length, plain(text))
                }

                trimmed.startsWith("|") -> {
                    flush()
                    if (!tableDivider.matches(trimmed)) {
                        val cells = trimmed.removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
                        val header = lines.getOrNull(index + 1)?.trim()?.let(tableDivider::matches) == true
                        blocks += MarkdownBlock.TableRow(cells, header)
                    }
                }

                bullet.matches(line) -> {
                    flush()
                    blocks += MarkdownBlock.Bullet(bullet.find(line)!!.groupValues[1])
                }

                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(trimmed.removePrefix(">").trim())
                }
            }
        }
        flush()
        code?.let { blocks += MarkdownBlock.Code(it.toString().trimEnd('\n')) }
        return blocks
    }

    /** Splits inline text into plain and linked runs. Only web addresses become links. */
    fun spans(text: String): List<MarkdownSpan> {
        val result = mutableListOf<MarkdownSpan>()
        var from = 0
        for (match in link.findAll(text)) {
            result += MarkdownSpan(plain(text.substring(from, match.range.first)))
            val (label, target, angled, bare) = match.destructured
            from = match.range.last + 1
            when {
                target.isNotEmpty() -> result += MarkdownSpan(plain(label), target.takeIf { it.isWebAddress() })

                angled.isNotEmpty() -> result += MarkdownSpan(angled, angled)

                else -> {
                    // Sentence punctuation after a bare address is not part of it.
                    val url = bare.trimEnd('.', ',', ';', ':', '`', '*')
                    result += MarkdownSpan(url, url)
                    from -= bare.length - url.length
                }
            }
        }
        result += MarkdownSpan(plain(text.substring(from)))
        return result.filter { it.text.isNotEmpty() }
    }

    private fun String.isWebAddress() = startsWith("https://") || startsWith("http://")

    private fun plain(text: String) = text.replace("**", "").replace("__", "").replace("`", "")
}
