package com.omnitracker.renpho.feature.automeasure

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.omnitracker.renpho.background.BackgroundMeasurer
import com.omnitracker.renpho.domain.MeasurementRecorder
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.model.AppSettings
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.PairedScale
import com.omnitracker.renpho.domain.scale.ScaleManager
import com.omnitracker.renpho.domain.scale.ScaleStatus
import com.omnitracker.renpho.domain.scale.awaitReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AutoMeasureState {
    data object Idle : AutoMeasureState
    data class Measuring(val scaleName: String, val liveWeightKg: Float?) : AutoMeasureState
    data class Saved(val measurement: Measurement) : AutoMeasureState
}

/**
 * Option A - like the original app: while the app is in the foreground and a scale
 * is paired, keep a filtered scan running and measure automatically when the user
 * steps on the scale.
 */
class AutoMeasureController(
    private val scaleManager: ScaleManager,
    private val preferences: UserPreferences,
    private val recorder: MeasurementRecorder,
    private val backgroundMeasurer: BackgroundMeasurer,
    private val appScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AutoMeasureState>(AutoMeasureState.Idle)
    val state: StateFlow<AutoMeasureState> = _state.asStateFlow()

    /** True while any activity of the app is visible. Read by the background receiver. */
    @Volatile
    var isAppInForeground = false
        private set

    private var settings = AppSettings()
    private var pausedByManualScreen = false
    private var loopJob: Job? = null

    fun start() {
        appScope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    isAppInForeground = true
                    evaluate()
                }

                override fun onStop(owner: LifecycleOwner) {
                    isAppInForeground = false
                    evaluate()
                }
            })
        }
        appScope.launch {
            preferences.settings.collect {
                settings = it
                withContext(Dispatchers.Main) { evaluate() }
            }
        }
    }

    /** The manual weigh-in screen takes over the Bluetooth connection. */
    fun pause() {
        pausedByManualScreen = true
        evaluate()
    }

    fun resume() {
        pausedByManualScreen = false
        evaluate()
    }

    /** Called by the UI after the result was shown. */
    fun dismissResult() {
        if (_state.value is AutoMeasureState.Saved) _state.value = AutoMeasureState.Idle
    }

    /** Re-check conditions (e.g. after permissions were granted or Bluetooth turned on). */
    fun refresh() = evaluate()

    private fun evaluate() {
        val canRun = isAppInForeground && !pausedByManualScreen && settings.autoMeasureInApp &&
            !backgroundMeasurer.isRunning &&
            scaleManager.hasPermissions() && scaleManager.isBluetoothEnabled()
        val scale = settings.pairedScale?.takeIf { canRun }
        if (scale != null && loopJob == null) {
            loopJob = appScope.launch { runLoop(scale) }
        } else if (scale == null && loopJob != null) {
            loopJob?.cancel()
            loopJob = null
            scaleManager.stopScan()
            scaleManager.disconnect()
            if (_state.value is AutoMeasureState.Measuring) _state.value = AutoMeasureState.Idle
        }
    }

    private suspend fun runLoop(scale: PairedScale) {
        while (appScope.isActive) {
            // Hardware-filtered, endless scan for the paired scale (cheap while idle)
            scaleManager.startScan(targetAddress = scale.address, timeoutMs = null)
            scaleManager.discoveredScales.first { list -> list.any { it.address == scale.address } }
            Log.d(TAG, "paired scale woke up - connecting")

            _state.value = AutoMeasureState.Measuring(scale.name, null)
            val reading = scaleManager.awaitReading(scale.address) { status ->
                if (status is ScaleStatus.Measuring) {
                    _state.value = AutoMeasureState.Measuring(scale.name, status.liveWeightKg)
                }
            }

            if (reading == null) {
                _state.value = AutoMeasureState.Idle
                scaleManager.disconnect()
                delay(RETRY_DELAY_MS)
                continue
            }

            when (val result = recorder.record(reading, scale.address, scale.name)) {
                is MeasurementRecorder.Result.Saved -> _state.value = AutoMeasureState.Saved(result.measurement)
                is MeasurementRecorder.Result.Duplicate -> _state.value = AutoMeasureState.Idle
                MeasurementRecorder.Result.NoProfile -> _state.value = AutoMeasureState.Idle
            }
            delay(ACK_DELAY_MS)
            scaleManager.disconnect()
            // The scale keeps advertising for a while after a weigh-in; don't reconnect immediately
            delay(COOLDOWN_MS)
        }
    }

    private companion object {
        const val TAG = "AutoMeasure"
        const val ACK_DELAY_MS = 1_000L
        const val RETRY_DELAY_MS = 3_000L
        const val COOLDOWN_MS = 20_000L
    }
}
