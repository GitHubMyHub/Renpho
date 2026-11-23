package com.omnitracker.renpho.feature.importdata

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnitracker.renpho.R
import com.omnitracker.renpho.core.presentation.UnitFormatter
import com.omnitracker.renpho.data.importdata.MeasurementImporter
import com.omnitracker.renpho.data.importdata.RenphoCsvRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** App-wide holder for a CSV file waiting to be imported (from share or file picker). */
class PendingImport {
    private val _path = MutableStateFlow<String?>(null)
    val path: StateFlow<String?> = _path.asStateFlow()

    fun offer(path: String) { _path.value = path }
    fun clear() { _path.value = null }
}

sealed interface ImportUiState {
    data object Hidden : ImportUiState
    data object Loading : ImportUiState
    data class Ready(
        val count: Int,
        val withBodyComposition: Int,
        val fromDate: String,
        val toDate: String,
        val existingCount: Int,
        val skippedLines: Int,
    ) : ImportUiState
    data object Importing : ImportUiState
    data class Done(val imported: Int) : ImportUiState
    data class Failed(val message: Int) : ImportUiState
}

sealed interface ImportAction {
    data object OnReplaceClick : ImportAction
    data object OnAddClick : ImportAction
    data object OnDismiss : ImportAction
}

class ImportViewModel(
    private val pending: PendingImport,
    private val importer: MeasurementImporter,
) : ViewModel() {

    private val _state = MutableStateFlow<ImportUiState>(ImportUiState.Hidden)
    val state = _state.asStateFlow()

    private var rows: List<RenphoCsvRow> = emptyList()
    private var file: File? = null

    init {
        viewModelScope.launch {
            pending.path.collect { path -> if (path != null) load(File(path)) }
        }
    }

    fun onAction(action: ImportAction) {
        when (action) {
            ImportAction.OnReplaceClick -> runImport(replace = true)
            ImportAction.OnAddClick -> runImport(replace = false)
            ImportAction.OnDismiss -> close()
        }
    }

    private fun load(f: File) {
        file = f
        _state.value = ImportUiState.Loading
        viewModelScope.launch {
            try {
                val p = importer.preview(f)
                rows = p.rows
                _state.value = ImportUiState.Ready(
                    count = p.rows.size,
                    withBodyComposition = p.withBodyComposition,
                    fromDate = UnitFormatter.date(p.from),
                    toDate = UnitFormatter.date(p.to),
                    existingCount = p.existingCount,
                    skippedLines = p.skippedLines,
                )
            } catch (_: Exception) {
                _state.value = ImportUiState.Failed(R.string.import_failed_format)
            }
        }
    }

    private fun runImport(replace: Boolean) {
        if (_state.value !is ImportUiState.Ready) return
        _state.update { ImportUiState.Importing }
        viewModelScope.launch {
            _state.value = try {
                ImportUiState.Done(importer.import(rows, replace))
            } catch (_: Exception) {
                ImportUiState.Failed(R.string.import_failed_write)
            }
            file?.delete()
        }
    }

    private fun close() {
        if (_state.value == ImportUiState.Importing) return
        _state.value = ImportUiState.Hidden
        rows = emptyList()
        pending.clear()
    }
}
