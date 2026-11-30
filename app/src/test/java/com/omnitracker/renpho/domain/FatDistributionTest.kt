package com.omnitracker.renpho.domain

import com.omnitracker.renpho.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FatDistributionTest {

    @Test
    fun `female subcutaneous plus visceral share equals total body fat`() {
        val split = BodyCompositionCalculator.fatDistribution(65f, 30f, 35, Sex.FEMALE)
        // female, 35 y: literature share 0.04 + 17 * 0.0015 = 0.0655, x 0.71 calibration
        assertEquals(30f * (1 - 0.0655f * 0.71f), split.subcutaneousPercent, 0.01f)
    }

    @Test
    fun `male subcutaneous fat is linear in body fat like Renpho`() {
        val split = BodyCompositionCalculator.fatDistribution(58.5f, 16.6f, 37, Sex.MALE)
        assertEquals(0.999f + 0.8548f * 16.6f, split.subcutaneousPercent, 0.01f)
    }

    @Test
    fun `male visceral rating follows Renpho fat mass thresholds`() {
        // (fat mass kg -> rating) observed in the Renpho history
        listOf(4.85f to 1, 6.57f to 2, 8.41f to 2, 8.42f to 3, 10.23f to 3, 10.26f to 4, 12.06f to 4,
            12.30f to 5, 14.14f to 5, 14.15f to 6, 16.04f to 6, 16.08f to 7, 17.93f to 7, 17.94f to 8,
            19.75f to 8, 19.78f to 9, 20.24f to 9).forEach { (fatMass, rating) ->
            val split = BodyCompositionCalculator.fatDistribution(100f, fatMass, 37, Sex.MALE)
            assertEquals("fat mass $fatMass", rating, split.visceralRating)
        }
    }

    @Test
    fun `typical adults get plausible visceral ratings`() {
        val fitMan = BodyCompositionCalculator.fatDistribution(80f, 18f, 30, Sex.MALE).visceralRating
        val obeseMan = BodyCompositionCalculator.fatDistribution(115f, 35f, 55, Sex.MALE).visceralRating
        val woman = BodyCompositionCalculator.fatDistribution(65f, 30f, 30, Sex.FEMALE).visceralRating
        assertTrue("fit man $fitMan", fitMan in 3..9)
        assertTrue("obese man $obeseMan", obeseMan >= 15)
        assertTrue("woman $woman", woman in 1..9)
    }

    @Test
    fun `visceral rating increases with age and is clamped`() {
        val young = BodyCompositionCalculator.fatDistribution(90f, 35f, 25, Sex.FEMALE).visceralRating
        val old = BodyCompositionCalculator.fatDistribution(90f, 35f, 65, Sex.FEMALE).visceralRating
        assertTrue(old > young)
        val extreme = BodyCompositionCalculator.fatDistribution(250f, 60f, 90, Sex.MALE).visceralRating
        assertEquals(30, extreme)
    }

    @Test
    fun `calculator fills both values only with impedance`() {
        val withImpedance = BodyCompositionCalculator.calculate(80f, 180f, 35, Sex.MALE, 500)
        assertTrue(withImpedance.visceralFatRating != null && withImpedance.subcutaneousFatPercent != null)
        val without = BodyCompositionCalculator.calculate(80f, 180f, 35, Sex.MALE, null)
        assertNull(without.visceralFatRating)
        assertNull(without.subcutaneousFatPercent)
    }
}
