package com.kinetism.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import com.kinetism.app.settings.AppearancePrefs
import com.kinetism.app.settings.AppearanceStore
import com.kinetism.app.settings.EdgeLine
import com.kinetism.ui.theme.Appearance
import com.kinetism.ui.theme.Palettes
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** Black, White and Match phone: stored on the phone, applied from the first frame, and live. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as KinetismApplication

    /** The window colour and bar icons as onCreate leaves them, before any frame is drawn. */
    private var firstWindow: Int? = null
    private var firstLightBars: Boolean? = null

    private val recorder =
        object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPostCreated(
                activity: Activity,
                savedInstanceState: Bundle?,
            ) {
                if (firstWindow != null) return
                firstWindow = (activity.window.decorView.background as ColorDrawable).color
                firstLightBars = WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars
            }

            override fun onActivityCreated(
                activity: Activity,
                savedInstanceState: Bundle?,
            ) = Unit

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(
                activity: Activity,
                outState: Bundle,
            ) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        }

    private fun launch(): ActivityScenario<MainActivity> {
        app.registerActivityLifecycleCallbacks(recorder)
        return ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun stopRecording() {
        app.unregisterActivityLifecycleCallbacks(recorder)
    }

    /** The window behind the app and the top-left pixel of the first screen. */
    private fun shownBackground(scenario: ActivityScenario<MainActivity>): Pair<Int, Int> {
        compose.waitForIdle()
        var window = 0
        scenario.onActivity { window = (it.window.decorView.background as ColorDrawable).color }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        return window to bitmap.getPixel(2, 2)
    }

    @Test
    fun choicesSurviveANewStoreAndDamagedValuesFollowThePhone() {
        val context = RuntimeEnvironment.getApplication()
        val store = AppearanceStore(context)
        assertEquals(AppearancePrefs(), store.current(), "Match phone and no edge line by default")
        store.setAppearance(Appearance.WHITE)
        store.setEdgeLine(EdgeLine.LEFT)
        assertEquals(AppearancePrefs(Appearance.WHITE, EdgeLine.LEFT), AppearanceStore(context).current())
        context
            .getSharedPreferences(AppearanceStore.FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt("appearance", 3)
            .putString("edge_line", "diagonal")
            .commit()
        assertEquals(AppearancePrefs(), AppearanceStore(context).current(), "damaged values follow the phone, no line")
    }

    @Test
    fun whiteChosenOnADarkPhoneOpensWhite() {
        app.container.appearance.setAppearance(Appearance.WHITE)
        launch().use { scenario ->
            val white = Palettes.Light.canvas.toArgb()
            assertEquals(white, firstWindow, "White from the first frame, not the phone's black")
            assertEquals(true, firstLightBars, "dark bar icons on White from the first frame")
            assertEquals(white to white, shownBackground(scenario))
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-notnight-xxhdpi")
    fun blackChosenOnALightPhoneOpensBlackAndSwitchesLive() {
        app.container.appearance.setAppearance(Appearance.BLACK)
        launch().use { scenario ->
            val black = Palettes.Dark.canvas.toArgb()
            assertEquals(black, firstWindow, "Black from the first frame, not the phone's white")
            assertEquals(false, firstLightBars, "light bar icons on Black from the first frame")
            assertEquals(black to black, shownBackground(scenario))
            app.container.appearance.setAppearance(Appearance.WHITE)
            val white = Palettes.Light.canvas.toArgb()
            assertEquals(white to white, shownBackground(scenario), "a change in Settings applies at once")
        }
    }

    @Test
    fun matchPhoneFollowsADarkPhone() {
        launch().use { scenario ->
            val black = Palettes.Dark.canvas.toArgb()
            assertEquals(black, firstWindow)
            assertEquals(black to black, shownBackground(scenario))
        }
    }
}
