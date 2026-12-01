package com.omnitracker.renpho.feature.history

import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.Metric
import com.omnitracker.renpho.core.presentation.UnitFormatter
import com.omnitracker.renpho.data.healthconnect.HealthConnectAvailability
import com.omnitracker.renpho.data.healthconnect.HealthConnectSync
import com.omnitracker.renpho.domain.MeasurementDataSource
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.model.Measurement
import com.omnitracker.renpho.domain.model.MeasurementSource
import com.omnitracker.renpho.domain.model.UserProfile
import com.omnitracker.renpho.domain.model.WeightUnit
import com.omnitracker.renpho.navigation.HistoryRoute
import com.omnitracker.renpho.ui.components.ChartPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

enum class TimeRange(val label: Int, val duration: Duration?) {
    WEEK(R.string.range_week, Duration.ofDays(7)),
    MONTH(R.string.range_month, Duration.ofDays(30)),
    THREE_MONTHS(R.string.range_3months, Duration.ofDays(91)),
    YEAR(R.string.range_year, Duration.ofDays(365)),
    ALL(R.string.range_all, null),
}

data class HistoryItemUi(
    val id: Long,
    val date: String,
    val value: String,
    val weight: String,
    val source: MeasurementSource,
)

data class HistoryStatsUi(
    val min: String,
    val max: String,
    val average: String,
    val change: String,
)

data class HistoryState(
    val isLoading: Boolean = true,
    val metric: Metric = Metric.WEIGHT,
    val range: TimeRange = TimeRange.MONTH,
    val unitSuffix: String? = null,
    val points: List<ChartPoint> = emptyList(),
    val goal: Float? = null,
    val stats: HistoryStatsUi? = null,
    val items: List<HistoryItemUi> = emptyList(),
    val isSyncing: Boolean = false,
)

sealed interface HistoryAction {
    data class OnMetricSelect(val metric: Metric) : HistoryAction
    data class OnRangeSelect(val range: TimeRange) : HistoryAction
    data class OnItemClick(val id: Long) : HistoryAction
    data object OnAddClick : HistoryAction
    data object OnSyncHealthConnectClick : HistoryAction
    data class OnHealthPermissionsResult(val granted: Set<String>) : HistoryAction
}

sealed interface HistoryEvent {
    data class NavigateToDetail(val id: Long) : HistoryEvent
    data object NavigateToAdd : HistoryEvent
    data class RequestHealthPermissions(val permissions: Set<String>) : HistoryEvent
    data class OpenIntent(val intent: Intent) : HistoryEvent
    data class ShowMessage(@StringRes val message: Int, val count: Int? = null) : HistoryEvent
}

