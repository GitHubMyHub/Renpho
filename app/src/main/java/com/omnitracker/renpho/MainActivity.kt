package com.omnitracker.renpho

import android.content.Intent
import android.os.Bundle
import com.omnitracker.renpho.feature.importdata.PendingImport
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnitracker.renpho.background.BackgroundMeasureSync
import com.omnitracker.renpho.feature.automeasure.AutoMeasureController
import com.omnitracker.renpho.navigation.AppNavHost
import org.koin.android.ext.android.inject
import com.omnitracker.renpho.ui.theme.RenphoTheme
import org.koin.compose.viewmodel.koinViewModel

class MainActivity : ComponentActivity() {
    companion object {
        /** Absolute path of a CSV received via share, to be imported. */
        const val EXTRA_IMPORT_FILE = "import_file"
    }

    private val autoMeasure: AutoMeasureController by inject()
    private val backgroundSync: BackgroundMeasureSync by inject()
    private val pendingImport: PendingImport by inject()

    private fun handleImport(intent: Intent?) {
        intent?.getStringExtra(EXTRA_IMPORT_FILE)?.let(pendingImport::offer)
        intent?.removeExtra(EXTRA_IMPORT_FILE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleImport(intent)
    }

    override fun onResume() {
        super.onResume()
        autoMeasure.refresh()
        backgroundSync.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleImport(intent)
        enableEdgeToEdge()
        setContent {
            RenphoTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val viewModel: MainViewModel = koinViewModel()
                    val startDestination by viewModel.startDestination.collectAsStateWithLifecycle()
                    val start = startDestination
                    if (start != null) {
                        AppNavHost(startDestination = start)
                    } else {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
