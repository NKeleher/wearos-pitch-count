package com.dugoutrelief.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val mound get() = (application as WatchApp).mound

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
            Theme { MoundScreen(shown, actions) }
        }
    }

    override fun onStart() {
        super.onStart()
        mound.front(true)
    }

    override fun onStop() {
        mound.front(false)
        super.onStop()
    }
}
