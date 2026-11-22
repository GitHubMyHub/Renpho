package com.omnitracker.renpho.domain.scale

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Connects to [address] and suspends until the scale delivers one final reading.
 * Returns null if the connection fails, the scale disconnects first, or [timeoutMs] passes.
 * Used by both the in-app auto-measure and the background service.
 */
suspend fun ScaleManager.awaitReading(
    address: String,
    timeoutMs: Long = 60_000,
    onStatus: (ScaleStatus) -> Unit = {},
): ScaleReading? {
    connect(address)
    return withTimeoutOrNull(timeoutMs) {
        merge(
            readings.map<ScaleReading, ScaleReading?> { it },
            status.mapNotNull { s ->
                onStatus(s)
                when (s) {
                    ScaleStatus.Disconnected, is ScaleStatus.Failed, ScaleStatus.Idle -> NO_READING
                    else -> null
                }
            },
        ).first()
    }?.takeIf { it !== NO_READING }
}

/** Sentinel for "session ended without a reading". */
private val NO_READING = ScaleReading(weightKg = -1f)
