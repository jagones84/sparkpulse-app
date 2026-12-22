package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** From-scratch markdown parser: blocks and inline spans. */
class MarkdownParserTest {

    @Test
    fun plainTextIsOneParagraph() {
        val blocks = Markdown.parse("ciao mondo")
        assertEquals(1, blocks.size)
        val p = blocks[0] as MdBlock.Paragraph
        assertEquals("ciao mondo", p.spans.joinToString("") { it.text })
    }

    @Test
    fun fencedCodeIsOneCodeBlock() {
        val blocks = Markdown.parse("prima\n```kotlin\nval x = 1\nval y = 2\n```\ndopo")
        assertEquals(3, blocks.size)
        val code = blocks[1] as MdBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1\nval y = 2", code.code)
    }

    @Test
    fun unclosedFenceStillYieldsCode() {
        val blocks = Markdown.parse("```\nval x = 1")
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MdBlock.CodeBlock)
    }

    @Test
    fun headingAndBullets() {
        val blocks = Markdown.parse("# Titolo\n- uno\n- due\n1. primo")
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        val bullets = blocks[1] as MdBlock.Bullets
        assertEquals(3, bullets.items.size)
    }

    @Test
    fun inlineBoldItalicCode() {
        val spans = Markdown.parseInline("a **grassetto** e *corsivo* e `codice` b")
        val bold = spans.first { it.bold }
        assertEquals("grassetto", bold.text)
        assertEquals("corsivo", spans.first { it.italic }.text)
        assertEquals("codice", spans.first { it.code }.text)
    }

    @Test
    fun unclosedMarkersStayLiteral() {
        val spans = Markdown.parseInline("costo **non chiuso")
        assertEquals("costo **non chiuso", spans.joinToString("") { it.text })
        assertTrue(spans.none { it.bold })
    }

    @Test
    fun completionTokensParsed() {
        val json = """{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":42}}"""
        val root = org.json.JSONObject(json)
        assertEquals(10, ChatParser.parseUsage(root))
        assertEquals(42, ChatParser.parseCompletion(root))
    }
}
