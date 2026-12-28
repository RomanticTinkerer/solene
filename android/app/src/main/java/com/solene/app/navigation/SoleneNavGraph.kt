package com.solene.app.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerSettings
import com.solene.app.ui.calendar.CalendarScreen
import com.solene.app.ui.home.HomeScreen
import com.solene.app.ui.library.ArticleScreen
import com.solene.app.ui.library.LibraryScreen
import com.solene.app.ui.log.DayLogScreen
import com.solene.app.ui.onboarding.OnboardingScreen
import com.solene.app.ui.partner.PartnerHomeScreen
import com.solene.app.ui.partner.PartnerFocus
import com.solene.app.ui.partner.PartnerScreen
import com.solene.app.ui.pregnancy.AppointmentsScreen
import com.solene.app.ui.pregnancy.BellyScreen
import com.solene.app.ui.pregnancy.ContractionTimerScreen
import com.solene.app.ui.pregnancy.KickCounterScreen
import com.solene.app.ui.pregnancy.PregnancyStartScreen
import com.solene.app.ui.settings.AppearanceScreen
import com.solene.app.ui.settings.SettingsPage
import com.solene.app.ui.settings.SettingsPageScreen
import com.solene.app.ui.settings.SettingsScreen
import com.solene.app.ui.stats.StatsScreen
import com.solene.app.ui.you.YouScreen
import java.time.LocalDate

/**
 * Solene navigation graph — five top-level tabs, onboarding, and the day log editor.
 */
object SoleneRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CALENDAR = "calendar"
    const val STATS = "stats"
    const val YOU = "you"
    const val SETTINGS = "settings"
    const val SETTINGS_PAGE_ARG = "page"
    const val SETTINGS_BIRTH_CONTROL_ARG = "birthControl"
    const val SETTINGS_PAGE = "settings/{$SETTINGS_PAGE_ARG}?$SETTINGS_BIRTH_CONTROL_ARG={$SETTINGS_BIRTH_CONTROL_ARG}"
    const val LOG_DATE_ARG = "date"
    const val LOG = "log/{$LOG_DATE_ARG}"
    const val LIBRARY = "library"
    const val ARTICLE_ID_ARG = "id"
    const val ARTICLE = "article/{$ARTICLE_ID_ARG}"
    const val CONTRACTIONS = "contractions"
    const val KICK_COUNTER = "kick_counter"
    const val BELLY = "belly"
    const val APPOINTMENTS = "appointments"
    const val PREGNANCY_START = "pregnancy_start"
    const val APPEARANCE = "appearance"
    const val PARTNER_FOCUS_ARG = "focus"
    const val PARTNER = "partner?$PARTNER_FOCUS_ARG={$PARTNER_FOCUS_ARG}"

    /** [birthControl] opens the page at its birth control part. */
    fun settingsPage(page: SettingsPage, birthControl: Boolean = false) =
        "settings/${page.name}?$SETTINGS_BIRTH_CONTROL_ARG=$birthControl"
    fun log(date: LocalDate) = "log/$date"
    fun article(id: String) = "article/${Uri.encode(id)}"
    fun partner(focus: PartnerFocus = PartnerFocus.NONE) = "partner?$PARTNER_FOCUS_ARG=${focus.name}"
}

/**
 * Opens the day log for [date], once. A log that's open for another day stays underneath with its edits.
 * Not launchSingleTop: that would keep the old day's screen and only swap the arguments.
 */
fun NavController.openLog(date: LocalDate) {
    val top = currentBackStackEntry
    val alreadyOpen = top?.destination?.route == SoleneRoutes.LOG &&
        top.arguments?.getString(SoleneRoutes.LOG_DATE_ARG) == date.toString()
    if (!alreadyOpen) navigate(SoleneRoutes.log(date))
}

/** The page a [SoleneRoutes.SETTINGS_PAGE] entry is about. */
fun NavBackStackEntry.settingsPage(): SettingsPage? =
    arguments?.getString(SoleneRoutes.SETTINGS_PAGE_ARG)?.let { name -> SettingsPage.entries.find { it.name == name } }

