package dev.sparkpulse.app

/**
 * Minimal markdown support for chat answers, written from scratch for
 * SparkPulse: block parsing (headings, fenced code, bullet/numbered lists,
 * quotes, paragraphs) plus inline spans (bold, italic, inline code).
 * Pure Kotlin with no Android dependencies so it is unit-testable.
 * Anything unrecognised degrades to plain paragraph text — never throws.
 */

data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false
)

sealed interface MdBlock {
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class CodeBlock(val code: String, val language: String = "") : MdBlock
    data class Bullets(val items: List<List<MdSpan>>, val ordered: Boolean = false) : MdBlock
    data class Quote(val spans: List<MdSpan>) : MdBlock
}

object Markdown {
    fun parse(text: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val lines = text.replace("\r\n", "\n").split("\n")
        var i = 0
        val paragraph = mutableListOf<String>()
        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MdBlock.Paragraph(parseInline(paragraph.joinToString(" ")))
                paragraph.clear()
            }
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushParagraph()
                    val lang = trimmed.removePrefix("```").trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (code.isNotEmpty()) code.append("\n")
                        code.append(lines[i])
                        i++
                    }
                    blocks += MdBlock.CodeBlock(code.toString(), lang)
                }
                trimmed.isBlank() -> flushParagraph()
                trimmed.startsWith("#") -> {
                    val level = trimmed.takeWhile { it == '#' }.length
                    if (level in 1..6 && trimmed.length > level && trimmed[level] == ' ') {
                        flushParagraph()
                        blocks += MdBlock.Heading(level, parseInline(trimmed.drop(level + 1)))
                    } else {
                        paragraph += line
                    }
                }
                isBullet(line) || isNumbered(line) -> {
                    flushParagraph()
                    val ordered = isNumbered(line)
                    val items = mutableListOf<List<MdSpan>>()
                    while (i < lines.size && (isBullet(lines[i]) || isNumbered(lines[i]))) {
                        items += parseInline(bulletText(lines[i]))
                        i++
                    }
                    blocks += MdBlock.Bullets(items, ordered)
                    continue
                }
                trimmed.startsWith("> ") || trimmed == ">" -> {
                    flushParagraph()
                    blocks += MdBlock.Quote(parseInline(trimmed.removePrefix(">").trim()))
                }
                else -> paragraph += line
            }
            i++
        }
        flushParagraph()
        return blocks
    }

    private fun isBullet(line: String): Boolean {
        val t = line.trimStart()
        return (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ")) && t.length > 2
    }

    private fun isNumbered(line: String): Boolean {
        val t = line.trimStart()
        val dot = t.indexOf(". ")
        if (dot <= 0) return false
        return t.substring(0, dot).all { it.isDigit() }
    }

    private fun bulletText(line: String): String {
        val t = line.trimStart()
        return when {
            t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") -> t.drop(2)
            else -> t.substring(t.indexOf(". ") + 2)
        }
    }

    /**
     * Inline spans: `code`, **bold**, __bold__, *italic*, _italic_.
     * Unclosed markers stay literal text.
     */
    fun parseInline(text: String): List<MdSpan> {
        val spans = mutableListOf<MdSpan>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                spans += MdSpan(plain.toString())
                plain.clear()
            }
        }
        var i = 0
        while (i < text.length) {
            val rest = text.substring(i)
            when {
                rest.startsWith("`") -> {
                    val end = rest.indexOf('`', 1)
                    if (end > 1) {
                        flush()
                        spans += MdSpan(rest.substring(1, end), code = true)
                        i += end + 1
                    } else {
                        plain.append(text[i]); i++
                    }
                }
                rest.startsWith("**") || rest.startsWith("__") -> {
                    val marker = rest.substring(0, 2)
                    val end = rest.indexOf(marker, 2)
                    if (end > 2) {
                        flush()
                        spans += MdSpan(rest.substring(2, end), bold = true)
                        i += end + 2
                    } else {
                        plain.append(text[i]); i++
                    }
                }
                rest.startsWith("*") || rest.startsWith("_") -> {
                    val marker = rest[0]
                    val end = rest.indexOf(marker, 1)
                    if (end > 1) {
                        flush()
                        spans += MdSpan(rest.substring(1, end), italic = true)
                        i += end + 1
                    } else {
                        plain.append(text[i]); i++
                    }
                }
                else -> {
                    plain.append(text[i]); i++
                }
            }
        }
        flush()
        return spans
    }
}
