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
                store.failed(settings, problem)
                if (store.settings.first().failures == FAILURES_BEFORE_NOTIFYING) {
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
        val saved = runCatching {
            val json = backupMaker.json()
            val content = backupContentHash(json)
            if (content == settings.lastContent && files.any { it.uri.toString() == settings.lastFile }) {
                store.succeeded(settings, settings.lastFile, content)
                return null
            }
            val name = autoBackupName(LocalDate.now())
            var file = write(folder, name, lockBackup(json, passphrase))
            // A second one on the same day takes the place of the first, but only if Solene made that one on this phone.
            val replaced = files.find { it.name == name && it.uri.toString() == settings.lastFile }
            if (replaced != null && delete(replaced.uri)) {
                file = runCatching { DocumentsContract.renameDocument(resolver, file, name) }.getOrNull() ?: file
            }
            store.succeeded(settings, file.toString(), content)
            userPrefs.markBackedUp()
            file
        }.getOrElse { return AutoBackupProblem.SAVING }
        // The backup is safe by now, so an old file that won't go away is no reason to complain.
        runCatching {
            val others = filesIn(folder).orEmpty().filter { it.uri != saved }
            val old = oldAutoBackups(others.map { it.name })
            others.filter { it.name in old }.forEach { delete(it.uri) }
        }
        return null
    }

    /** Throws when it can't be written, and takes the half file away again. */
    private suspend fun write(folder: Uri, name: String, text: String): Uri {
        val file = DocumentsContract.createDocument(resolver, folder.treeDocument(), "application/json", name)
            ?: error("No file")
        // If Android kills Solene while it writes, the next run finds the half file here.
        store.setUnfinishedFile(file)
        runCatching { writeText(context, file, text) }.onFailure {
            if (delete(file)) store.setUnfinishedFile(null)
            throw it
        }
        return file
    }

    private fun delete(file: Uri): Boolean = runCatching { DocumentsContract.deleteDocument(resolver, file) }.getOrDefault(false)

    private class FolderFile(val uri: Uri, val name: String)

    /** Null when the folder is gone. Some phones list a deleted folder as an empty one, so ask for the folder first. */
    private fun filesIn(folder: Uri): List<FolderFile>? {
        val there = resolver.query(folder.treeDocument(), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
        if (!there) return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        return resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            buildList {
                while (it.moveToNext()) {
                    add(FolderFile(DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0)), it.getString(1).orEmpty()))
                }
            }
        }
    }

    private companion object {
        const val FAILURES_BEFORE_NOTIFYING = 2
    }
}

private const val KEPT_FILES = 5
private val autoBackupFile = Regex("""solene-auto-\d{4}-\d{2}-\d{2}\.json""")

internal fun autoBackupName(date: LocalDate) = "solene-auto-$date.json"

/** Which of the [others] in the folder can go, next to the one just saved. Only ever files with Solene's own name. */
internal fun oldAutoBackups(others: List<String>): Set<String> =
    others.filter { autoBackupFile.matches(it) }.sortedDescending().drop(KEPT_FILES - 1).toSet()

/** The same for two backups with the same data in them. The date they were made on doesn't count. */
internal fun backupContentHash(json: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(json.replaceFirst(Regex(""""export_date":\s*"[^"]*""""), "").encodeToByteArray())
        .joinToString("") { "%02x".format(it) }
