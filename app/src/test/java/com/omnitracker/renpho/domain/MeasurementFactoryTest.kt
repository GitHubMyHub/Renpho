package com.omnitracker.renpho.domain

import com.omnitracker.renpho.domain.model.CalculationModel
import com.omnitracker.renpho.domain.model.MeasurementSource
import com.omnitracker.renpho.domain.model.Sex
import com.omnitracker.renpho.domain.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MeasurementFactoryTest {

    private val profile = UserProfile("A", Sex.MALE, LocalDate.of(1989, 6, 16), 170f, null)
    private val at = Instant.parse("2026-11-30T07:40:00Z")

    private fun scale(ohm: Int?) = MeasurementFactory.create(
        profile, 58.75f, ohm, MeasurementSource.SCALE, at, zone = ZoneOffset.UTC,
    ).copy(id = 7)

    @Test
    fun `stored measurements use the Renpho model`() {
        assertEquals(16.8f, scale(500).composition.bodyFatPercent!!, 0.1f)
    }

    @Test
    fun `renpho display returns the stored measurement unchanged`() {
        val m = scale(500)
        assertSame(m, MeasurementFactory.withModel(m, profile, CalculationModel.RENPHO, ZoneOffset.UTC))
    }

    @Test
    fun `impedance display recalculates from weight and impedance`() {
        val m = scale(500)
        val shown = MeasurementFactory.withModel(m, profile, CalculationModel.IMPEDANCE, ZoneOffset.UTC)
        val expected = BodyCompositionCalculator.calculate(58.75f, 170f, 37, Sex.MALE, 500, model = CalculationModel.IMPEDANCE)
        assertEquals(expected, shown.composition)
        assertNotEquals(m.composition, shown.composition)
        assertEquals(m.id, shown.id)
        assertEquals(m.timestamp, shown.timestamp)
    }

    @Test
    fun `entries without impedance are not recalculated`() {
        val manual = MeasurementFactory.create(profile, 58f, null, MeasurementSource.MANUAL, at, zone = ZoneOffset.UTC)
        assertSame(manual, MeasurementFactory.withModel(manual, profile, CalculationModel.IMPEDANCE, ZoneOffset.UTC))
    }
}
