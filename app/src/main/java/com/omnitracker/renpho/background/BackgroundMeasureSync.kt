package com.omnitracker.renpho.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omnitracker.renpho.domain.UserPreferences
import com.omnitracker.renpho.domain.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the background wake-up paths in sync with the settings:
 *  1. companion-device presence (if the scale is linked) - most robust
 *  2. system BLE scan with PendingIntent - fallback, also active when linked
 *
 * Runs on every app process start, which also happens after a reboot or app update
 * thanks to [RestartReceiver], so registrations are restored automatically.
 */
class BackgroundMeasureSync(
    private val preferences: UserPreferences,
    private val registrar: BackgroundScanRegistrar,
    private val companion: CompanionLink,
    private val appScope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var lastAddress: String? = null

    fun start() {
        appScope.launch {
            preferences.settings.distinctUntilChanged { a, b ->
                a.pairedScale == b.pairedScale && a.backgroundMeasure == b.backgroundMeasure
            }.collect { apply(it) }
        }
    }

    /** Re-apply, e.g. after the scale was linked, a permission granted or Bluetooth turned on. */
    fun refresh() {
        appScope.launch { apply(preferences.settings.first()) }
    }

    private suspend fun apply(settings: AppSettings) = mutex.withLock {
        val address = settings.pairedScale?.address

        // Scale forgotten or replaced -> remove the old companion link
        lastAddress?.takeIf { it != address }?.let { companion.unlink(it) }
        lastAddress = address

        if (!settings.backgroundMeasure || address == null) {
            registrar.unregister()
            address?.let { companion.stopObserving(it) }
            return@withLock
        }
        if (companion.isLinked(address)) companion.startObserving(address)
        registrar.register(address)
    }
}

/** Boot / app-update hook: starting the process is enough, see [BackgroundMeasureSync]. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
