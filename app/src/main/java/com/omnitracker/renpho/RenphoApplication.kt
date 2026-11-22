package com.omnitracker.renpho

import android.app.Application
import com.omnitracker.renpho.background.BackgroundMeasureSync
import com.omnitracker.renpho.background.MeasurementNotifications
import com.omnitracker.renpho.di.dataModule
import com.omnitracker.renpho.di.presentationModule
import com.omnitracker.renpho.feature.automeasure.AutoMeasureController
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class RenphoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@RenphoApplication)
            modules(dataModule, presentationModule)
        }
        MeasurementNotifications.createChannel(this)
        // Option A: measure automatically while the app is open
        get<AutoMeasureController>().start()
        // Option B: keep the system background scan registered
        get<BackgroundMeasureSync>().start()
    }
}
