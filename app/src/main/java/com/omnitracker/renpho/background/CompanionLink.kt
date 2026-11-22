package com.omnitracker.renpho.background

import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Links the scale as a *companion device* (Android 13+). Android then watches for the
 * scale itself and binds [ScaleCompanionService] when it appears - this survives
 * Bluetooth toggles and reboots and exempts the app from most background limits.
 */
class CompanionLink(private val context: Context) {

    interface LinkCallback {
        /** Show the system confirmation dialog. */
        fun onPending(intentSender: IntentSender)
        fun onLinked()
        fun onFailed(reason: String?)
    }

    private val manager: CompanionDeviceManager?
        get() = context.getSystemService(CompanionDeviceManager::class.java)

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    fun isLinked(address: String): Boolean =
        isSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && association(address) != null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun requestLink(address: String, callback: LinkCallback) {
        val cdm = manager ?: return callback.onFailed(null)
        val filter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(ScanFilter.Builder().setDeviceAddress(address).build())
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(true)
            .build()
        cdm.associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = callback.onPending(intentSender)
            override fun onAssociationCreated(associationInfo: AssociationInfo) = callback.onLinked()
            override fun onFailure(error: CharSequence?) = callback.onFailed(error?.toString())
        })
    }

    /** Ask Android to wake [ScaleCompanionService] whenever the scale appears. */
    fun startObserving(address: String): Boolean {
        if (!isSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val cdm = manager ?: return false
        val info = association(address) ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.startObservingDevicePresence(
                    ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build(),
                )
            } else {
                @Suppress("DEPRECATION")
                cdm.startObservingDevicePresence(address)
            }
            Log.d(TAG, "observing presence of $address")
            true
        } catch (e: Exception) {
            Log.w(TAG, "startObservingDevicePresence failed", e)
            false
        }
    }

    fun stopObserving(address: String) {
        if (!isSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val cdm = manager ?: return
        val info = association(address) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.stopObservingDevicePresence(
                    ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build(),
                )
            } else {
                @Suppress("DEPRECATION")
                cdm.stopObservingDevicePresence(address)
            }
        } catch (e: Exception) {
            Log.w(TAG, "stopObservingDevicePresence failed", e)
        }
    }

    /** Remove the link, e.g. when the scale is forgotten. */
    fun unlink(address: String) {
        if (!isSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val info = association(address) ?: return
        stopObserving(address)
        try {
            manager?.disassociate(info.id)
            Log.d(TAG, "unlinked $address")
        } catch (e: Exception) {
            Log.w(TAG, "disassociate failed", e)
        }
    }

    /** Address of the scale for an association id (used by the service on Android 16+). */
    fun addressFor(associationId: Int): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager?.myAssociations?.firstOrNull { it.id == associationId }?.deviceMacAddress?.toString()?.uppercase()
        } else null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun association(address: String): AssociationInfo? =
        manager?.myAssociations?.firstOrNull { it.deviceMacAddress?.toString().equals(address, ignoreCase = true) }

    private companion object {
        const val TAG = "CompanionLink"
    }
}
