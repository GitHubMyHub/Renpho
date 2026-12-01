package com.omnitracker.renpho.data.healthconnect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.MeasurementSource
import java.time.ZoneId
import kotlin.reflect.KClass

enum class HealthConnectAvailability { AVAILABLE, NEEDS_INSTALL, UNSUPPORTED }

/**
 * Writes all local measurements to Health Connect.
 *
 * Every record gets a stable `clientRecordId` (measurement id + type), so syncing again
 * updates the existing Health Connect entries instead of creating duplicates.
 */
class HealthConnectSync(private val context: Context) {

    private val recordTypes: List<KClass<out Record>> = listOf(
        WeightRecord::class,
        BodyFatRecord::class,
        BoneMassRecord::class,
        BodyWaterMassRecord::class,
        LeanBodyMassRecord::class,
        BasalMetabolicRateRecord::class,
    )

    val permissions: Set<String> = recordTypes.map { HealthPermission.getWritePermission(it) }.toSet()

    fun availability(): HealthConnectAvailability {
        // Health Connect needs Android 9+; the client library itself needs API 26.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return HealthConnectAvailability.UNSUPPORTED
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.NEEDS_INSTALL
            else -> HealthConnectAvailability.UNSUPPORTED
        }
    }

    /** Play Store page to install or update Health Connect (Android 13 and lower). */
    fun installIntent(): Intent = Intent(Intent.ACTION_VIEW).apply {
        setPackage("com.android.vending")
        data = Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding")
        putExtra("overlay", true)
        putExtra("callerId", context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    suspend fun grantedPermissions(): Set<String> =
        client().permissionController.getGrantedPermissions().intersect(permissions)

    /** Writes every measurement allowed by the granted permissions; returns the number of measurements synced. */
    suspend fun sync(measurements: List<Measurement>): Int {
        val client = client()
        val granted = client.permissionController.getGrantedPermissions()
        val allowed = recordTypes.filter { HealthPermission.getWritePermission(it) in granted }.toSet()
        if (allowed.isEmpty()) throw SecurityException("No Health Connect write permission granted")

        // Newer version on every sync → Health Connect replaces the previously written values.
        val version = System.currentTimeMillis()
        val records = measurements.flatMap { it.toRecords(version) }.filter { it::class in allowed }
        records.chunked(BATCH_SIZE).forEach { client.insertRecords(it) }
        return measurements.size
    }

    private fun client() = HealthConnectClient.getOrCreate(context)

    private fun Measurement.toRecords(version: Long): List<Record> {
        val time = timestamp
        val offset = ZoneId.systemDefault().rules.getOffset(time)
        fun meta(type: String): Metadata {
            val clientId = "renpho-$id-$type"
            return if (source == MeasurementSource.SCALE) {
                Metadata.autoRecorded(SCALE, clientId, version)
            } else {
                Metadata.manualEntry(clientId, version)
            }
        }
        val c = composition
        return buildList {
            add(WeightRecord(time, offset, Mass.kilograms(weightKg.toDouble()), meta("weight")))
            c.bodyFatPercent?.let {
                add(BodyFatRecord(time, offset, Percentage(it.toDouble()), meta("bodyfat")))
            }
            c.boneMassKg?.let {
                add(BoneMassRecord(time, offset, Mass.kilograms(it.toDouble()), meta("bone")))
            }
            c.waterPercent?.let {
                add(BodyWaterMassRecord(time, offset, Mass.kilograms(weightKg * it / 100.0), meta("water")))
            }
            c.fatFreeMassKg?.let {
                add(LeanBodyMassRecord(time, offset, Mass.kilograms(it.toDouble()), meta("lean")))
            }
            c.bmrKcal?.let {
                add(BasalMetabolicRateRecord(time, offset, Power.kilocaloriesPerDay(it.toDouble()), meta("bmr")))
            }
        }
    }

    private companion object {
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
        const val BATCH_SIZE = 500
        val SCALE = Device(type = Device.TYPE_SCALE, manufacturer = "Renpho", model = null)
    }
}
