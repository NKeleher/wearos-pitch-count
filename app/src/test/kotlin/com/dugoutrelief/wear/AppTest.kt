package com.dugoutrelief.wear

import android.os.VibratorManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.dugoutrelief.core.Relay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

class OfflineApp : WatchApp() {
    override val relay = Relay { _, _, _, _ -> throw IOException("offline") }
}

/** The app itself, with no signal. */
@RunWith(RobolectricTestRunner::class)
@Config(application = OfflineApp::class)
class AppTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun tapStrike() {
        compose.onRoot().performTouchInput {
            down(Offset(300f, 80f))
            advanceEventTime(80)
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun `a pitch counts, is felt, and is saved before the app can be killed`() {
        compose.onNodeWithText("0").assertExists()
        tapStrike()
        compose.onNodeWithText("1").assertExists()
        compose.onNodeWithText("0-1", useUnmergedTree = true).assertExists()
        val app = RuntimeEnvironment.getApplication()
        val vibrator = shadowOf(app.getSystemService(VibratorManager::class.java).defaultVibrator)
        assertEquals(listOf(0L, 30L, 90L, 30L), vibrator.pattern.toList())

        // Another process, reading what the first one saved.
        val again = OfflineApp().apply { attachForTest(app) }
        assertEquals("1", again.mound.shown.value.number)
    }

    @Test
    fun `the count outlasts the screen`() {
        tapStrike()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("1").assertExists()
    }
}

private fun WatchApp.attachForTest(like: android.content.Context) =
    android.content.ContextWrapper::class.java
        .getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        .apply { isAccessible = true }
        .invoke(this, like.applicationContext)
