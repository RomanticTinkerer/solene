package com.solene.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.solene.app.data.applock.AppLockSession
import com.solene.app.data.applock.AppLockStore
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.soleneDataStore
import com.solene.app.navigation.SoleneNavGraph
import com.solene.app.navigation.SoleneRoutes
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.ui.components.LocalClock
import com.solene.app.ui.components.SoleneBottomNav
import com.solene.app.ui.components.SoleneTopBar
import com.solene.app.ui.lock.AppLockScreen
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

    /** Set when a reminder asks to open today's log; cleared once handled. */
    private var logTodayRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val userPrefsRepo = UserPreferencesRepository(applicationContext.soleneDataStore)
        val appLockStore = AppLockStore(applicationContext)
        if (savedInstanceState == null) logTodayRequested = intent.requestsLogToday()

        setContent {
            val hideAppContent by remember {
                userPrefsRepo.userProfile.map { it.hideAppContent }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = true)
            val allowScreenshots by remember {
                userPrefsRepo.userProfile.map { it.allowScreenshots }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = false)
            val appLock by remember { appLockStore.settings }.collectAsStateWithLifecycle(initialValue = null)
            val secure = blockScreenshots(hideAppContent, appLock?.enabled == true, allowScreenshots)
            LaunchedEffect(secure) {
                if (secure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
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
                // Hidden until the lock setting has loaded, and while locked.
                val hideContent = appLock == null || locked
                Box(if (hideContent) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier) {
                    CompositionLocalProvider(LocalClock provides clock) {
                        SoleneApp(
                            userPrefsRepo = userPrefsRepo,
                            clock = clock,
                            logTodayRequested = logTodayRequested,
                            onLogTodayHandled = { logTodayRequested = false },
                        )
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
        AppLockSession.onStop(SystemClock.elapsedRealtime())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.requestsLogToday()) logTodayRequested = true
    }
}

// The same scrims enableEdgeToEdge uses by default, for 3-button navigation on older Android.
private val LightNavScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkNavScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

private fun Intent?.requestsLogToday(): Boolean = this?.action == ReminderNotifications.ACTION_LOG_TODAY

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoleneApp(
    userPrefsRepo: UserPreferencesRepository,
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
    val scope = rememberCoroutineScope()

    // Don't render anything until we know the onboarding state
    if (isOnboardingCompleted == null) return

    val startDestination = if (isOnboardingCompleted == true) {
        SoleneRoutes.HOME
    } else {
        SoleneRoutes.ONBOARDING
    }

    // Hide shell chrome during onboarding
    val isOnboarding = currentRoute == SoleneRoutes.ONBOARDING
    val isSubScreen = currentRoute == SoleneRoutes.LOG ||
        currentRoute == SoleneRoutes.LIBRARY ||
        currentRoute == SoleneRoutes.ARTICLE ||
        currentRoute == SoleneRoutes.CONTRACTIONS ||
        currentRoute == SoleneRoutes.KICK_COUNTER ||
        currentRoute == SoleneRoutes.APPEARANCE

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val screenTitle = when (currentRoute) {
        SoleneRoutes.HOME -> "Solene"
        SoleneRoutes.CALENDAR -> "Calendar"
        SoleneRoutes.STATS -> "Statistics"
        SoleneRoutes.YOU -> "You"
        SoleneRoutes.SETTINGS -> "Settings"
        SoleneRoutes.LOG -> "Log day"
        SoleneRoutes.LIBRARY -> "Health Library"
        SoleneRoutes.ARTICLE -> "Article"
        SoleneRoutes.CONTRACTIONS -> "Contraction timer"
        SoleneRoutes.KICK_COUNTER -> "Kick counter"
        SoleneRoutes.APPEARANCE -> "Appearance"
        else -> "Solene"
    }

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
                )
            }
        },
        bottomBar = {
            if (!isOnboarding && !isSubScreen) {
                SoleneBottomNav(
                    currentRoute = currentRoute,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(SoleneRoutes.HOME) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            simulatedDate?.takeIf { !isOnboarding }?.let { date ->
                SimulatedDateBanner(
                    date = date,
                    onReset = { scope.launch { userPrefsRepo.updateSimulatedDate(null) } },
                )
            }
            SoleneNavGraph(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.weight(1f),
            )
        }

        // Must sit after the NavHost in this slot so its graph is set before navigating.
        LaunchedEffect(logTodayRequested) {
            if (!logTodayRequested) return@LaunchedEffect
            if (isOnboardingCompleted == true) {
                navController.navigate(SoleneRoutes.log(LocalDate.now(clock))) { launchSingleTop = true }
            }
            onLogTodayHandled()
        }
    }
}

@Composable
private fun SimulatedDateBanner(date: LocalDate, onReset: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Simulated date: ${date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onReset) { Text("Reset") }
        }
    }
}
