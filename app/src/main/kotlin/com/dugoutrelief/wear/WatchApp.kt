package com.dugoutrelief.wear

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS
import android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
import com.dugoutrelief.core.HttpRelay
import com.dugoutrelief.core.Mound
import com.dugoutrelief.core.Relay
import com.dugoutrelief.core.Store
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.max

/** Holds the game for as long as the process lives, so a send outlasts the screen. Everything runs on the main thread. */
open class WatchApp : Application() {
    /** The tests put in their own: none may make a link on dugoutrelief.com. */
    protected open val relay: Relay by lazy { HttpRelay(BuildConfig.RELAY) }

    /** false in the tests: Wear OS's own part of dimming isn't there. */
    open val dims = true

    val watchFace by lazy { WatchFace(this) }
    val scope = MainScope()

    val mound by lazy {
        val vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
        Mound(Prefs(this), relay, scope, System::currentTimeMillis, ::patience) { pattern ->
            // Android's begin with a pause. Marked as an alarm: unmarked, it takes one
            // short buzz for touch feedback, which coaches turn off.
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0) + pattern, -1), ALARM)
        }.also { mound ->
            scope.launch {
                mound.shown
                    .map { it.glance to it.changedAt }
                    .distinctUntilChanged()
                    .collect { (count, changedAt) -> watchFace.show(count, changedAt) }
            }
        }
    }

    /** What the coach set in the watch's accessibility settings. With TalkBack, time to hear it, find it and tap twice. */
    private fun patience(ms: Long): Long {
        val settings = getSystemService(AccessibilityManager::class.java)
        val asked = settings.getRecommendedTimeoutMillis(ms.toInt(), FLAG_CONTENT_TEXT or FLAG_CONTENT_CONTROLS).toLong()
        return if (settings.isTouchExplorationEnabled) max(asked, TALKBACK_MS) else asked
    }

    /** Dimmed, the watch sleeps between ticks: hold it until this one has been heard and sent. */
    fun tick() {
        // One each, so a tick that ends can't let go of another's.
        val awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dugout:tick")
        awake.acquire(TICK_MS)
        scope.launch {
            try {
                mound.tick()
            } finally {
                awake.release()
            }
        }
    }

    private companion object {
        val ALARM: VibrationAttributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
        const val TALKBACK_MS = 10_000L

        // Only in case something hangs: each request gives up after 10 s, and a
        // tick makes a few at most, one after another.
        const val TICK_MS = 60_000L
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
