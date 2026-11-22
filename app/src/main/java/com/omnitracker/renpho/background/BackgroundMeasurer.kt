package com.omnitracker.renpho.background

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.Metric
import com.omnitracker.renpho.core.presentation.UnitFormatter
import com.omnitracker.renpho.domain.MeasurementRecorder
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.scale.ScaleManager
import com.omnitracker.renpho.domain.scale.ScaleStatus
import com.omnitracker.renpho.domain.scale.awaitReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first

/**
 * Option B - performs one weigh-in while the app is closed.
 *
 * Runs inside the wake-up broadcast (goAsync) instead of a foreground service:
 * Android 12+ does not allow starting a foreground service from a BLE-scan
 * broadcast, but a background broadcast may keep working for up to 60 s.
 */
class BackgroundMeasurer(
    private val context: Context,
    private val scaleManager: ScaleManager,
    private val recorder: MeasurementRecorder,
    private val preferences: UserPreferences,
    private val appScope: CoroutineScope,
) {
    // Two wake-up paths (scan broadcast + companion service) may fire at the same time
    private val running = AtomicBoolean(false)
    val isRunning: Boolean get() = running.get()

    @Volatile
    private var lastFinishedAt = 0L

    /**
     * Starts one background weigh-in unless one is running or just finished.
     * Returns the job, or null if nothing was started.
     */
    fun launch(address: String): Job? {
        if (lastFinishedAt != 0L && SystemClock.elapsedRealtime() - lastFinishedAt < COOLDOWN_MS) return null
        if (!running.compareAndSet(false, true)) return null
        return appScope.launch {
            try {
                measure(address)
            } finally {
                running.set(false)
            }
        }
    }

    private suspend fun measure(address: String) {
        try {
            val settings = preferences.settings.first()
            val unit = settings.weightUnit
            showOngoing(context.getString(R.string.notification_connecting))

            val reading = scaleManager.awaitReading(address, timeoutMs = MEASURE_TIMEOUT_MS) { status ->
                if (status is ScaleStatus.Measuring) showOngoing(UnitFormatter.weight(status.liveWeightKg, unit))
            }
            if (reading == null) {
                Log.d(TAG, "no reading - scale went to sleep or connection failed")
                return
            }
            when (val result = recorder.record(reading, address, settings.pairedScale?.name)) {
                is MeasurementRecorder.Result.Saved -> {
                    val m = result.measurement
                    Log.d(TAG, "saved ${m.weightKg} kg in background")
                    MeasurementNotifications.showResult(
                        context,
                        context.getString(R.string.notification_saved_title, UnitFormatter.weight(m.weightKg, unit)),
                        Metric.BODY_FAT.format(m, unit)?.let { context.getString(R.string.notification_saved_text, it) },
                    )
                }
                is MeasurementRecorder.Result.Duplicate, MeasurementRecorder.Result.NoProfile -> Unit
            }
            delay(1_000) // let the scale receive the acknowledgement
        } finally {
            scaleManager.disconnect()
            NotificationManagerCompat.from(context).cancel(MeasurementNotifications.ONGOING_ID)
            lastFinishedAt = SystemClock.elapsedRealtime()
        }
    }

    private fun showOngoing(text: String) =
        MeasurementNotifications.notifyOngoing(context, text)

    companion object {
        private const val TAG = "BackgroundMeasure"
        /** Must stay well below the 60 s background-broadcast limit. */
        const val MEASURE_TIMEOUT_MS = 45_000L
        /** The scale stays awake a while after a weigh-in; ignore wake-ups meanwhile. */
        private const val COOLDOWN_MS = 30_000L
    }
}
