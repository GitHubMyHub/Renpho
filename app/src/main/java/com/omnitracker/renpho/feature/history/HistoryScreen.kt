package com.omnitracker.renpho.feature.history

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Sync
import com.omnitracker.renpho.domain.model.MeasurementSource
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.Metric
import com.omnitracker.renpho.core.presentation.ObserveAsEvents
import com.omnitracker.renpho.data.healthconnect.HealthConnectSync
import kotlinx.coroutines.launch
import com.omnitracker.renpho.ui.components.ChartPoint
import com.omnitracker.renpho.ui.components.TrendChart
import com.omnitracker.renpho.ui.theme.RenphoTheme
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HistoryRoot(
    onMeasurementClick: (Long) -> Unit,
    onAddManual: () -> Unit,
    viewModel: HistoryViewModel = koinViewModel(),
    healthConnect: HealthConnectSync = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val permissionLauncher = rememberLauncherForActivityResult(healthConnect.permissionContract()) { granted ->
        viewModel.onAction(HistoryAction.OnHealthPermissionsResult(granted))
    }
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is HistoryEvent.NavigateToDetail -> onMeasurementClick(event.id)
            HistoryEvent.NavigateToAdd -> onAddManual()
            is HistoryEvent.RequestHealthPermissions -> permissionLauncher.launch(event.permissions)
            is HistoryEvent.OpenIntent -> try {
                context.startActivity(event.intent)
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.hc_unsupported)) }
            }
            is HistoryEvent.ShowMessage -> {
                val text = if (event.count != null) context.getString(event.message, event.count) else context.getString(event.message)
                scope.launch { snackbarHostState.showSnackbar(text) }
            }
        }
    }
    HistoryScreen(state = state, onAction = viewModel::onAction, snackbarHostState = snackbarHostState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryState,
    onAction: (HistoryAction) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                actions = {
                    IconButton(
                        onClick = { onAction(HistoryAction.OnSyncHealthConnectClick) },
                        enabled = !state.isSyncing,
                    ) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.history_sync_hc))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { onAction(HistoryAction.OnAddClick) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_title))
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "metrics") {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Metric.entries.forEach { metric ->
                        FilterChip(
                            selected = metric == state.metric,
                            onClick = { onAction(HistoryAction.OnMetricSelect(metric)) },
                            label = { Text(stringResource(metric.label)) },
                        )
                    }
                }
            }
            item(key = "range") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    TimeRange.entries.forEachIndexed { index, range ->
                        SegmentedButton(
                            selected = range == state.range,
                            onClick = { onAction(HistoryAction.OnRangeSelect(range)) },
                            shape = SegmentedButtonDefaults.itemShape(index, TimeRange.entries.size),
                            icon = {},
                        ) { Text(stringResource(range.label)) }
                    }
                }
            }
            item(key = "chart") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(16.dp)) {
                        val title = stringResource(state.metric.label)
                        Text(
                            if (state.unitSuffix != null) "$title (${state.unitSuffix})" else title,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.points.isEmpty()) {
                            Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) {
                                Text(
                                    stringResource(R.string.history_empty),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            TrendChart(
                                points = state.points,
                                goal = state.goal,
                                formatValue = HistoryViewModel::formatAxis,
                                formatAxisDate = HistoryViewModel::formatShortDate,
                                formatSelectedValue = { HistoryViewModel.formatValue(state.metric, state.unitSuffix, it) },
                                formatSelectedDate = HistoryViewModel::formatDateTime,
                                contentDescription = title,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.history_chart_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            state.stats?.let { stats ->
                item(key = "stats") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCell(stringResource(R.string.history_min), stats.min, Modifier.weight(1f))
                        StatCell(stringResource(R.string.history_max), stats.max, Modifier.weight(1f))
                        StatCell(stringResource(R.string.history_avg), stats.average, Modifier.weight(1f))
                        StatCell(stringResource(R.string.history_change), stats.change, Modifier.weight(1f))
                    }
                }
            }
            if (state.items.isNotEmpty()) {
                item(key = "listHeader") {
                    Text(
                        stringResource(R.string.history_measurements),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(state.items, key = { it.id }) { item ->
                    HistoryRow(item, state.metric) { onAction(HistoryAction.OnItemClick(item.id)) }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun HistoryRow(item: HistoryItemUi, metric: Metric, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (item.source) {
                MeasurementSource.MANUAL -> Icons.Filled.Edit
                MeasurementSource.IMPORTED -> Icons.Filled.FileDownload
                MeasurementSource.SCALE -> Icons.Filled.Bluetooth
            },
            contentDescription = stringResource(item.source.label()),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.date, style = MaterialTheme.typography.bodyMedium)
            if (metric != Metric.WEIGHT) {
                Text(item.weight, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(item.value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Preview
@Composable
private fun HistoryScreenPreview() {
    RenphoTheme {
        HistoryScreen(
            state = HistoryState(
                isLoading = false,
                unitSuffix = "kg",
                points = listOf(80f, 79.5f, 79.8f, 78.9f).mapIndexed { i, v -> ChartPoint(i * 86_400_000L, v) },
                goal = 76f,
                stats = HistoryStatsUi("78.9 kg", "80.0 kg", "79.6 kg", "−1.1 kg"),
                items = listOf(HistoryItemUi(1, "4 Nov 2026, 07:30", "78.9 kg", "78.9 kg", MeasurementSource.SCALE)),
            ),
            onAction = {},
        )
    }
}

fun MeasurementSource.label(): Int = when (this) {
    MeasurementSource.SCALE -> R.string.source_scale
    MeasurementSource.MANUAL -> R.string.source_manual
    MeasurementSource.IMPORTED -> R.string.source_imported
}
