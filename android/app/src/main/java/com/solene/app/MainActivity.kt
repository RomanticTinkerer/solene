package com.solene.app

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.crypto.dataLock
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerCrypto
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.data.partner.PartnerSync
import com.solene.app.navigation.SoleneNavGraph
import com.solene.app.navigation.SoleneRoutes
import com.solene.app.navigation.openLog
import com.solene.app.navigation.settingsPage
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.ui.components.LocalClock
import com.solene.app.ui.components.SoleneBottomNav
import com.solene.app.ui.components.SoleneNavRail
import com.solene.app.ui.components.SoleneTopBar
import com.solene.app.ui.components.bottomNavItems
import com.solene.app.ui.partner.PartnerInbox
import com.solene.app.ui.lock.AppLockScreen
import com.solene.app.ui.lock.DataLockedScreen
import com.solene.app.ui.settings.RestoredRemindersPrompt
import com.solene.app.ui.theme.SoleneTheme
import com.solene.app.ui.theme.isDark
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/**
 * Single-activity architecture for Solene.
 *
 * On first launch, displays the onboarding flow.
 * After completion, shows the main app with Scaffold,
 * CenterAlignedTopAppBar, NavHost, and 5-tab NavigationBar.
 */
@AndroidEntryPoint
// FragmentActivity because BiometricPrompt needs one.
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var clock: Clock

    @Inject
    lateinit var partnerStore: PartnerStore

    @Inject
    lateinit var userPrefsRepo: UserPreferencesRepository

    @Inject
    lateinit var partnerSync: PartnerSync

    /** Set when a reminder asks to open today's log; cleared once handled. */
    private var logTodayRequested by mutableStateOf(false)

    /** Held until the app lock is unlocked so shared codes can't run behind the lock screen. */
    private var pendingPartnerCode by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appLockStore = AppLockStore(applicationContext)
        val dataLock = applicationContext.dataLock
        if (savedInstanceState == null) {
            // Something in the background may have hit a key that needed a moment. Try again before showing the message.
            dataLock.retry()
            logTodayRequested = intent.requestsLogToday()
            takeSharedText(intent)
        } else {
            logTodayRequested = savedInstanceState.getBoolean(STATE_LOG_TODAY_REQUESTED, false)
            pendingPartnerCode = savedInstanceState.getString(STATE_PENDING_PARTNER_CODE)
        }

        setContent {
            // The data can't be opened: a message instead of the app. Everything behind it waits for "Try again".
            val dataStuck by dataLock.stuck.collectAsStateWithLifecycle()
            if (dataStuck) {
                SoleneTheme {
                    DataLockedScreen(
                        onTryAgain = dataLock::retry,
                        // Deletes everything, the Keystore key included, and closes the app.
                        onStartOver = { getSystemService(ActivityManager::class.java).clearApplicationUserData() },
                    )
                }
                return@setContent
            }
            val secure by remember {
                userPrefsRepo.userProfile.map { it.blockScreenshots }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = true)
            val appLock by remember { appLockStore.settings }.collectAsStateWithLifecycle(initialValue = null)
            LaunchedEffect(secure) {
                if (secure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Hiding the Recents preview doesn't block screenshots, so app lock can hide it on Android 13+.
            val hideRecents = secure || appLock?.enabled == true
            LaunchedEffect(hideRecents) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!hideRecents)
            }

            LaunchedEffect(appLock) {
                appLock?.let { AppLockSession.relockAfterMs = it.relockSeconds * 1_000L }
            }
            val locked = appLock?.enabled == true && !AppLockSession.unlocked

            // Null until loaded, so the theme doesn't fade in from the defaults at every launch.
            val appearance = remember {
                userPrefsRepo.userProfile.map { it.appearance }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null).value ?: return@setContent
            val dark = appearance.isDark()
            // Bar icons follow the app's own light or dark choice, not only the system's.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LightNavScrim, DarkNavScrim) { dark },
                )
            }

            SoleneTheme(appearance, dark) {
                // Until the lock setting has loaded, and while locked, the app isn't composed at all.
                // Its dialogs are windows of their own, so drawing something over it can't cover them.
                val hideContent = appLock == null || locked
                LifecycleStartEffect(hideContent) {
                    if (!hideContent) partnerSync.start()
                    onStopOrDispose { partnerSync.stop() }
                }
                LaunchedEffect(pendingPartnerCode, hideContent) {
                    if (!hideContent && pendingPartnerCode != null) {
                        PartnerInbox.pending = pendingPartnerCode
                        pendingPartnerCode = null
                    }
                }
                // Brings people back to the same screen, scroll position and dialog after unlocking.
                val savedApp = rememberSaveableStateHolder()
                if (!hideContent) {
                    savedApp.SaveableStateProvider("app") {
                        CompositionLocalProvider(LocalClock provides clock) {
                            SoleneApp(
                                userPrefsRepo = userPrefsRepo,
                                partnerStore = partnerStore,
                                clock = clock,
                                logTodayRequested = logTodayRequested,
                                onLogTodayHandled = { logTodayRequested = false },
                            )
                        }
                    }
                }
                if (locked) AppLockScreen(this, appLockStore, useBiometric = appLock?.biometric == true)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLockSession.onStart(SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        super.onStop()
        // Turning the phone isn't leaving the app.
        if (!isChangingConfigurations) AppLockSession.onStop(SystemClock.elapsedRealtime())
        partnerSync.stop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LOG_TODAY_REQUESTED, logTodayRequested)
        outState.putString(STATE_PENDING_PARTNER_CODE, pendingPartnerCode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.requestsLogToday()) logTodayRequested = true
        takeSharedText(intent)
    }

    /** Text shared in from another app: a partner code waits for the Partner screen, anything else says so like Paste does. */
    private fun takeSharedText(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        // Only the code is kept, never the shared text, which can be as long as a book. The Partner screen checks the code.
        val code = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(PartnerCrypto::findCode)
        if (code != null) {
            pendingPartnerCode = code
        } else {
            Toast.makeText(this, R.string.partner_not_a_code, Toast.LENGTH_LONG).show()
        }
    }
}

