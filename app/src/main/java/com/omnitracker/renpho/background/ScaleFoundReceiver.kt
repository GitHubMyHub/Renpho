package com.omnitracker.renpho.background

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.IntentCompat
import com.omnitracker.renpho.feature.automeasure.AutoMeasureController
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Woken by the system BLE scan when the paired scale starts advertising. */
class ScaleFoundReceiver : BroadcastReceiver(), KoinComponent {

    private val autoMeasure: AutoMeasureController by inject()
    private val measurer: BackgroundMeasurer by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SCALE_FOUND) return
        val error = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0)
        if (error != 0) {
            Log.w(TAG, "background scan error $error")
            return
        }
        val results = IntentCompat.getParcelableArrayListExtra(
            intent, BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java,
        ).orEmpty()
        val address = results.firstOrNull()?.device?.address ?: return

        // The in-app auto-measure handles it while the app is visible
        if (autoMeasure.isAppInForeground) return
        // Null if a weigh-in is already running (e.g. started by the companion service)
        val job = measurer.launch(address) ?: return
        Log.d(TAG, "paired scale $address detected in background - measuring")
        // Keep the broadcast (and with it the process) alive until the weigh-in is done
        val pending = goAsync()
        job.invokeOnCompletion {
            pending.finish()
            autoMeasure.refresh()
        }
    }

    companion object {
        const val ACTION_SCALE_FOUND = "com.omnitracker.renpho.action.SCALE_FOUND"
        private const val TAG = "ScaleFoundReceiver"
    }
}
