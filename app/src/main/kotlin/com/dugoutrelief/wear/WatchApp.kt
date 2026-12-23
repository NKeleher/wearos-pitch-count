package com.dugoutrelief.wear

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import com.dugoutrelief.core.HttpRelay
import com.dugoutrelief.core.Mound
import com.dugoutrelief.core.Relay
import com.dugoutrelief.core.Store
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Holds the game for as long as the process lives, so a send outlasts the screen. Everything runs on the main thread. */
open class WatchApp : Application() {
    /** The tests put in their own: none may make a link on dugoutrelief.com. */
    protected open val relay: Relay by lazy { HttpRelay(BuildConfig.RELAY) }

    /** false in the tests: Wear OS's own part of dimming isn't there. */
    open val dims = true

    val watchFace by lazy { WatchFace(this) }
    private val scope = MainScope()

    val mound by lazy {
        val vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
        Mound(Prefs(this), relay, scope, System::currentTimeMillis) { pattern ->
            // Android's begin with a pause.
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0) + pattern, -1))
        }.also { mound ->
            scope.launch {
                mound.shown
                    .map { it.glance to it.changedAt }
                    .distinctUntilChanged()
                    .collect { (count, changedAt) -> watchFace.show(count, changedAt) }
            }
        }
    }
}

private class Prefs(
    context: Context,
) : Store {
    private val prefs = context.getSharedPreferences("dugout", Context.MODE_PRIVATE)

    override fun get(key: String) = prefs.getString(key, null)

    // Not apply(): the pitch must be on the watch before anything else can happen.
    @SuppressLint("ApplySharedPref", "UseKtx")
    override fun set(
        key: String,
        value: String,
    ) {
        prefs.edit().putString(key, value).commit()
    }
}
