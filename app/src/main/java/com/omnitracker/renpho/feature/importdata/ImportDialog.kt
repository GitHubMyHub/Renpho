package com.omnitracker.renpho.feature.importdata

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnitracker.renpho.R
import org.koin.compose.viewmodel.koinViewModel

/** App-wide dialog shown when a Renpho CSV export was shared to the app or picked in Settings. */
@Composable
fun ImportRoot(viewModel: ImportViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ImportDialog(state = state, onAction = viewModel::onAction)
}

@Composable
fun ImportDialog(state: ImportUiState, onAction: (ImportAction) -> Unit) {
    if (state == ImportUiState.Hidden) return
    val busy = state == ImportUiState.Loading || state == ImportUiState.Importing
    AlertDialog(
        onDismissRequest = { onAction(ImportAction.OnDismiss) },
        properties = DialogProperties(dismissOnClickOutside = !busy, dismissOnBackPress = !busy),
        icon = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            when (state) {
                ImportUiState.Loading, ImportUiState.Importing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.size(16.dp))
                    Text(
                        stringResource(
                            if (state == ImportUiState.Loading) R.string.import_reading else R.string.import_importing,
                        ),
                    )
                }
                is ImportUiState.Ready -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.import_summary, state.count, state.fromDate, state.toDate))
                    Text(
                        stringResource(R.string.import_with_composition, state.withBodyComposition),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (state.skippedLines > 0) {
                        Text(
                            stringResource(R.string.import_skipped, state.skippedLines),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (state.existingCount > 0) {
                        Text(
                            stringResource(R.string.import_existing, state.existingCount),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                is ImportUiState.Done -> Text(stringResource(R.string.import_done, state.imported))
                is ImportUiState.Failed -> Text(stringResource(state.message), color = MaterialTheme.colorScheme.error)
                ImportUiState.Hidden -> Unit
            }
        },
        confirmButton = {
            when (state) {
                is ImportUiState.Ready -> Row {
                    if (state.existingCount > 0) {
                        TextButton(onClick = { onAction(ImportAction.OnAddClick) }) {
                            Text(stringResource(R.string.import_add))
                        }
                    }
                    TextButton(onClick = { onAction(ImportAction.OnReplaceClick) }) {
                        Text(
                            stringResource(
                                if (state.existingCount > 0) R.string.import_replace else R.string.import_start,
                            ),
                        )
                    }
                }
                is ImportUiState.Done, is ImportUiState.Failed ->
                    TextButton(onClick = { onAction(ImportAction.OnDismiss) }) { Text(stringResource(R.string.ok)) }
                else -> Unit
            }
        },
        dismissButton = {
            if (state is ImportUiState.Ready) {
                TextButton(onClick = { onAction(ImportAction.OnDismiss) }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
