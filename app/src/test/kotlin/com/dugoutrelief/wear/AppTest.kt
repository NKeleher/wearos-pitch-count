package com.dugoutrelief.wear

import android.Manifest
import android.app.NotificationManager
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibratorManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import com.dugoutrelief.core.Act
import com.dugoutrelief.core.Relay
import com.dugoutrelief.core.Row
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowPowerManager
import java.io.IOException
import java.time.Duration

class OfflineApp : WatchApp() {
    override val dims = false
    var online = false
    var slowMs = 0L
    val sent = mutableListOf<String>()

    /** The phone claims the code at once. */
    override val relay =
        Relay { method, path, _, body ->
            if (!online) throw IOException("offline")
            delay(slowMs)
            if (path.endsWith("/messages")) sent += body!!
            when {
                path == "links" -> """{"id":"1","token":"t","code":"12345678"}"""
                method == "GET" -> """{"latest":0,"paired":true}"""
                else -> """{"seq":1}"""
            }
        }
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
        assertEquals(
            "not touch feedback, which coaches turn off",
            VibrationAttributes.USAGE_ALARM,
            (vibrator.vibrationAttributesFromLastVibration as VibrationAttributes).usage,
        )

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

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun `Back answers a prompt with not yet, then closes the app`() {
        repeat(9) { tapStrike() }
        compose.onNodeWithText("Three outs").assertExists()
        back()
        compose.onNodeWithText("Three outs").assertDoesNotExist()
        compose.onNodeWithText("9").assertExists()
        assertFalse(compose.activity.isFinishing)
        back()
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun `Back closes the menu, then the app`() {
        compose.runOnUiThread { app.mound.openMenu() }
        compose.onNodeWithText("Menu").assertExists()
        back()
        compose.onNodeWithText("Menu").assertDoesNotExist()
        assertFalse(compose.activity.isFinishing)
        back()
        assertTrue(compose.activity.isFinishing)
    }

    private fun link() {
        app.online = true
        compose.waitUntil(5000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
            app.mound.shown.value.status == "Up to date"
        }
        app.sent.clear()
    }

    /** Linked, then one strike with no signal, then closed. */
    private fun closeWithOneUnsent() {
        link()
        app.online = false
        tapStrike()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    }

    /** Android runs the job: does it ask for another try? */
    private fun runSendJob(): Boolean {
        val service = Robolectric.buildService(SendJob::class.java).create().get()
        assertTrue("still sending", service.onStartJob(Shadow.newInstanceOf(JobParameters::class.java)))
        shadowOf(Looper.getMainLooper()).idle() // no time passes, so the app's own retry can't be what sends
        assertTrue("finished", shadowOf(service).isJobFinished)
        return shadowOf(service).isRescheduleNeeded
    }

    @Test
    fun `the job sends what's left with the app closed, and asks for another try if it can't`() {
        closeWithOneUnsent()
        assertTrue("no signal: again later", runSendJob())
        assertEquals(emptyList<String>(), app.sent)

        app.online = true
        assertFalse("all sent", runSendJob())
        assertTrue(app.sent.single(), "\"count\":1," in app.sent.single())
        assertFalse(app.mound.unsent)
    }

    @Test
    fun `dimmed, the watch stays awake until a slow check has sent its pitches`() {
        closeWithOneUnsent()
        // Until the app's own retries are 30 s apart, so none sends it first.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(33))
        app.online = true
        app.slowMs = 8000
        app.mound.dimmed(true)
        app.tick()
        val awake = ShadowPowerManager.getLatestWakeLock()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12))
        assertEquals("heard, still sending", emptyList<String>(), app.sent)
        assertTrue(awake.isHeld)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertEquals(1, app.sent.size)
        assertFalse(awake.isHeld)
    }

    @Test
    fun `closed with pitches unsent, it sends them once there's a signal, and not if it's opened first`() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        link()
        val scenario = compose.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals("nothing waiting", 0, jobs.allPendingJobs.size)

        scenario.moveToState(Lifecycle.State.RESUMED)
        app.online = false
        tapStrike()
        scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue(
            jobs.allPendingJobs
                .single()
                .requiredNetwork!!
                .hasCapability(NET_CAPABILITY_INTERNET),
        )
        scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(0, jobs.allPendingJobs.size)
    }

    private val app = RuntimeEnvironment.getApplication() as OfflineApp
    private val onWatchFace
        get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { shadowOf(it).contentText }

    @Test
    fun `the count is on the watch face until it's taken away`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        tapStrike()
        assertEquals(listOf("1 pitch"), onWatchFace)
        app.watchFace.show(null, 0)
        assertEquals(emptyList<String>(), onWatchFace)
    }

    @Test
    fun `the watch face isn't told the same words twice, until its 6 hours need moving on`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val now = System.currentTimeMillis()
        val minute = 60 * 1000L

        /** Told [count], after the last telling was wiped: is it back? */
        fun told(
            count: String,
            at: Long,
        ): Boolean {
            app.getSystemService(NotificationManager::class.java).cancelAll()
            app.watchFace.show(count, at)
            return onWatchFace.isNotEmpty()
        }
        assertEquals(
            listOf(true, false, true, true),
            listOf(
                told("1 pitch", now),
                told("1 pitch", now + minute),
                told("2 pitches", now + 2 * minute),
                told(
                    "2 pitches",
                    now + 18 * minute,
                ),
            ),
        )
    }

    @Test
    fun `it asks to notify once, when there's a game to show`() {
        fun asked() = shadowOf(compose.activity).lastRequestedPermission?.requestedPermissions?.toList()
        tapStrike()
        assertEquals("not at the first open, nor between pitches", null, asked())
        compose.runOnUiThread {
            app.mound.openMenu()
            app.mound.choose(Row(Act.TURN, ""))
        }
        compose.waitForIdle()
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), asked())
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertEquals("never again", null, asked())
    }

    @Test
    fun `the watch face drops a game 6 hours after its last change, however often it's opened`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val hour = 60 * 60 * 1000L
        app.watchFace.show("#12: 18 of 85", System.currentTimeMillis() - 5 * hour)
        val left = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single().timeoutAfter
        assertTrue("$left", left in 1..hour)
        app.watchFace.show("#12: 18 of 85", System.currentTimeMillis() - 6 * hour)
        assertEquals(emptyList<String>(), onWatchFace)
    }

    @Test
    fun `counting works when notifications are refused`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        tapStrike()
        compose.onNodeWithText("1").assertExists()
        assertEquals(emptyList<String>(), onWatchFace)
    }
}

private fun WatchApp.attachForTest(like: android.content.Context) =
    android.content.ContextWrapper::class.java
        .getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        .apply { isAccessible = true }
        .invoke(this, like.applicationContext)
