package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Guard the host/port rule that lets the same host field address the DGX
 * (default 8787) and the Windows agent (`host:8788`).
 */
class StatusRepositoryTest {
    private val repo = StatusRepository()

    @Test
    fun defaultsToTheDgxPortWhenNoPortIsGiven() {
        assertEquals("http://spark-box:8787", repo.baseUrl("spark-box"))
    }

    @Test
    fun keepsAnExplicitPortForTheWindowsAgent() {
        assertEquals("http://win-pc:8788", repo.baseUrl("win-pc:8788"))
    }

    @Test
    fun stripsSchemeAndTrailingSlash() {
        assertEquals("http://spark-box:8787", repo.baseUrl("http://spark-box/"))
        assertEquals("http://spark-box:8787", repo.baseUrl("https://spark-box"))
    }

    @Test
    fun rejectsAnEmptyHost() {
        assertThrows(IllegalArgumentException::class.java) { repo.baseUrl("   ") }
    }
}
