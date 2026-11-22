package com.omnitracker.renpho.background

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.omnitracker.renpho.feature.automeasure.AutoMeasureController
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Bound by Android itself whenever the linked scale appears (companion-device presence).
 * While bound, the app process is kept alive, so the weigh-in can run to completion.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class ScaleCompanionService : CompanionDeviceService(), KoinComponent {

    private val measurer: BackgroundMeasurer by inject()
    private val autoMeasure: AutoMeasureController by inject()
    private val link: CompanionLink by inject()

    // Android 13 - 15
    @Deprecated("Deprecated in Java")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        associationInfo.deviceMacAddress?.toString()?.uppercase()?.let(::onScalePresent)
    }

    // Android 16+
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (Build.VERSION.SDK_INT >= 36 && event.event == DevicePresenceEvent.EVENT_BLE_APPEARED) {
            link.addressFor(event.associationId)?.let(::onScalePresent)
        }
    }

    private fun onScalePresent(address: String) {
        Log.d(TAG, "companion scale $address appeared")
        // While the app is open, in-app auto-measure takes care of it
        if (autoMeasure.isAppInForeground) return
        measurer.launch(address)?.invokeOnCompletion { autoMeasure.refresh() }
    }

    private companion object {
        const val TAG = "ScaleCompanion"
    }
}
