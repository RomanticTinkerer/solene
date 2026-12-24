package com.solene.app.ui.settings

import android.content.Context
import com.solene.app.data.backup.AutoBackupStore
import com.solene.app.data.backup.BackupCrypto
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.datastore.partnerHeadsUpDiscreet
import com.solene.app.data.datastore.partnerPeriodHeadsUp
import com.solene.app.data.partner.PartnerStore
import com.solene.app.domain.repository.CycleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** A whole backup, and how many logged days are in it. */
data class Backup(val json: String, val days: Int)

/** Builds the JSON backup from everything Solene has saved. */
class BackupMaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPrefs: UserPreferencesRepository,
    private val cycleRepository: CycleRepository,
    private val partnerStore: PartnerStore,
    private val autoBackupStore: AutoBackupStore,
    private val clock: Clock,
) {
    suspend fun make(): Backup {
        cycleRepository.updates.first()
        val profile = userPrefs.userProfile.first()
        val partner = partnerStore.settings.first()
        val days = cycleRepository.getLoggedDays()
        val json = buildJsonExport(
            days = days,
            pregnancies = userPrefs.realPregnancyRecords(),
            exportDate = LocalDate.now(clock),
            appVersion = context.appVersion(),
            contractionSessions = userPrefs.contractionSessions.first(),
            kickSessions = userPrefs.kickSessions.first(),
            appointments = userPrefs.appointments.first(),
            appointmentQuestions = userPrefs.appointmentQuestions.first(),
            displayName = profile.displayName,
            settings = buildBackupSettings(
                profile = profile,
                contractionAlertRule = userPrefs.contractionAlertRule.first(),
                partnerPeriodHeadsUp = context.partnerPeriodHeadsUp.first(),
                partnerHeadsUpDiscreet = context.partnerHeadsUpDiscreet.first(),
                role = partner.role,
                partnerOvernightSync = partner.overnight,
                autoBackup = autoBackupStore.settings.first(),
            ),
        )
        return Backup(json, days.size)
    }
}

/** [json] locked with [passphrase], or as it is without one. Throws when it can't be locked. */
internal suspend fun lockBackup(json: String, passphrase: String?): String =
    if (passphrase.isNullOrEmpty()) json else withContext(Dispatchers.Default) { BackupCrypto.encryptBackup(json, passphrase) }
