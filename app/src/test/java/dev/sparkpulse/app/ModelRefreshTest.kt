package dev.sparkpulse.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the model-list refresh cadence: no cache beyond one interval. */
class ModelRefreshTest {
    @Test
    fun dueWhenNeverRead() {
        assertTrue(ModelRefresh.isDue(0L, 1_000L))
    }

    @Test
    fun notDueWithinInterval() {
        assertFalse(ModelRefresh.isDue(10_000L, 10_000L + ModelRefresh.INTERVAL_MILLIS - 1))
    }

    @Test
    fun dueAtAndAfterInterval() {
        assertTrue(ModelRefresh.isDue(10_000L, 10_000L + ModelRefresh.INTERVAL_MILLIS))
        assertTrue(ModelRefresh.isDue(10_000L, 10_000L + ModelRefresh.INTERVAL_MILLIS + 5_000))
    }
}
