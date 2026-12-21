package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChatParserTest {

    @Test
    fun `reads assistant content from an OpenAI-shaped reply`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":"Ciao!"}}]}"""
        assertEquals("Ciao!", ChatParser.parseReply(json))
    }

    @Test
    fun `falls back to reasoning content when content is null`() {
        val json = """{"choices":[{"message":{"role":"assistant","content":null,"reasoning_content":"pensiero"}}]}"""
        assertEquals("pensiero", ChatParser.parseReply(json))
    }

    @Test
    fun `surfaces a server error payload`() {
        val json = """{"error":"router unreachable"}"""
        assertThrows(IllegalStateException::class.java) { ChatParser.parseReply(json) }
    }
}
