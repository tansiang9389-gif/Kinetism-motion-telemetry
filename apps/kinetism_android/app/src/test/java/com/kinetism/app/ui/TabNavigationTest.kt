package com.kinetism.app.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kinetism.app.ui.nav.NotificationsRoute
import com.kinetism.app.ui.nav.PatientDetailRoute
import com.kinetism.app.ui.nav.PatientHomeRoute
import com.kinetism.app.ui.nav.PhysioHomeRoute
import com.kinetism.app.ui.nav.PlanReviewRoute
import com.kinetism.app.ui.nav.PlansRoute
import com.kinetism.app.ui.nav.PlayRoute
import com.kinetism.app.ui.nav.ProgressRoute
import com.kinetism.app.ui.nav.SettingsRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * A tab switch always lands on that tab's page, also from a screen opened from a tab (a link in
 * Notifications, a notification while a plan review is open), and a tab never brings back a
 * screen that was left.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TabNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private fun patientHost() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = PatientHomeRoute) {
                composable<PatientHomeRoute> {}
                composable<PlansRoute> {}
                composable<ProgressRoute> {}
                composable<SettingsRoute> {}
                composable<NotificationsRoute> {}
                composable<PlayRoute> {}
            }
        }
        compose.waitForIdle()
    }

    private fun physioHost() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = PhysioHomeRoute) {
                composable<PhysioHomeRoute> {}
                composable<NotificationsRoute> {}
                composable<SettingsRoute> {}
                composable<PatientDetailRoute> {}
                composable<PlanReviewRoute> {}
            }
        }
        compose.waitForIdle()
    }

    private fun step(action: NavHostController.() -> Unit) = compose.runOnIdle { nav.action() }

    private fun patientTabShown(): String? = compose.runOnIdle { patientTab(nav.currentDestination) }

    private fun physioTabShown(): String? = compose.runOnIdle { physioTab(nav.currentDestination) }

    @Test
    fun aPlanCardInNotificationsOpensExercisesAndTodayStaysToday() {
        patientHost()
        step { navigate(NotificationsRoute) }
        step { switchTab(PlansRoute, ::patientTab) }
        assertEquals(TAB_EXERCISES, patientTabShown())
        step { switchTab(PatientHomeRoute, ::patientTab) }
        assertEquals(TAB_TODAY, patientTabShown(), "the Today tab shows Today, not the notifications left behind")
    }

    @Test
    fun aPlanCardOverTheExercisesTabStillOpensItsPage() {
        patientHost()
        step { switchTab(PlansRoute, ::patientTab) }
        // A notification opened on top of the Exercises tab, then its plan card.
        step { navigate(NotificationsRoute) }
        step { switchTab(PlansRoute, ::patientTab) }
        assertEquals(TAB_EXERCISES, patientTabShown())
        step { popBackStack() }
        assertEquals(TAB_TODAY, patientTabShown(), "Back from a tab leads to the first")
    }

    @Test
    fun switchingTabsKeepsTabPagesButNotTheScreensOpenedFromThem() {
        patientHost()
        step { switchTab(ProgressRoute, ::patientTab) }
        step { switchTab(PlansRoute, ::patientTab) }
        step { navigate(PlayRoute("item")) }
        step { switchTab(ProgressRoute, ::patientTab) }
        assertEquals(TAB_PROGRESS, patientTabShown())
        step { switchTab(PlansRoute, ::patientTab) }
        assertEquals(TAB_EXERCISES, patientTabShown(), "the game opened from Exercises closed when the tab changed")
    }

    @Test
    fun aNotificationOpensTheInboxPageOverAnOpenPlanReview() {
        physioHost()
        step { switchTab(NotificationsRoute, ::physioTab) }
        step { navigate(PlanReviewRoute("plan-1")) }
        step { switchTab(NotificationsRoute, ::physioTab) }
        assertEquals(TAB_INBOX, physioTabShown())
    }

    @Test
    fun aNotificationOverAPatientOpensTheInboxAndPatientsStaysTheList() {
        physioHost()
        step { navigate(PatientDetailRoute("patient-1")) }
        step { switchTab(NotificationsRoute, ::physioTab) }
        assertEquals(TAB_INBOX, physioTabShown())
        step { switchTab(PhysioHomeRoute, ::physioTab) }
        assertEquals(TAB_PATIENTS, physioTabShown())
    }
}
