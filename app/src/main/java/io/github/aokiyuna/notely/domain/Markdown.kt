package io.github.aokiyuna.notely.domain

/** A small, dependency-free Markdown subset rendered natively in Compose. */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Bullet(val text: String) : MarkdownBlock
    data class Numbered(val index: Int, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

object Markdown {
    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val bullet = Regex("^[-*+]\\s+(.*)$")
    private val numbered = Regex("^(\\d+)[.)]\\s+(.*)$")

    fun parse(source: String): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraph = mutableListOf<String>()
        var inCode = false
        val code = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraph.joinToString(" "))
                paragraph.clear()
            }
        }

        for (rawLine in source.lines()) {
            val line = rawLine.trimEnd()
            when {
                line.startsWith("```") -> {
                    if (inCode) {
                        blocks += MarkdownBlock.Code(code.joinToString("\n"))
                        code.clear()
                        inCode = false
                    } else {
                        flushParagraph()
                        inCode = true
                    }
                }
                inCode -> code += line
                line.isBlank() -> flushParagraph()
                line == "---" || line == "***" -> {
                    flushParagraph(); blocks += MarkdownBlock.Divider
                }
                heading.matches(line) -> {
                    flushParagraph()
                    val m = heading.matchEntire(line)!!
                    blocks += MarkdownBlock.Heading(m.groupValues[1].length, m.groupValues[2])
                }
                bullet.matches(line) -> {
                    flushParagraph()
                    blocks += MarkdownBlock.Bullet(bullet.matchEntire(line)!!.groupValues[1])
                }
                numbered.matches(line) -> {
                    flushParagraph()
                    val m = numbered.matchEntire(line)!!
                    blocks += MarkdownBlock.Numbered(m.groupValues[1].toInt(), m.groupValues[2])
                }
                line.startsWith("> ") -> {
                    flushParagraph(); blocks += MarkdownBlock.Quote(line.removePrefix("> "))
                }
                else -> paragraph += line.trim()
            }
        }
        if (inCode) blocks += MarkdownBlock.Code(code.joinToString("\n"))
        flushParagraph()
        return blocks
    }

    /** Strips inline markers for list previews. */
    fun plainPreview(source: String, maxLength: Int = 140): String {
        val text = source
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("[*_`>#-]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (text.length <= maxLength) text else text.take(maxLength).trimEnd() + "…"
    }
}
