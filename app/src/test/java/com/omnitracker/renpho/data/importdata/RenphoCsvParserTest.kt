package com.omnitracker.renpho.data.importdata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class RenphoCsvParserTest {

    private val parser = RenphoCsvParser(ZoneOffset.UTC)

    private val header = "﻿Messdatum,Gewicht(kg),BMI,Körperfett(%),Fettfreies Körpergewicht(kg)," +
        "Subkutanes Fett(%),Viszeralfett,Körperwasser(%),Skelettmuskel(%),Muskelmasse(kg),Knochenmasse(kg)," +
        "Protein(%),Grundumsatz(kcal),Stoffwechselalter,Bemerkungen"

    @Test
    fun `parses a full German row`() {
        val csv = """
            $header
            "23. November 2026 08:37:02",58.6,20.3,16.7,48.8,15.3,3.0,60.1,53.8,46.4,2.44,19.0,1424.0,33.0,--
        """.trimIndent()
        val row = parser.parse(csv).rows.single()
        assertEquals(LocalDateTime.of(2026, 11, 23, 8, 37, 2).toInstant(ZoneOffset.UTC), row.timestamp)
        assertEquals(58.6f, row.weightKg)
        assertEquals(20.3f, row.bmi)
        assertEquals(16.7f, row.bodyFatPercent)
        assertEquals(48.8f, row.fatFreeMassKg)
        assertEquals(15.3f, row.subcutaneousFatPercent)
        assertEquals(3, row.visceralFatRating)
        assertEquals(60.1f, row.waterPercent)
        assertEquals(53.8f, row.skeletalMusclePercent)
        assertEquals(46.4f, row.muscleMassKg)
        assertEquals(2.44f, row.boneMassKg)
        assertEquals(19.0f, row.proteinPercent)
        assertEquals(1424, row.bmrKcal)
        assertEquals(33, row.metabolicAge)
    }

    @Test
    fun `weight-only rows keep missing values as null`() {
        val csv = "$header\n\"8. April 2024 21:38:05\",61.75,21.4,--,--,--,--,--,--,--,--,--,--,--,--"
        val row = parser.parse(csv).rows.single()
        assertEquals(61.75f, row.weightKg)
        assertEquals(21.4f, row.bmi)
        assertNull(row.bodyFatPercent)
        assertNull(row.visceralFatRating)
        assertNull(row.bmrKcal)
    }

    @Test
    fun `rows are sorted oldest first and bad lines are counted`() {
        val csv = """
            $header
            "22. November 2026 09:39:16",58.65,20.3,16.7,48.8,15.3,3.0,60.1,53.8,46.4,2.44,19.1,1425.0,33.0,--
            "not a date",58.65,20.3,16.7,48.8,15.3,3.0,60.1,53.8,46.4,2.44,19.1,1425.0,33.0,--
            "1. März 2025 07:05:00",60.0,20.8,--,--,--,--,--,--,--,--,--,--,--,--
        """.trimIndent()
        val result = parser.parse(csv)
        assertEquals(2, result.rows.size)
        assertEquals(1, result.skippedLines)
        assertEquals(60.0f, result.rows.first().weightKg)
    }

    @Test
    fun `remarks with commas inside quotes do not shift columns`() {
        val csv = "$header\n\"1. Mai 2025 07:00:00\",60.0,20.8,--,--,--,--,--,--,--,--,--,--,--,\"after run, tired\""
        assertEquals(60.0f, parser.parse(csv).rows.single().weightKg)
    }

    @Test
    fun `English date format is accepted`() {
        assertEquals(
            LocalDateTime.of(2026, 11, 23, 8, 37, 2).toInstant(ZoneOffset.UTC),
            parser.parseDate("November 23, 2026 08:37:02"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `other CSV files are rejected`() {
        parser.parse("name,email\nfoo,bar")
    }

    /** Runs only on a machine that has a real export in the sample folder (not committed data). */
    @Test
    fun `real export in sample folder parses completely`() {
        val file = java.io.File("src/main/java/sample").listFiles { f -> f.name.endsWith("-data.csv") }?.firstOrNull()
        org.junit.Assume.assumeTrue("no sample export present", file != null)
        val dataLines = file!!.readLines().drop(1).count { it.isNotBlank() }
        val result = RenphoCsvParser().parse(file.readText())
        assertEquals(0, result.skippedLines)
        assertEquals(dataLines, result.rows.size)
        println("parsed ${result.rows.size} rows, ${result.rows.count { it.bodyFatPercent != null }} with body composition, " +
            "${result.rows.first().timestamp} .. ${result.rows.last().timestamp}")
    }
}
