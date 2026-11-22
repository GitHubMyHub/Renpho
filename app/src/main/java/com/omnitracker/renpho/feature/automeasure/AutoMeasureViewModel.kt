package com.omnitracker.renpho.feature.automeasure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnitracker.renpho.core.presentation.Metric
import com.omnitracker.renpho.core.presentation.UnitFormatter
import com.omnitracker.renpho.core.presentation.toMetricValues
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.ui.components.MetricValueUi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AutoMeasureUiState {
    data object Hidden : AutoMeasureUiState
    data class Measuring(val scaleName: String, val weightText: String?) : AutoMeasureUiState
    data class Saved(
        val measurementId: Long,
        val weightText: String,
        val hasComposition: Boolean,
        val metrics: List<MetricValueUi>,
    ) : AutoMeasureUiState
}

sealed interface AutoMeasureAction {
    data object OnDismiss : AutoMeasureAction
    data object OnDetailsClick : AutoMeasureAction
}

sealed interface AutoMeasureEvent {
    data class ShowMeasurement(val id: Long) : AutoMeasureEvent
}

class AutoMeasureViewModel(
    private val controller: AutoMeasureController,
    preferences: UserPreferences,
) : ViewModel() {

    private val _events = Channel<AutoMeasureEvent>()
    val events = _events.receiveAsFlow()

    /** User swiped the sheet away while measuring - keep it hidden until the result. */
    private val measuringHidden = MutableStateFlow(false)

    val state = combine(
        controller.state,
        preferences.settings,
        preferences.profile,
        measuringHidden,
    ) { s, settings, profile, hidden ->
        val unit = settings.weightUnit
        if (s !is AutoMeasureState.Measuring && hidden) measuringHidden.value = false
        when (s) {
            AutoMeasureState.Idle -> AutoMeasureUiState.Hidden
            is AutoMeasureState.Measuring -> if (hidden) AutoMeasureUiState.Hidden else AutoMeasureUiState.Measuring(
                scaleName = s.scaleName,
                weightText = s.liveWeightKg?.let { UnitFormatter.weight(it, unit) },
            )
            is AutoMeasureState.Saved -> AutoMeasureUiState.Saved(
                measurementId = s.measurement.id,
                weightText = UnitFormatter.weight(s.measurement.weightKg, unit),
                hasComposition = s.measurement.composition.hasBodyComposition,
                metrics = s.measurement.toMetricValues(profile, unit, KEY_METRICS),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AutoMeasureUiState.Hidden)

    fun onAction(action: AutoMeasureAction) {
        when (action) {
            AutoMeasureAction.OnDismiss -> {
                if (state.value is AutoMeasureUiState.Measuring) measuringHidden.value = true
                controller.dismissResult()
            }
            AutoMeasureAction.OnDetailsClick -> {
                val saved = state.value as? AutoMeasureUiState.Saved ?: return
                controller.dismissResult()
                viewModelScope.launch { _events.send(AutoMeasureEvent.ShowMeasurement(saved.measurementId)) }
            }
        }
    }

    private companion object {
        val KEY_METRICS = listOf(Metric.BMI, Metric.BODY_FAT, Metric.VISCERAL_FAT, Metric.MUSCLE_MASS, Metric.WATER)
    }
}
