package com.omnitracker.renpho.domain

import com.omnitracker.renpho.domain.model.AppSettings
import com.omnitracker.renpho.domain.model.CalculationModel
import com.omnitracker.renpho.domain.model.HeightUnit
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.PairedScale
import com.omnitracker.renpho.domain.model.Sex
import com.omnitracker.renpho.domain.model.UserProfile
import com.omnitracker.renpho.domain.model.WeightUnit
import com.omnitracker.renpho.domain.scale.ScaleReading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MeasurementRecorderTest {

    private class FakeMeasurements : MeasurementDataSource {
        val items = MutableStateFlow<List<Measurement>>(emptyList())
        override fun observeAll(): Flow<List<Measurement>> = items.map { it.sortedByDescending { m -> m.timestamp } }
        override fun observe(id: Long): Flow<Measurement?> = items.map { l -> l.firstOrNull { it.id == id } }
        override suspend fun insert(measurement: Measurement): Long {
            val id = items.value.size + 1L
            items.value = items.value + measurement.copy(id = id)
            return id
        }
        override suspend fun insertAll(measurements: List<Measurement>) { measurements.forEach { insert(it) } }
        override suspend fun delete(id: Long) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun deleteAll() { items.value = emptyList() }
    }

    private class FakePreferences(profile: UserProfile?) : UserPreferences {
        override val profile = MutableStateFlow(profile)
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun saveProfile(profile: UserProfile) { this.profile.value = profile }
        override suspend fun setWeightUnit(unit: WeightUnit) = Unit
        override suspend fun setHeightUnit(unit: HeightUnit) = Unit
        override suspend fun setGoalWeight(goalWeightKg: Float?) = Unit
        override suspend fun setPairedScale(scale: PairedScale?) { settings.value = settings.value.copy(pairedScale = scale) }
        override suspend fun setAutoMeasureInApp(enabled: Boolean) = Unit
        override suspend fun setBackgroundMeasure(enabled: Boolean) = Unit
        override suspend fun getCalcVersion() = 1
        override suspend fun setCalcVersion(version: Int) = Unit
        override suspend fun setCalculationModel(model: CalculationModel) {
            settings.value = settings.value.copy(calculationModel = model)
        }
    }

    private val profile = UserProfile("Test", Sex.MALE, LocalDate.of(1989, 6, 16), 170f, null)
    private var now = Instant.parse("2026-11-22T13:00:00Z")

    private fun recorder(prefs: UserPreferences, data: MeasurementDataSource) = MeasurementRecorder(data, prefs) { now }

    @Test
    fun `saves reading and pairs the scale`() = runBlocking {
        val data = FakeMeasurements()
        val prefs = FakePreferences(profile)
        val result = recorder(prefs, data).record(ScaleReading(61.05f, 507), "FF:03:00:45:5E:8D", "QN-Scale")
        assertTrue(result is MeasurementRecorder.Result.Saved)
        assertEquals(1, data.items.value.size)
        assertEquals(PairedScale("FF:03:00:45:5E:8D", "QN-Scale"), prefs.settings.value.pairedScale)
    }

    @Test
    fun `same step-on reported twice is recorded once`() = runBlocking {
        val data = FakeMeasurements()
        val r = recorder(FakePreferences(profile), data)
        r.record(ScaleReading(61.05f, 507), "A", "QN-Scale")
        now = now.plusSeconds(14)
        val second = r.record(ScaleReading(61.10f, 505), "A", "QN-Scale")
        assertTrue(second is MeasurementRecorder.Result.Duplicate)
        assertEquals(1, data.items.value.size)
    }

    @Test
    fun `new weigh-in after the window is saved`() = runBlocking {
        val data = FakeMeasurements()
        val r = recorder(FakePreferences(profile), data)
        r.record(ScaleReading(61.05f, 507), "A", "QN-Scale")
        now = now.plusSeconds(120)
        val second = r.record(ScaleReading(61.05f, 507), "A", "QN-Scale")
        assertTrue(second is MeasurementRecorder.Result.Saved)
        assertEquals(2, data.items.value.size)
    }

    @Test
    fun `same weight stepped on again after 77 s is a new weigh-in`() = runBlocking {
        // Real case: foreground save at 14:42:20, new step-on at 14:43:37 with identical weight
        val data = FakeMeasurements()
        val r = recorder(FakePreferences(profile), data)
        r.record(ScaleReading(61.05f, 508), "A", "QN-Scale")
        now = now.plusSeconds(77)
        assertTrue(r.record(ScaleReading(61.05f, 500), "A", "QN-Scale") is MeasurementRecorder.Result.Saved)
    }

    @Test
    fun `different person shortly after is not a duplicate`() = runBlocking {
        val data = FakeMeasurements()
        val r = recorder(FakePreferences(profile), data)
        r.record(ScaleReading(61.05f, 507), "A", "QN-Scale")
        now = now.plusSeconds(20)
        val second = r.record(ScaleReading(74.3f, 480), "A", "QN-Scale")
        assertTrue(second is MeasurementRecorder.Result.Saved)
    }

    @Test
    fun `no profile means nothing is saved`() = runBlocking {
        val data = FakeMeasurements()
        val result = recorder(FakePreferences(null), data).record(ScaleReading(61.05f, 507), "A", null)
        assertEquals(MeasurementRecorder.Result.NoProfile, result)
        assertTrue(data.items.value.isEmpty())
    }
}
