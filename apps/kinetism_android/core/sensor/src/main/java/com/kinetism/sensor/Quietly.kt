package com.kinetism.sensor

import kotlinx.coroutines.CancellationException

/** Best-effort radio/service housekeeping: runs [block] and ignores its failure. Cancellation still propagates. */
internal inline fun quietly(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Best effort: the caller does not depend on the outcome.
    }
}
