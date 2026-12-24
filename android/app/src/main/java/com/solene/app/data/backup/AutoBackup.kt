package com.solene.app.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.partner.PartnerRole
import com.solene.app.data.partner.PartnerStore
import com.solene.app.notifications.ReminderNotifications
import com.solene.app.ui.settings.BackupMaker
import com.solene.app.ui.settings.lockBackup
import com.solene.app.ui.settings.writeText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Saves the same file as "Back up now" into the folder she picked, without asking. */
@Singleton
class AutoBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    val store: AutoBackupStore,
    private val backupMaker: BackupMaker,
    private val userPrefs: UserPreferencesRepository,
    private val partnerStore: PartnerStore,
    private val notifications: ReminderNotifications,
) {
    private val resolver = context.contentResolver
    private val oneAtATime = Mutex()

    /** Saves a backup if it's time for one. What goes wrong is kept in the store, for the settings to show. */
    suspend fun run() = oneAtATime.withLock {
        val settings = store.settings.first()
        if (!settings.isDue(LocalDate.now()) || !holdsHerRealData()) return@withLock
        // Stopping halfway would leave half a file.
        withContext(NonCancellable + Dispatchers.IO) {
            val problem = save(settings)
            if (problem == null) {
                notifications.cancelBackupFailed()
            } else {
                // On a phone that's completely full, not even the failure can be saved. Then she hears about it right away.
                val noted = runCatching { store.failed(settings, problem) }.isSuccess
                if (!noted || store.settings.first().failures == FAILURES_BEFORE_NOTIFYING) {
                    notifications.showBackupFailed(userPrefs.userProfile.first().discreetNotifications)
                }
            }
        }
    }

    private suspend fun holdsHerRealData(): Boolean =
        partnerStore.settings.first().role == PartnerRole.TRACKER &&
            !partnerStore.previewActive.first() &&
            !userPrefs.pregnancyPreviewOn.value &&
            userPrefs.userProfile.first().simulatedDate == null

    private suspend fun save(settings: AutoBackupSettings): AutoBackupProblem? {
        val folder = settings.folder?.toUri() ?: return AutoBackupProblem.FOLDER
        settings.unfinishedFile?.let { delete(it.toUri()) }
        val files = runCatching { filesIn(folder) }.getOrNull() ?: return AutoBackupProblem.FOLDER
        val passphrase = runCatching { store.passphrase(settings) }.getOrElse { return AutoBackupProblem.PASSPHRASE }
        runCatching {
            val backup = backupMaker.make()
            val content = backupContentHash(backup.json)
            if (content == settings.lastContent && settings.lastFile in files) {
                store.succeeded(settings, saved = null, content)
                return null
            }
            // If that name is taken, the folder makes it "… (1).json" and leaves the other file alone.
            val file = write(folder, "solene-auto-${LocalDate.now()}.json", lockBackup(backup.json, passphrase))
            store.succeeded(settings, SavedBackup(file.toString(), backup.days), content)
            userPrefs.markBackedUp()
        }.onFailure { return AutoBackupProblem.SAVING }
        // The backup is safe by now, so an old file that won't go away is no reason to complain.
        runCatching { deleteOldFiles(folder) }
        return null
    }

    /** Only looks at files this phone saved. Anything else in the folder could be all that's left of someone's data. */
    private suspend fun deleteOldFiles(folder: Uri) {
        val files = filesIn(folder) ?: return
        val old = oldBackups(store.settings.first().savedFiles.filter { it.uri in files })
        val deleted = old.filter { delete(it.uri.toUri()) }
        store.forgetFiles { it in deleted || (it.uri.startsWith("$folder/") && it.uri !in files) }
    }

    /** Throws when it can't be written, and takes the half file away again. */
    private suspend fun write(folder: Uri, name: String, text: String): Uri {
        val file = DocumentsContract.createDocument(resolver, folder.treeDocument(), "application/json", name)
            ?: error("No file")
        runCatching {
            // If Android kills Solene while it writes, the next run finds the half file here.
            store.setUnfinishedFile(file)
            writeText(context, file, text)
        }.onFailure {
            if (delete(file)) runCatching { store.setUnfinishedFile(null) }
            throw it
        }
        return file
    }

    private fun delete(file: Uri): Boolean = runCatching { DocumentsContract.deleteDocument(resolver, file) }.getOrDefault(false)

    /** Null when the folder is gone. Some phones list a deleted folder as an empty one, so ask for the folder first. */
    private fun filesIn(folder: Uri): Set<String>? {
        val there = resolver.query(folder.treeDocument(), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
        if (!there) return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        return resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use {
            buildSet {
                while (it.moveToNext()) add(DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0)).toString())
            }
        }
    }

    private companion object {
        const val FAILURES_BEFORE_NOTIFYING = 2
    }
}

private const val KEPT_FILES = 5

/**
 * Which of the [saved] files, oldest first, can go. The newest 5 stay, and so does the one with the most days in it.
 * If her days ever get lost on the phone, the backups after that hold almost nothing and mustn't push out the last good one.
 */
internal fun oldBackups(saved: List<SavedBackup>): List<SavedBackup> {
    val fullest = saved.asReversed().maxByOrNull { it.days }
    return saved.dropLast(KEPT_FILES).filter { it != fullest }
}

/** The same for two backups with the same data in them. The date they were made on doesn't count. */
internal fun backupContentHash(json: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(json.replaceFirst(Regex(""""export_date":\s*"[^"]*""""), "").encodeToByteArray())
        .joinToString("") { "%02x".format(it) }
