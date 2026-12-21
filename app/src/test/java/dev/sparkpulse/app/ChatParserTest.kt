package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChatParserTest {

    @Test
    fun `reads assistant content and prompt tokens`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":"Ciao!"}}],"usage":{"prompt_tokens":42}}"""
        val result = ChatParser.parseResult(json)
        assertEquals("Ciao!", result.text)
        assertEquals(42, result.promptTokens)
    }

    @Test
    fun `falls back to reasoning content when content is null`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":null,"reasoning_content":"pensiero"}}]}"""
        assertEquals("pensiero", ChatParser.parseResult(json).text)
    }

    @Test
    fun `reads streamed deltas, content first then reasoning`() {
        val c = """{"choices":[{"delta":{"content":"Ciao"}}]}"""
        val r = """{"choices":[{"delta":{"reasoning_content":"pensiero"}}]}"""
        val empty = """{"choices":[{"delta":{"role":"assistant","content":""}}]}"""
        assertEquals("Ciao", ChatParser.parseDelta(c))
        assertEquals("pensiero", ChatParser.parseDelta(r))
        assertEquals("", ChatParser.parseDelta(empty))
    }

    @Test
    fun `surfaces a server error payload`() {
        val json = """{"error":"router unreachable"}"""
        assertThrows(IllegalStateException::class.java) { ChatParser.parseResult(json) }
    }
}
