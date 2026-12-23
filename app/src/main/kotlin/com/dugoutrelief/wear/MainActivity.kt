package com.dugoutrelief.wear

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager

class MainActivity : ComponentActivity() {
    private val app get() = application as WatchApp
    private val mound get() = app.mound
    private val askToNotify =
        registerForActivityResult(RequestPermission()) { yes ->
            if (yes) mound.shown.value.let { app.watchFace.show(it.glance, it.changedAt) }
        }

    private val interruptions =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = sayMuted()
        }

    // Do Not Disturb lets our buzzes through (tried on Wear OS 4 and 6), except
    // when it's set to total silence.
    private fun sayMuted() {
        val filter = getSystemService(NotificationManager::class.java).currentInterruptionFilter
        mound.muted(filter == NotificationManager.INTERRUPTION_FILTER_NONE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actions =
            MoundActions(
                corner = mound::corner,
                undo = mound::undo,
                accept = mound::accept,
                dismiss = mound::dismiss,
                takeField = mound::takeField,
                step = mound::step,
                openMenu = mound::openMenu,
                choose = mound::choose,
            )
        setContent {
            val shown by mound.shown.collectAsStateWithLifecycle()
            val ambient = if (app.dims) rememberAmbientModeManager() else null
            CompositionLocalProvider(LocalAmbientModeManager provides ambient) {
                val dimmed = ambient?.currentAmbientMode as? AmbientMode.Ambient
                LaunchedEffect(shown.linked || shown.batting) { if (shown.linked || shown.batting) askOnce() }
                LaunchedEffect(dimmed != null) { mound.dimmed(dimmed != null) }
                ambient?.AmbientTickEffect { app.tick() }
                Theme {
                    if (dimmed != null) {
                        DimmedScreen(shown, dimmed)
                    } else {
                        Box(if (shown.awake) Modifier.keepScreenOn() else Modifier) { MoundScreen(shown, actions) }
                    }
                }
            }
        }
    }

    // Once linked, or at the first change of sides without a link: there's a game
    // by then, and no pitch to miss. Never again: the watch's settings have it.
    private fun askOnce() {
        val said = getPreferences(MODE_PRIVATE)
        if (said.getBoolean("asked", false)) return
        said.edit { putBoolean("asked", true) }
        askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(interruptions, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED), RECEIVER_NOT_EXPORTED)
        sayMuted()
        SendJob.cancel(this)
        mound.front(true)
    }

    override fun onStop() {
        unregisterReceiver(interruptions)
        mound.front(false)
        if (mound.unsent) SendJob.schedule(this)
        super.onStop()
    }
}
