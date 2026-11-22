package com.omnitracker.renpho.feature.automeasure

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.ObserveAsEvents
import com.omnitracker.renpho.ui.components.MetricRow
import org.koin.compose.viewmodel.koinViewModel

/** App-wide overlay that pops up when the paired scale measures while the app is open. */
@Composable
fun AutoMeasureRoot(
    onShowMeasurement: (Long) -> Unit,
    viewModel: AutoMeasureViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is AutoMeasureEvent.ShowMeasurement -> onShowMeasurement(event.id)
        }
    }
    AutoMeasureSheet(state = state, onAction = viewModel::onAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoMeasureSheet(
    state: AutoMeasureUiState,
    onAction: (AutoMeasureAction) -> Unit,
) {
    if (state == AutoMeasureUiState.Hidden) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { onAction(AutoMeasureAction.OnDismiss) },
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state) {
                AutoMeasureUiState.Hidden -> Unit

                is AutoMeasureUiState.Measuring -> {
                    Icon(
                        Icons.Filled.MonitorWeight, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp),
                    )
                    Text(
                        state.weightText ?: stringResource(R.string.measure_connecting, state.scaleName),
                        style = if (state.weightText != null) MaterialTheme.typography.displayMedium
                        else MaterialTheme.typography.titleMedium,
                        fontWeight = if (state.weightText != null) FontWeight.Bold else null,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(stringResource(R.string.measure_measuring), style = MaterialTheme.typography.titleMedium)
                    CircularProgressIndicator()
                    Spacer(Modifier.height(8.dp))
                }

                is AutoMeasureUiState.Saved -> {
                    Icon(
                        Icons.Filled.CheckCircle, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp),
                    )
                    Text(stringResource(R.string.measure_result_title), style = MaterialTheme.typography.titleMedium)
                    Text(state.weightText, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    if (!state.hasComposition) {
                        Text(
                            stringResource(R.string.measure_result_no_impedance),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            state.metrics.forEachIndexed { i, metric ->
                                if (i > 0) HorizontalDivider()
                                MetricRow(metric)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { onAction(AutoMeasureAction.OnDetailsClick) },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.auto_details)) }
                        Button(
                            onClick = { onAction(AutoMeasureAction.OnDismiss) },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.done)) }
                    }
                }
            }
        }
    }
}
