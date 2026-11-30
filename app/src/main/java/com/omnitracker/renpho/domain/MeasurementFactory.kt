package com.omnitracker.renpho.domain

import com.omnitracker.renpho.domain.model.CalculationModel
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.MeasurementSource
import com.omnitracker.renpho.domain.model.UserProfile
import java.time.Instant
import java.time.Period
import java.time.ZoneId

/** Builds a [Measurement] and computes its body composition for the given profile. */
object MeasurementFactory {

    fun create(
        profile: UserProfile,
        weightKg: Float,
        impedanceOhm: Int?,
        source: MeasurementSource,
        timestamp: Instant = Instant.now(),
        deviceBodyFatPercent: Float? = null,
        model: CalculationModel = CalculationModel.RENPHO,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Measurement {
        val age = ageAt(profile, timestamp, zone)
        val composition = BodyCompositionCalculator.calculate(
            weightKg = weightKg,
            heightCm = profile.heightCm,
            ageYears = age,
            sex = profile.sex,
            impedanceOhm = impedanceOhm,
            deviceBodyFatPercent = deviceBodyFatPercent,
            model = model,
        )
        return Measurement(
            timestamp = timestamp,
            weightKg = weightKg,
            impedanceOhm = impedanceOhm,
            source = source,
            composition = composition,
        )
    }

    /**
     * The same stored measurement with its body composition recalculated by [model], for display
     * only. Imported, manual and impedance-less entries are returned unchanged.
     */
    fun withModel(
        measurement: Measurement,
        profile: UserProfile,
        model: CalculationModel,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Measurement {
        if (model == CalculationModel.RENPHO) return measurement
        if (measurement.source != MeasurementSource.SCALE || measurement.impedanceOhm == null) return measurement
        return create(
            profile = profile,
            weightKg = measurement.weightKg,
            impedanceOhm = measurement.impedanceOhm,
            source = measurement.source,
            timestamp = measurement.timestamp,
            model = model,
            zone = zone,
        ).copy(id = measurement.id)
    }

    fun ageAt(profile: UserProfile, timestamp: Instant, zone: ZoneId = ZoneId.systemDefault()): Int =
        Period.between(profile.birthDate, timestamp.atZone(zone).toLocalDate()).years.coerceAtLeast(0)
}
