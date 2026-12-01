package com.omnitracker.renpho.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.omnitracker.renpho.MainViewModel
import com.omnitracker.renpho.background.BackgroundMeasureSync
import com.omnitracker.renpho.background.BackgroundMeasurer
import com.omnitracker.renpho.background.BackgroundScanRegistrar
import com.omnitracker.renpho.background.CompanionLink
import com.omnitracker.renpho.data.healthconnect.HealthConnectSync
import com.omnitracker.renpho.data.importdata.MeasurementImporter
import com.omnitracker.renpho.domain.MeasurementRecorder
import com.omnitracker.renpho.feature.importdata.ImportViewModel
import com.omnitracker.renpho.feature.importdata.PendingImport
import com.omnitracker.renpho.feature.automeasure.AutoMeasureController
import com.omnitracker.renpho.feature.automeasure.AutoMeasureViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.omnitracker.renpho.data.ble.AndroidBleScaleManager
import com.omnitracker.renpho.data.local.DataStoreUserPreferences
import com.omnitracker.renpho.data.local.MeasurementDatabase
import com.omnitracker.renpho.data.local.MeasurementRecalculator
import com.omnitracker.renpho.data.local.RoomMeasurementDataSource
import com.omnitracker.renpho.domain.MeasurementDataSource
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.scale.ScaleManager
import com.omnitracker.renpho.feature.addentry.AddEntryViewModel
import com.omnitracker.renpho.feature.dashboard.DashboardViewModel
import com.omnitracker.renpho.feature.history.HistoryViewModel
import com.omnitracker.renpho.feature.history.MeasurementDetailViewModel
import com.omnitracker.renpho.feature.measure.MeasureViewModel
import com.omnitracker.renpho.feature.profile.ProfileViewModel
import com.omnitracker.renpho.feature.settings.SettingsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

private val Context.userDataStore by preferencesDataStore(name = "user_preferences")

val dataModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    // Lambda form: the optional clock parameter must keep its default
    single { MeasurementRecorder(get(), get()) }
    singleOf(::AutoMeasureController)
    singleOf(::BackgroundScanRegistrar)
    singleOf(::BackgroundMeasurer)
    singleOf(::CompanionLink)
    single { PendingImport() }
    single { MeasurementImporter(get(), get()) }
    singleOf(::BackgroundMeasureSync)
    single { HealthConnectSync(androidContext()) }
    single {
        Room.databaseBuilder(androidContext(), MeasurementDatabase::class.java, "measurements.db")
            .addMigrations(MeasurementDatabase.MIGRATION_1_2, MeasurementDatabase.MIGRATION_2_3)
            .build()
    }
    singleOf(::MeasurementRecalculator)
    single { get<MeasurementDatabase>().measurementDao }
    single<UserPreferences> { DataStoreUserPreferences(androidContext().userDataStore) }
    singleOf(::RoomMeasurementDataSource) bind MeasurementDataSource::class
    singleOf(::AndroidBleScaleManager) bind ScaleManager::class
}

val presentationModule = module {
    viewModelOf(::MainViewModel)
    viewModelOf(::ProfileViewModel)
    viewModelOf(::DashboardViewModel)
    viewModelOf(::MeasureViewModel)
    viewModelOf(::HistoryViewModel)
    viewModelOf(::MeasurementDetailViewModel)
    viewModelOf(::AddEntryViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::AutoMeasureViewModel)
    viewModelOf(::ImportViewModel)
}
