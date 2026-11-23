package com.omnitracker.renpho.data.importdata

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale

/** One row of the Renpho app's CSV export. Null = "--" (not measured). */
data class RenphoCsvRow(
    val timestamp: Instant,
    val weightKg: Float,
    val bmi: Float?,
    val bodyFatPercent: Float?,
    val fatFreeMassKg: Float?,
    val subcutaneousFatPercent: Float?,
    val visceralFatRating: Int?,
    val waterPercent: Float?,
    val skeletalMusclePercent: Float?,
    val muscleMassKg: Float?,
    val boneMassKg: Float?,
    val proteinPercent: Float?,
    val bmrKcal: Int?,
    val metabolicAge: Int?,
)

data class RenphoCsvResult(
    val rows: List<RenphoCsvRow>,
    /** Lines that could not be parsed (bad date, missing weight, ...). */
    val skippedLines: Int,
)

/**
 * Parses the CSV produced by the Renpho app ("Datenhistorie → Auswählen → Teilen").
 *
 * Fixed column order (header text is localised):
 * date, weight(kg), BMI, body fat(%), fat-free weight(kg), subcutaneous fat(%), visceral fat,
 * body water(%), skeletal muscle(%), muscle mass(kg), bone mass(kg), protein(%), BMR(kcal),
 * metabolic age, remarks. Missing values are "--".
 */
class RenphoCsvParser(private val zone: ZoneId = ZoneId.systemDefault()) {

    fun parse(text: String): RenphoCsvResult {
        val lines = text.removePrefix("﻿").lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) throw IllegalArgumentException("empty file")
        val header = splitCsvLine(lines.first())
        require(header.size >= MIN_COLUMNS && isWeightColumn(header[1])) { "not a Renpho export" }

        var skipped = 0
        val rows = lines.drop(1).mapNotNull { line ->
            parseRow(splitCsvLine(line)).also { if (it == null) skipped++ }
        }
        return RenphoCsvResult(rows.sortedBy { it.timestamp }, skipped)
    }

    private fun parseRow(c: List<String>): RenphoCsvRow? {
        if (c.size < MIN_COLUMNS) return null
        val timestamp = parseDate(c[0]) ?: return null
        val weight = c[1].num()?.takeIf { it in 2f..400f } ?: return null
        return RenphoCsvRow(
            timestamp = timestamp,
            weightKg = weight,
            bmi = c[2].num(),
            bodyFatPercent = c[3].num(),
            fatFreeMassKg = c[4].num(),
            subcutaneousFatPercent = c[5].num(),
            visceralFatRating = c[6].num()?.toInt(),
            waterPercent = c[7].num(),
            skeletalMusclePercent = c[8].num(),
            muscleMassKg = c[9].num(),
            boneMassKg = c[10].num(),
            proteinPercent = c[11].num(),
            bmrKcal = c[12].num()?.toInt(),
            metabolicAge = c[13].num()?.toInt(),
        )
    }

    internal fun parseDate(raw: String): Instant? {
        val text = raw.trim().replace(Regex("\\s+"), " ")
        for (formatter in DATE_FORMATS) {
            try {
                return LocalDateTime.parse(text, formatter).atZone(zone).toInstant()
            } catch (_: DateTimeParseException) {
                // try next format
            }
        }
        return null
    }

    private fun String.num(): Float? = trim().takeUnless { it.isEmpty() || it == "--" }
        ?.replace(',', '.')?.toFloatOrNull()

    private fun isWeightColumn(header: String) = header.contains("kg", ignoreCase = true) ||
        header.contains("lb", ignoreCase = true)

    companion object {
        private const val MIN_COLUMNS = 14

        private fun pattern(p: String, locale: Locale): DateTimeFormatter =
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(p).toFormatter(locale)

        /** German export ("23. November 2026 08:37:02") plus common fall-backs. */
        private val DATE_FORMATS = listOf(
            pattern("d. MMMM yyyy HH:mm:ss", Locale.GERMAN),
            pattern("d. MMM yyyy HH:mm:ss", Locale.GERMAN),
            pattern("MMMM d, yyyy HH:mm:ss", Locale.ENGLISH),
            pattern("MMM d, yyyy HH:mm:ss", Locale.ENGLISH),
            pattern("d MMMM yyyy HH:mm:ss", Locale.ENGLISH),
            pattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT),
            pattern("yyyy/MM/dd HH:mm:ss", Locale.ROOT),
            pattern("yyyy.MM.dd HH:mm:ss", Locale.ROOT),
            pattern("dd.MM.yyyy HH:mm:ss", Locale.ROOT),
            pattern("MM/dd/yyyy HH:mm:ss", Locale.ROOT),
        )

        /** Splits one CSV line, honouring double-quoted fields with commas and "" escapes. */
        internal fun splitCsvLine(line: String): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            var quoted = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                    ch == '"' -> quoted = !quoted
                    ch == ',' && !quoted -> { out += cur.toString(); cur.clear() }
                    else -> cur.append(ch)
                }
                i++
            }
            out += cur.toString()
            return out
        }
    }
}
