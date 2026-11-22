package com.omnitracker.renpho.background

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.omnitracker.renpho.domain.scale.ScaleManager

/**
 * Registers a system-level BLE scan that survives the app being closed: Android itself
 * watches for the paired scale's address and wakes [ScaleFoundReceiver] when it advertises.
 * Requires Android 12+ (BLUETOOTH_SCAN with neverForLocation; no background location).
 */
class BackgroundScanRegistrar(
    private val context: Context,
    private val scaleManager: ScaleManager,
) {
    private val scanner get() = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner

    @SuppressLint("MissingPermission")
    fun register(address: String): Boolean {
        if (!isSupported() || !scaleManager.hasPermissions() || !scaleManager.isBluetoothEnabled()) return false
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(address).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        return try {
            val result = scanner?.startScan(filters, settings, pendingIntent()) ?: return false
            Log.d(TAG, "background scan registered for $address (result=$result)")
            result == 0
        } catch (e: Exception) {
            Log.w(TAG, "background scan registration failed", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun unregister() {
        if (!isSupported() || !scaleManager.hasPermissions()) return
        try {
            scanner?.stopScan(pendingIntent())
        } catch (e: Exception) {
            Log.w(TAG, "background scan unregister failed", e)
        }
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, ScaleFoundReceiver::class.java).setAction(ScaleFoundReceiver.ACTION_SCALE_FOUND),
        // Must be mutable so the system can attach the scan results
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    companion object {
        private const val TAG = "BackgroundScan"
        private const val REQUEST_CODE = 42

        fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }
}
