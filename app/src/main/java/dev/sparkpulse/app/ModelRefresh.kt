package dev.sparkpulse.app

/**
 * When the model list must be re-read.
 *
 * The reported defect: the app fetched the model list once (on start / host
 * change) and never again, so a model unloaded on the machine kept showing
 * as loaded until the user tapped REFRESH. The shown state must track the
 * router, so the list is re-read on the poll cadence — throttled so a 1 s
 * poll does not hammer the router, and with **no cache beyond this interval**.
 */
object ModelRefresh {
    const val INTERVAL_MILLIS = 3_000L

    /** True when the last read is older than one interval (or never done). */
    fun isDue(lastRefreshAtMillis: Long, nowMillis: Long): Boolean =
        lastRefreshAtMillis <= 0L || nowMillis - lastRefreshAtMillis >= INTERVAL_MILLIS
}
