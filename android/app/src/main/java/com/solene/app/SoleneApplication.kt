package com.solene.app

import android.app.Application
import com.solene.app.data.backup.AutoBackupJob
import com.solene.app.data.backup.AutoBackupStore
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerOvernight
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.repository.CycleRepository
import com.solene.app.notifications.ReminderScheduler
import com.solene.app.widget.CycleWidgetProvider
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Solene Application class — required for Hilt dependency injection.
 *
 * @HiltAndroidApp triggers Hilt's code generation, creating a base
 * class that serves as the application-level dependency container.
 */
@HiltAndroidApp
class SoleneApplication : Application() {

    @Inject
    lateinit var reminderScheduler: ReminderScheduler

    @Inject
    lateinit var userPrefs: UserPreferencesRepository

    @Inject
    lateinit var cycleRepository: CycleRepository

    @Inject
    lateinit var partnerStore: PartnerStore

    @Inject
    lateinit var autoBackupStore: AutoBackupStore

    override fun onCreate() {
        super.onCreate()
        reminderScheduler.start()
        // Waits while the data can't be opened, and then runs once it can.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // A pregnancy preview lasts until Solene closes. Kept any longer, the app would start up pregnant.
            userPrefs.endPregnancyPreview()
            userPrefs.sealPlainFiles()
        }
        // The saved setting decides the launcher icon, on start and whenever it changes.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            userPrefs.userProfile.map { it.plainAppIcon }.distinctUntilChanged()
                .collect { LauncherIcon.apply(this@SoleneApplication, it) }
        }
        // Keep home screen widgets up to date when day logs, discreet mode or partner state change.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            combine(
                cycleRepository.updates,
                partnerStore.settings.map { it.role to it.partnerName }.distinctUntilChanged(),
                partnerStore.latestSnapshot.distinctUntilChanged(),
            ) { _, _, _ -> }.collect {
                // A widget failure must not stop later updates.
                runCatching { CycleWidgetProvider.requestUpdate(this@SoleneApplication) }
            }
        }
        // Turning it off, a wipe and a restored backup all show up on this flow.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            autoBackupStore.settings.map { it.on }.distinctUntilChanged()
                .collect { runCatching { AutoBackupJob.apply(this@SoleneApplication, it) } }
        }
        // Pair, unpair, wipe and the overnight switch all show up on this flow.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            partnerStore.settings
                .map { Triple(it.paired, it.overnight, it.role) }
                .distinctUntilChanged()
                .collect { (paired, overnight, role) ->
                    runCatching { PartnerOvernight.apply(this@SoleneApplication, paired, overnight, role) }
                }
        }
    }
}
