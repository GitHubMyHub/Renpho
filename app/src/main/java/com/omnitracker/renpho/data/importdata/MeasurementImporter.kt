package com.omnitracker.renpho.data.importdata

import com.omnitracker.renpho.domain.MeasurementDataSource
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.model.BodyComposition
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.MeasurementSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Imports a Renpho CSV export, keeping Renpho's values exactly as exported. */
class MeasurementImporter(
    private val measurements: MeasurementDataSource,
    private val preferences: UserPreferences,
    private val parser: RenphoCsvParser = RenphoCsvParser(),
) {
    data class Preview(
        val rows: List<RenphoCsvRow>,
        val withBodyComposition: Int,
        val from: Instant,
        val to: Instant,
        val skippedLines: Int,
        val existingCount: Int,
    )

    /** Throws [IllegalArgumentException] if the file is not a Renpho export. */
    suspend fun preview(file: File): Preview = withContext(Dispatchers.IO) {
        val result = parser.parse(file.readText())
        require(result.rows.isNotEmpty()) { "no measurements in file" }
        Preview(
            rows = result.rows,
            withBodyComposition = result.rows.count { it.bodyFatPercent != null },
            from = result.rows.first().timestamp,
            to = result.rows.last().timestamp,
            skippedLines = result.skippedLines,
            existingCount = measurements.observeAll().first().size,
        )
    }

    /**
     * @param replace delete every existing measurement first
     * @return number of imported measurements (duplicates are skipped when merging)
     */
    suspend fun import(rows: List<RenphoCsvRow>, replace: Boolean): Int {
        if (replace) measurements.deleteAll()
        val existing = if (replace) emptyList() else measurements.observeAll().first()
        val heightM = preferences.profile.first()?.heightCm?.div(100f)

        val toInsert = rows
            .filterNot { row -> existing.any { it.isSameAs(row) } }
            .map { it.toMeasurement(heightM) }
        measurements.insertAll(toInsert)
        return toInsert.size
    }

    private fun Measurement.isSameAs(row: RenphoCsvRow) =
        Duration.between(timestamp, row.timestamp).abs() < Duration.ofMinutes(2) &&
            abs(weightKg - row.weightKg) < 0.11f

    private fun RenphoCsvRow.toMeasurement(heightM: Float?) = Measurement(
        timestamp = timestamp,
        weightKg = weightKg,
        impedanceOhm = null,
        source = MeasurementSource.IMPORTED,
        composition = BodyComposition(
            bmi = bmi ?: heightM?.let { weightKg / (it * it) } ?: 0f,
            bodyFatPercent = bodyFatPercent,
            visceralFatRating = visceralFatRating,
            subcutaneousFatPercent = subcutaneousFatPercent,
            fatFreeMassKg = fatFreeMassKg,
            waterPercent = waterPercent,
            muscleMassKg = muscleMassKg,
            skeletalMusclePercent = skeletalMusclePercent,
            boneMassKg = boneMassKg,
            proteinPercent = proteinPercent,
            bmrKcal = bmrKcal,
            metabolicAge = metabolicAge,
        ),
    )
}
