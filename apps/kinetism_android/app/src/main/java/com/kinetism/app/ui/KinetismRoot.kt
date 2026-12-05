package com.kinetism.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.kinetism.app.AppContainer
import com.kinetism.app.AppSession
import com.kinetism.app.reports.ReportScreen
import com.kinetism.app.ui.auth.AuthFlow
import com.kinetism.app.ui.auth.ClaimInviteScreen
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.LocalDemo
import com.kinetism.app.ui.common.LocalEdgeLine
import com.kinetism.app.ui.common.LocalExitDemo
import com.kinetism.app.ui.games.PlayScreen
import com.kinetism.app.ui.nav.AssessRoute
import com.kinetism.app.ui.nav.ConfirmGradeRoute
import com.kinetism.app.ui.nav.ConnectSensorRoute
import com.kinetism.app.ui.nav.NewPatientRoute
import com.kinetism.app.ui.nav.NewPlanRoute
import com.kinetism.app.ui.nav.NotificationsRoute
import com.kinetism.app.ui.nav.PatientDetailRoute
import com.kinetism.app.ui.nav.PatientHomeRoute
import com.kinetism.app.ui.nav.PatientProgressRoute
import com.kinetism.app.ui.nav.PhysioHomeRoute
import com.kinetism.app.ui.nav.PlanReviewRoute
import com.kinetism.app.ui.nav.PlansRoute
import com.kinetism.app.ui.nav.PlayRoute
import com.kinetism.app.ui.nav.ProgressRoute
import com.kinetism.app.ui.nav.ReportRoute
import com.kinetism.app.ui.nav.SettingsRoute
import com.kinetism.app.ui.notifications.NotificationsScreen
import com.kinetism.app.ui.patient.PatientHomeScreen
import com.kinetism.app.ui.patient.PlansScreen
import com.kinetism.app.ui.physio.ConfirmGradeScreen
import com.kinetism.app.ui.physio.NewPatientScreen
import com.kinetism.app.ui.physio.NewPlanScreen
import com.kinetism.app.ui.physio.PatientDetailScreen
import com.kinetism.app.ui.physio.PhysioHomeScreen
import com.kinetism.app.ui.physio.PlanReviewScreen
import com.kinetism.app.ui.progress.ProgressScreen
import com.kinetism.app.ui.session.AssessScreen
import com.kinetism.app.ui.session.ConnectSensorScreen
import com.kinetism.app.ui.settings.SettingsScreen
import com.kinetism.data.backend.AuthState
import com.kinetism.data.model.PatientRow
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.LoadingBox
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.Tone
import kotlinx.coroutines.launch

/** Root: authentication, then the patient or physiotherapist app by role. */
@Composable
fun KinetismRoot(
    container: AppContainer,
    deepLink: String? = null,
    onDeepLinkHandled: () -> Unit = {},
) {
    val session by container.session.collectAsStateWithLifecycle()
    val auth by container.authState.collectAsStateWithLifecycle()
    val repository by container.repository.collectAsStateWithLifecycle()
    val inDemo by container.inDemo.collectAsStateWithLifecycle()

    CompositionLocalProvider(
        LocalDemo provides inDemo,
        LocalExitDemo provides if (inDemo) container::exitDemo else null,
    ) {
        val s = session
        when (val a = auth) {
            AuthState.Loading -> LoadingBox(text = "Starting Kinetism…")
            AuthState.SignedOut -> AuthFlow(backend = s?.backend, onStartDemo = container::startDemo)
            is AuthState.SignedIn -> {
                val repo = repository
                if (s == null || repo == null) {
                    LoadingBox()
                } else {
                    SignedIn(container, s, repo, a, DeepLink(deepLink, onDeepLinkHandled))
                }
            }
        }
    }
}