private const val STATE_LOG_TODAY_REQUESTED = "log_today_requested"
private const val STATE_PENDING_PARTNER_CODE = "pending_partner_code"

// The same scrims enableEdgeToEdge uses by default, for 3-button navigation on older Android.
private val LightNavScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkNavScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

private val TRACKER_ONLY_ROUTES = setOf(
    SoleneRoutes.CALENDAR,
    SoleneRoutes.STATS,
    SoleneRoutes.LOG,
    SoleneRoutes.CONTRACTIONS,
    SoleneRoutes.KICK_COUNTER,
    SoleneRoutes.BELLY,
    SoleneRoutes.APPOINTMENTS,
    SoleneRoutes.PREGNANCY_START,
)

private fun Intent?.requestsLogToday(): Boolean = this?.action == ReminderNotifications.ACTION_LOG_TODAY

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoleneApp(
    userPrefsRepo: UserPreferencesRepository,
    partnerStore: PartnerStore,
    clock: Clock,
    logTodayRequested: Boolean,
    onLogTodayHandled: () -> Unit,
) {
    val navController: NavHostController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // Observe onboarding completion state
    val isOnboardingCompleted by userPrefsRepo.isOnboardingCompleted
        .collectAsStateWithLifecycle(initialValue = null)
    val simulatedDate by remember { userPrefsRepo.userProfile.map { it.simulatedDate } }
        .collectAsStateWithLifecycle(initialValue = null)
    val partner by remember { partnerStore.settings }.collectAsStateWithLifecycle(initialValue = null)
    val pregnancyPreviewOn by userPrefsRepo.pregnancyPreviewOn.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Don't render anything until we know the onboarding state and the role
    if (isOnboardingCompleted == null) return
    val partnerSettings = partner ?: return
    val partnerMode = partnerSettings.role == PartnerRole.PARTNER

    // Kept fixed once chosen so finishing onboarding doesn't rebuild NavHost and drop Partner.
    val startDestination = rememberSaveable {
        if (isOnboardingCompleted == true) SoleneRoutes.HOME else SoleneRoutes.ONBOARDING
    }

    // Hide shell chrome during onboarding
    val isOnboarding = currentRoute == SoleneRoutes.ONBOARDING ||
        (currentRoute == null && startDestination == SoleneRoutes.ONBOARDING)
    val isSubScreen = currentRoute == SoleneRoutes.LOG ||
        currentRoute == SoleneRoutes.LIBRARY ||
        currentRoute == SoleneRoutes.ARTICLE ||
        currentRoute == SoleneRoutes.CONTRACTIONS ||
        currentRoute == SoleneRoutes.KICK_COUNTER ||
        currentRoute == SoleneRoutes.BELLY ||
        currentRoute == SoleneRoutes.APPOINTMENTS ||
        currentRoute == SoleneRoutes.PREGNANCY_START ||
        currentRoute == SoleneRoutes.SETTINGS_PAGE ||
        currentRoute == SoleneRoutes.APPEARANCE ||
        currentRoute == SoleneRoutes.PARTNER

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // A low window, like a phone on its side: the tabs go to a rail on the left and the title gets small.
    val lowWindow = LocalConfiguration.current.screenHeightDp < 480
    val navItems = if (partnerMode) {
        // Partner mode has no logging of its own, so no calendar or stats.
        bottomNavItems.filter { it.route != SoleneRoutes.CALENDAR && it.route != SoleneRoutes.STATS }
    } else {
        bottomNavItems
    }
    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(SoleneRoutes.HOME) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
    val showTabs = !isOnboarding && !isSubScreen

    val screenTitle = stringResource(
        when (currentRoute) {
            SoleneRoutes.HOME -> R.string.nav_title_solene
            SoleneRoutes.CALENDAR -> R.string.nav_title_calendar
            SoleneRoutes.STATS -> R.string.nav_title_statistics
            SoleneRoutes.YOU -> R.string.nav_title_you
            SoleneRoutes.SETTINGS -> R.string.nav_title_settings
            SoleneRoutes.SETTINGS_PAGE -> navBackStackEntry?.settingsPage()?.title ?: R.string.nav_title_settings
            SoleneRoutes.LOG -> R.string.nav_title_log
            SoleneRoutes.LIBRARY -> R.string.nav_title_library
            SoleneRoutes.ARTICLE -> R.string.nav_title_article
            SoleneRoutes.CONTRACTIONS -> R.string.nav_title_contractions
            SoleneRoutes.KICK_COUNTER -> R.string.nav_title_kicks
            SoleneRoutes.BELLY -> R.string.nav_title_belly
            SoleneRoutes.APPOINTMENTS -> R.string.nav_title_appointments
            SoleneRoutes.PREGNANCY_START -> R.string.nav_title_pregnancy
            SoleneRoutes.APPEARANCE -> R.string.nav_title_appearance
            SoleneRoutes.PARTNER -> R.string.nav_title_partner
            else -> R.string.nav_title_solene
        },
    )

    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (!isOnboarding) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                else Modifier
            ),
        topBar = {
            if (!isOnboarding) {
                SoleneTopBar(
                    title = screenTitle,
                    showBack = isSubScreen,
                    // Through the dispatcher so the day log can ask before dropping edits.
                    onBackClick = { backDispatcher?.onBackPressed() },
                    scrollBehavior = scrollBehavior,
                    compact = lowWindow,
                )
            }
        },
        bottomBar = {
            if (showTabs && !lowWindow) {
                SoleneBottomNav(currentRoute = currentRoute, items = navItems, onNavigate = navigateToTab)
            }
        },
    ) { innerPadding ->
        Row(modifier = Modifier.padding(innerPadding)) {
            if (showTabs && lowWindow) {
                SoleneNavRail(currentRoute = currentRoute, items = navItems, onNavigate = navigateToTab)
            }
            Column(modifier = Modifier.weight(1f)) {
                simulatedDate?.takeIf { !isOnboarding }?.let { date ->
                    DevBanner(
                        text = stringResource(
                            R.string.nav_simulated_date,
                            date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                        ),
                        action = stringResource(R.string.nav_reset),
                        onAction = { scope.launch { userPrefsRepo.updateSimulatedDate(null) } },
                    )
                }
                if (pregnancyPreviewOn && !isOnboarding) {
                    DevBanner(
                        text = stringResource(R.string.nav_pregnancy_preview),
                        action = stringResource(R.string.nav_end_preview),
                        onAction = { scope.launch { userPrefsRepo.endPregnancyPreview() } },
                    )
                }
                SoleneNavGraph(
                    navController = navController,
                    startDestination = startDestination,
                    partner = partnerSettings,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        RestoredRemindersPrompt()
        // Must sit after the NavHost in this slot so its graph is set before navigating.
        LaunchedEffect(isOnboardingCompleted) {
            if (isOnboardingCompleted == false && navController.currentDestination?.route != SoleneRoutes.ONBOARDING) {
                navController.navigate(SoleneRoutes.ONBOARDING) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
        LaunchedEffect(partnerMode, currentRoute) {
            if (partnerMode && currentRoute in TRACKER_ONLY_ROUTES) {
                navController.navigate(SoleneRoutes.HOME) {
                    popUpTo(SoleneRoutes.HOME) { inclusive = false }
                    launchSingleTop = true
                }
            }
        }
        LaunchedEffect(logTodayRequested) {
            if (!logTodayRequested) return@LaunchedEffect
            if (isOnboardingCompleted == true && !partnerMode) {
                navController.openLog(LocalDate.now(clock))
            }
            onLogTodayHandled()
        }
        LaunchedEffect(PartnerInbox.pending, isOnboardingCompleted) {
            if (PartnerInbox.pending != null && isOnboardingCompleted == true) {
                navController.navigate(SoleneRoutes.partner()) { launchSingleTop = true }
            }
        }
    }
}

@Composable
private fun DevBanner(text: String, action: String, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}