@Composable
fun SoleneNavGraph(
    navController: NavHostController,
    startDestination: String,
    partner: PartnerSettings,
    modifier: Modifier = Modifier,
) {
    fun openPartner(focus: PartnerFocus = PartnerFocus.NONE) {
        navController.navigate(SoleneRoutes.partner(focus)) { launchSingleTop = true }
    }
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        composable(SoleneRoutes.ONBOARDING) {
            OnboardingScreen(
                onComplete = { openPartnerAfter, startPregnancy ->
                    navController.navigate(SoleneRoutes.HOME) {
                        popUpTo(SoleneRoutes.ONBOARDING) { inclusive = true }
                    }
                    // Pairing on top, so its back arrow leads to the pregnancy start, which ends on Home.
                    if (startPregnancy) navController.navigate(SoleneRoutes.PREGNANCY_START)
                    if (openPartnerAfter) openPartner(PartnerFocus.PAIRING)
                },
            )
        }

        composable(SoleneRoutes.HOME) {
            if (partner.role == PartnerRole.PARTNER) {
                PartnerHomeScreen(onOpenPartner = ::openPartner)
            } else {
                HomeScreen(
                    onLogDay = navController::openLog,
                    onOpenKickCounter = { navController.navigate(SoleneRoutes.KICK_COUNTER) },
                    onOpenContractions = { navController.navigate(SoleneRoutes.CONTRACTIONS) },
                    onOpenBelly = { navController.navigate(SoleneRoutes.BELLY) },
                    onOpenAppointments = { navController.navigate(SoleneRoutes.APPOINTMENTS) },
                    onStartPregnancy = { navController.navigate(SoleneRoutes.PREGNANCY_START) },
                    sharedWith = partner.partnerLabel.takeIf { partner.paired },
                    onOpenPartner = { openPartner() },
                )
            }
        }

        composable(SoleneRoutes.CALENDAR) {
            CalendarScreen(
                onDayClick = navController::openLog,
            )
        }

        composable(
            route = SoleneRoutes.LOG,
            arguments = listOf(navArgument(SoleneRoutes.LOG_DATE_ARG) { type = NavType.StringType }),
        ) {
            DayLogScreen(
                onDone = { navController.popBackStack() },
            )
        }

        composable(SoleneRoutes.STATS) {
            StatsScreen()
        }

        composable(SoleneRoutes.YOU) {
            YouScreen(
                onOpenLibrary = { navController.navigate(SoleneRoutes.LIBRARY) },
                onOpenPartner = { openPartner() },
                onOpenAppointments = { navController.navigate(SoleneRoutes.APPOINTMENTS) },
                partnerMode = partner.role == PartnerRole.PARTNER,
            )
        }

        composable(SoleneRoutes.LIBRARY) {
            LibraryScreen(
                onArticleClick = { id -> navController.navigate(SoleneRoutes.article(id)) },
            )
        }

        composable(
            route = SoleneRoutes.ARTICLE,
            arguments = listOf(navArgument(SoleneRoutes.ARTICLE_ID_ARG) { type = NavType.StringType }),
        ) {
            ArticleScreen()
        }

        composable(SoleneRoutes.CONTRACTIONS) {
            ContractionTimerScreen()
        }

        composable(SoleneRoutes.KICK_COUNTER) {
            KickCounterScreen()
        }

        composable(SoleneRoutes.BELLY) {
            BellyScreen()
        }

        composable(SoleneRoutes.APPOINTMENTS) {
            AppointmentsScreen()
        }

        composable(SoleneRoutes.PREGNANCY_START) {
            PregnancyStartScreen(
                onDone = {
                    navController.navigate(SoleneRoutes.HOME) {
                        popUpTo(SoleneRoutes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(SoleneRoutes.SETTINGS) {
            SettingsScreen(
                partner = partner,
                onOpenPage = { navController.navigate(SoleneRoutes.settingsPage(it)) { launchSingleTop = true } },
                onOpenAppearance = { navController.navigate(SoleneRoutes.APPEARANCE) },
                onOpenPartner = { openPartner() },
            )
        }

        composable(
            route = SoleneRoutes.SETTINGS_PAGE,
            arguments = listOf(
                navArgument(SoleneRoutes.SETTINGS_PAGE_ARG) { type = NavType.StringType },
                navArgument(SoleneRoutes.SETTINGS_BIRTH_CONTROL_ARG) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            SettingsPageScreen(
                page = entry.settingsPage() ?: return@composable,
                focusBirthControl = entry.arguments?.getBoolean(SoleneRoutes.SETTINGS_BIRTH_CONTROL_ARG) == true,
                partnerMode = partner.role == PartnerRole.PARTNER,
                onStartPregnancy = { navController.navigate(SoleneRoutes.PREGNANCY_START) },
                // Not launchSingleTop: every page has the same route, so it would swap this one out.
                onOpenPage = { page ->
                    if (navController.currentBackStackEntry == entry) navController.navigate(SoleneRoutes.settingsPage(page))
                },
                onOpenBirthControl = {
                    if (navController.currentBackStackEntry == entry) {
                        navController.navigate(SoleneRoutes.settingsPage(SettingsPage.TRACKING, birthControl = true))
                    }
                },
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = SoleneRoutes.PARTNER,
            arguments = listOf(
                navArgument(SoleneRoutes.PARTNER_FOCUS_ARG) {
                    type = NavType.StringType
                    defaultValue = PartnerFocus.NONE.name
                },
            ),
        ) { backStackEntry ->
            PartnerScreen(
                focus = PartnerFocus.entries.find { it.name == backStackEntry.arguments?.getString(SoleneRoutes.PARTNER_FOCUS_ARG) }
                    ?: PartnerFocus.NONE,
            )
        }

        composable(SoleneRoutes.APPEARANCE) {
            AppearanceScreen()
        }
    }
}
