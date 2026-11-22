package com.omnitracker.renpho

import android.os.Bundle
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
    private val autoMeasure: AutoMeasureController by inject()
    private val backgroundSync: BackgroundMeasureSync by inject()

    override fun onResume() {
        super.onResume()
        autoMeasure.refresh()
        backgroundSync.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
