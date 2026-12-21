package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChatParserTest {

    @Test
    fun `reads assistant content, reasoning and prompt tokens separately`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":"Ciao!","reasoning_content":"pensiero"}}],"usage":{"prompt_tokens":42}}"""
        val result = ChatParser.parseResult(json)
        assertEquals("Ciao!", result.text)
        assertEquals("pensiero", result.reasoning)
        assertEquals(42, result.promptTokens)
    }

    @Test
    fun `keeps reasoning when content is null`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":null,"reasoning_content":"pensiero"}}]}"""
        val result = ChatParser.parseResult(json)
        assertEquals("", result.text)
        assertEquals("pensiero", result.reasoning)
    }

    @Test
    fun `splits streamed deltas into content and reasoning`() {
        val c = """{"choices":[{"delta":{"content":"Ciao"}}]}"""
        val r = """{"choices":[{"delta":{"reasoning_content":"pensiero"}}]}"""
        val empty = """{"choices":[{"delta":{"role":"assistant","content":""}}]}"""
        assertEquals("Ciao", ChatParser.parseDelta(c).content)
        assertEquals("", ChatParser.parseDelta(c).reasoning)
        assertEquals("pensiero", ChatParser.parseDelta(r).reasoning)
        assertEquals("", ChatParser.parseDelta(empty).content)
    }

    @Test
    fun `surfaces a server error payload`() {
        val json = """{"error":"router unreachable"}"""
        assertThrows(IllegalStateException::class.java) { ChatParser.parseResult(json) }
    }
}