@Composable
private fun SignedIn(
    container: AppContainer,
    session: AppSession,
    repository: KinetismRepository,
    auth: AuthState.SignedIn,
    deepLink: DeepLink,
) {
    val scope = rememberCoroutineScope()
    var refreshed by remember(auth.userId) { mutableStateOf(false) }
    LaunchedEffect(auth.userId) {
        repository.refresh()
        refreshed = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        repository.startRealtime(auth.userId)
        // The first refresh runs in the LaunchedEffect above; later starts catch up.
        if (refreshed) scope.launch { repository.refresh() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { repository.stopRealtime() }

    val signOut: () -> Unit = {
        scope.launch {
            container.sensorHub.disconnect()
            if (session.isDemo) container.exitDemo() else session.signOut()
        }
    }
    val profile = auth.profile
    when {
        profile == null && !refreshed -> LoadingBox(text = "Loading your account…")
        profile == null ->
            KScaffold(title = "Kinetism") {
                Banner("Your account could not be loaded. Check the internet connection and try again.", tone = Tone.WARN)
                PrimaryButton("Try again", { scope.launch { repository.refresh() } })
                QuietButton("Sign out", signOut)
            }
        profile.isPhysio -> PhysioApp(PhysioDeps(container, session, repository, auth.userId, profile), signOut, deepLink)
        else -> {
            val own by repository.ownPatient(auth.userId).collectAsStateWithLifecycle(initialValue = null)
            val patient = own
            when {
                patient != null -> PatientApp(PatientDeps(container, session, repository, auth.userId, patient), signOut, deepLink)
                !refreshed -> LoadingBox(text = "Loading your plan…")
                else -> ClaimInviteScreen(repository, profile.fullName, signOut)
            }
        }
    }
}

@Composable
private fun PatientApp(
    deps: PatientDeps,
    signOut: () -> Unit,
    deepLink: DeepLink,
) {
    val nav = rememberNavController()
    val actions =
        remember(nav) {
            PatientNav(
                toConnectSensor = { nav.navigate(ConnectSensorRoute) { launchSingleTop = true } },
                toAssess = { nav.navigate(AssessRoute(it)) },
                toPlay = { nav.navigate(PlayRoute(it)) },
                toPlans = { nav.navigate(PlansRoute) { launchSingleTop = true } },
                toProgress = { nav.navigate(ProgressRoute) { launchSingleTop = true } },
                toNotifications = { nav.navigate(NotificationsRoute) { launchSingleTop = true } },
                toSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                toReport = { nav.navigate(ReportRoute(deps.patient.id)) },
                back = { nav.popBackStack() },
            )
        }
    LaunchedEffect(deepLink.target) {
        when (deepLink.target) {
            DEEP_LINK_PLANS -> actions.toPlans()
            DEEP_LINK_NOTIFICATIONS -> actions.toNotifications()
        }
        if (deepLink.target != null) deepLink.handled()
    }
    val appearance by deps.container.appearance.prefsFlow.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalEdgeLine provides appearance.edgeLine) {
        PatientNavHost(nav, deps, actions, signOut)
    }
}

@Composable
private fun PatientNavHost(
    nav: NavHostController,
    deps: PatientDeps,
    actions: PatientNav,
    signOut: () -> Unit,
) {
    NavHost(nav, startDestination = PatientHomeRoute) {
        composable<PatientHomeRoute> { PatientHomeScreen(deps, actions) }
        composable<ConnectSensorRoute> { ConnectSensorScreen(deps, onBack = actions.back, onConnected = actions.back) }
        composable<AssessRoute> { entry ->
            AssessScreen(deps, entry.toRoute<AssessRoute>().movement, onBack = actions.back, onConnectSensor = actions.toConnectSensor, onDone = actions.back)
        }
        composable<PlayRoute> { entry -> PlayScreen(deps, entry.toRoute<PlayRoute>().planItemId, onBack = actions.back, onConnectSensor = actions.toConnectSensor) }
        composable<PlansRoute> { PlansScreen(deps, onBack = actions.back, onPlay = actions.toPlay) }
        composable<ProgressRoute> { ProgressScreen(deps.repository, deps.patient, physioView = false, onBack = actions.back, onReport = actions.toReport) }
        composable<NotificationsRoute> { NotificationsScreen(deps.repository, onBack = actions.back, onOpenPlan = { actions.toPlans() }) }
        composable<SettingsRoute> { SettingsScreen(deps.container, deps.session, deps.repository, deps.patient, onBack = actions.back, onSignOut = signOut) }
        composable<ReportRoute> { entry -> ReportScreen(deps.repository, entry.toRoute<ReportRoute>().patientId, onBack = actions.back) }
    }
}

@Composable
private fun PhysioApp(
    deps: PhysioDeps,
    signOut: () -> Unit,
    deepLink: DeepLink,
) {
    val nav = rememberNavController()
    val actions =
        remember(nav) {
            PhysioNav(
                toPatient = { nav.navigate(PatientDetailRoute(it)) },
                toNewPatient = { nav.navigate(NewPatientRoute) },
                toConfirmGrade = { nav.navigate(ConfirmGradeRoute(it)) },
                toPlanReview = { nav.navigate(PlanReviewRoute(it)) },
                toNewPlan = { nav.navigate(NewPlanRoute(it)) },
                toProgress = { nav.navigate(PatientProgressRoute(it)) },
                toReport = { nav.navigate(ReportRoute(it)) },
                toNotifications = { nav.navigate(NotificationsRoute) { launchSingleTop = true } },
                toSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                back = { nav.popBackStack() },
            )
        }
    LaunchedEffect(deepLink.target) {
        if (deepLink.target == DEEP_LINK_NOTIFICATIONS || deepLink.target == DEEP_LINK_PLANS) actions.toNotifications()
        if (deepLink.target != null) deepLink.handled()
    }
    NavHost(nav, startDestination = PhysioHomeRoute) {
        composable<PhysioHomeRoute> { PhysioHomeScreen(deps, actions) }
        composable<PatientDetailRoute> { entry -> PatientDetailScreen(deps, entry.toRoute<PatientDetailRoute>().patientId, actions) }
        composable<ConfirmGradeRoute> { entry -> ConfirmGradeScreen(deps, entry.toRoute<ConfirmGradeRoute>().clientId, onBack = actions.back) }
        composable<PlanReviewRoute> { entry -> PlanReviewScreen(deps, entry.toRoute<PlanReviewRoute>().planId, onBack = actions.back) }
        composable<NewPlanRoute> { entry -> NewPlanScreen(deps, entry.toRoute<NewPlanRoute>().patientId, onBack = actions.back) }
        composable<NewPatientRoute> {
            NewPatientScreen(deps, onBack = actions.back, onCreated = { id ->
                nav.popBackStack()
                actions.toPatient(id)
            })
        }
        composable<PatientProgressRoute> { entry ->
            val id = entry.toRoute<PatientProgressRoute>().patientId
            val patient by deps.repository.patient(id).collectAsStateWithLifecycle(initialValue = null)
            patient?.let { p: PatientRow -> ProgressScreen(deps.repository, p, physioView = true, onBack = actions.back, onReport = { actions.toReport(id) }) }
        }
        composable<ReportRoute> { entry -> ReportScreen(deps.repository, entry.toRoute<ReportRoute>().patientId, onBack = actions.back) }
        composable<NotificationsRoute> {
            NotificationsScreen(deps.repository, onBack = actions.back, onOpenPlan = { planId -> actions.toPlanReview(planId) })
        }
        composable<SettingsRoute> { SettingsScreen(deps.container, deps.session, deps.repository, null, onBack = actions.back, onSignOut = signOut) }
    }
}

const val DEEP_LINK_PLANS = "plans"
const val DEEP_LINK_NOTIFICATIONS = "notifications"

/** A notification's link: followed once, then [handled] clears it so it never fires again. */
@Immutable
private class DeepLink(
    val target: String?,
    val handled: () -> Unit,
)
