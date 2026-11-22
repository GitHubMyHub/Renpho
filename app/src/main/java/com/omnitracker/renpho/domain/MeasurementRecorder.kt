package com.omnitracker.renpho.domain

import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.MeasurementSource
import com.omnitracker.renpho.domain.model.PairedScale
import com.omnitracker.renpho.domain.scale.ScaleReading
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/**
 * Turns a scale reading into a saved measurement. Shared by the weigh-in screen,
 * in-app auto-measure and the background service.
 */
class MeasurementRecorder(
    private val measurements: MeasurementDataSource,
    private val preferences: UserPreferences,
    private val clock: () -> Instant = Instant::now,
) {
    sealed interface Result {
        data class Saved(val measurement: Measurement) : Result
        /** Same step-on already recorded (e.g. scale reconnected while still awake). */
        data class Duplicate(val measurement: Measurement) : Result
        data object NoProfile : Result
    }

    suspend fun record(reading: ScaleReading, scaleAddress: String?, scaleName: String?): Result {
        val profile = preferences.profile.first() ?: return Result.NoProfile
        val now = clock()

        measurements.observeAll().first().firstOrNull()?.let { last ->
            val recent = Duration.between(last.timestamp, now) < DUPLICATE_WINDOW
            if (recent && last.source == MeasurementSource.SCALE && abs(last.weightKg - reading.weightKg) < 0.3f) {
                return Result.Duplicate(last)
            }
        }

        val measurement = MeasurementFactory.create(
            profile = profile,
            weightKg = reading.weightKg,
            impedanceOhm = reading.impedanceOhm,
            source = MeasurementSource.SCALE,
            timestamp = now,
            deviceBodyFatPercent = reading.deviceBodyFatPercent,
        )
        val id = measurements.insert(measurement)

        // Remember the scale so future measurements connect automatically
        if (scaleAddress != null && preferences.settings.first().pairedScale?.address != scaleAddress) {
            preferences.setPairedScale(PairedScale(scaleAddress, scaleName ?: scaleAddress))
        }
        return Result.Saved(measurement.copy(id = id))
    }

    companion object {
        /**
         * A scale that is still awake may reconnect and resend the same step-on within
         * ~15 s. Keep the window short so real back-to-back weigh-ins are not dropped.
         */
        val DUPLICATE_WINDOW: Duration = Duration.ofSeconds(45)
    }
}