class HistoryViewModel(
    savedStateHandle: SavedStateHandle,
    private val measurements: MeasurementDataSource,
    preferences: UserPreferences,
    private val healthConnect: HealthConnectSync,
) : ViewModel() {

    private val initialMetric = savedStateHandle.toRoute<HistoryRoute>().metric
        ?.let { runCatching { Metric.valueOf(it) }.getOrNull() } ?: Metric.WEIGHT

    private val selection = MutableStateFlow(initialMetric to TimeRange.MONTH)
    private val isSyncing = MutableStateFlow(false)

    private val _events = Channel<HistoryEvent>()
    val events = _events.receiveAsFlow()

    val state = combine(
        measurements.observeAll(),
        preferences.profile,
        preferences.settings,
        selection,
        isSyncing,
    ) { list, profile, settings, (metric, range), syncing ->
        buildState(list, profile, settings.weightUnit, metric, range).copy(isSyncing = syncing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState(metric = initialMetric))

    fun onAction(action: HistoryAction) {
        when (action) {
            is HistoryAction.OnMetricSelect -> selection.update { it.copy(first = action.metric) }
            is HistoryAction.OnRangeSelect -> selection.update { it.copy(second = action.range) }
            is HistoryAction.OnItemClick -> viewModelScope.launch { _events.send(HistoryEvent.NavigateToDetail(action.id)) }
            HistoryAction.OnAddClick -> viewModelScope.launch { _events.send(HistoryEvent.NavigateToAdd) }
            HistoryAction.OnSyncHealthConnectClick -> startHealthConnectSync()
            is HistoryAction.OnHealthPermissionsResult -> viewModelScope.launch {
                if (action.granted.intersect(healthConnect.permissions).isEmpty()) {
                    _events.send(HistoryEvent.ShowMessage(R.string.hc_permission_denied))
                } else {
                    syncToHealthConnect()
                }
            }
        }
    }

    private fun startHealthConnectSync() {
        if (isSyncing.value) return
        viewModelScope.launch {
            when (healthConnect.availability()) {
                HealthConnectAvailability.UNSUPPORTED ->
                    _events.send(HistoryEvent.ShowMessage(R.string.hc_unsupported))
                HealthConnectAvailability.NEEDS_INSTALL ->
                    _events.send(HistoryEvent.OpenIntent(healthConnect.installIntent()))
                HealthConnectAvailability.AVAILABLE -> {
                    val granted = runCatching { healthConnect.grantedPermissions() }.getOrDefault(emptySet())
                    if (granted.isEmpty()) {
                        // First time (or access revoked): ask, then sync from OnHealthPermissionsResult
                        _events.send(HistoryEvent.RequestHealthPermissions(healthConnect.permissions))
                    } else {
                        syncToHealthConnect()
                    }
                }
            }
        }
    }

    private suspend fun syncToHealthConnect() {
        if (isSyncing.value) return
        isSyncing.value = true
        try {
            val all = measurements.observeAll().first()
            if (all.isEmpty()) {
                _events.send(HistoryEvent.ShowMessage(R.string.hc_sync_nothing))
            } else {
                val count = healthConnect.sync(all)
                _events.send(HistoryEvent.ShowMessage(R.string.hc_sync_done, count))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.send(HistoryEvent.ShowMessage(R.string.hc_sync_failed))
        } finally {
            isSyncing.value = false
        }
    }

    private fun buildState(
        all: List<Measurement>,
        profile: UserProfile?,
        unit: WeightUnit,
        metric: Metric,
        range: TimeRange,
    ): HistoryState {
        val cutoff = range.duration?.let { Instant.now().minus(it) }
        val inRange = all.filter { cutoff == null || it.timestamp >= cutoff } // newest first
        val withValue = inRange.mapNotNull { m -> metric.displayValue(m, unit)?.let { m to it } }
        val chronological = withValue.asReversed()
        val values = withValue.map { it.second }
        val suffix = metric.displayUnit(unit)

        fun fmt(v: Float): String = formatValue(metric, suffix, v)

        val stats = if (values.isNotEmpty()) {
            val change = chronological.last().second - chronological.first().second
            val sign = if (change > 0) "+" else if (change < 0) "−" else "±"
            HistoryStatsUi(
                min = fmt(values.min()),
                max = fmt(values.max()),
                average = fmt(values.average().toFloat()),
                change = sign + fmt(kotlin.math.abs(change)),
            )
        } else null

        return HistoryState(
            isLoading = false,
            metric = metric,
            range = range,
            unitSuffix = suffix,
            points = chronological.map { (m, v) -> ChartPoint(m.timestamp.toEpochMilli(), v) },
            goal = if (metric == Metric.WEIGHT) profile?.goalWeightKg?.let { UnitFormatter.toDisplay(it, unit) } else null,
            stats = stats,
            items = inRange.map { m ->
                HistoryItemUi(
                    id = m.id,
                    date = UnitFormatter.dateTime(m.timestamp),
                    value = metric.format(m, unit) ?: "—",
                    weight = UnitFormatter.weight(m.weightKg, unit),
                    source = m.source,
                )
            },
        )
    }

    companion object {
        fun formatAxis(value: Float): String = String.format(Locale.getDefault(), "%.1f", value)

        fun formatValue(metric: Metric, suffix: String?, v: Float): String {
            val text = if (metric == Metric.BMR || metric == Metric.METABOLIC_AGE || metric == Metric.VISCERAL_FAT) {
                v.toInt().toString()
            } else {
                UnitFormatter.oneDecimal(v)
            }
            return if (suffix != null) "$text $suffix" else text
        }

        fun formatShortDate(epochMillis: Long): String = UnitFormatter.shortDate(Instant.ofEpochMilli(epochMillis))

        fun formatDateTime(epochMillis: Long): String = UnitFormatter.dateTime(Instant.ofEpochMilli(epochMillis))
    }
}
