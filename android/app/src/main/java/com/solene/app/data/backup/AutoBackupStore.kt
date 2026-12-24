package com.solene.app.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.solene.app.data.datastore.soleneDataStore
import com.solene.app.data.partner.KeystoreWrap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** Why the last automatic backup didn't work. */
enum class AutoBackupProblem { FOLDER, PASSPHRASE, SAVING }

/** A file this phone saved. The folder is part of [uri]. */
@Serializable
data class SavedBackup(val uri: String, val days: Int)

data class AutoBackupSettings(
    val on: Boolean = false,
    val weekly: Boolean = false,
    /** Null while it's on means it came from a restored backup, and this phone has no folder for it yet. */
    val folder: String? = null,
    val folderName: String = "",
    /** The passphrase, encrypted by a key in the Android Keystore. */
    val wrappedPassphrase: String? = null,
    /** The last day a backup was saved, or nothing had changed. */
    val checkedOn: LocalDate? = null,
    val lastFile: String? = null,
    /** What was in [lastFile], as a hash. */
    val lastContent: String? = null,
    /** Every backup this phone saved and hasn't deleted, oldest first, also in folders she used before. */
    val savedFiles: List<SavedBackup> = emptyList(),
    /** A file Solene started and didn't finish. */
    val unfinishedFile: String? = null,
    val lastProblem: AutoBackupProblem? = null,
    val failures: Int = 0,
) {
    val problem: AutoBackupProblem?
        get() = if (!on) null else lastProblem ?: AutoBackupProblem.FOLDER.takeIf { folder == null }

    /** Every day or every week, and again the next day after a failure. A clock set back can't put it off. */
    fun isDue(today: LocalDate): Boolean {
        if (!on) return false
        if (problem != null || checkedOn == null || today < checkedOn) return true
        return today >= checkedOn.plusDays(if (weekly) 7 else 1)
    }
}

/** The automatic backup's settings and how the last one went, in the shared solene_prefs store. */
@Singleton
class AutoBackupStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val dataStore = context.soleneDataStore
    private val keyWrap = KeystoreWrap("solene_auto_backup_wrap")

    val settings: Flow<AutoBackupSettings> = dataStore.data.map { prefs ->
        AutoBackupSettings(
            on = prefs[AUTO_BACKUP_ON] ?: false,
            weekly = prefs[AUTO_BACKUP_WEEKLY] ?: false,
            folder = prefs[FOLDER],
            folderName = prefs[FOLDER_NAME].orEmpty(),
            wrappedPassphrase = prefs[PASSPHRASE],
            checkedOn = prefs[CHECKED_ON]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            lastFile = prefs[LAST_FILE],
            lastContent = prefs[LAST_CONTENT],
            savedFiles = prefs.savedFiles(),
            unfinishedFile = prefs[UNFINISHED_FILE],
            lastProblem = AutoBackupProblem.entries.find { it.name == prefs[PROBLEM] },
            failures = prefs[FAILURES] ?: 0,
        )
    }

    suspend fun turnOn(folder: Uri, weekly: Boolean, passphrase: String) {
        val wrapped = wrap(passphrase)
        setFolder(folder) {
            it[AUTO_BACKUP_ON] = true
            it[AUTO_BACKUP_WEEKLY] = weekly
            it.setPassphrase(wrapped)
        }
    }

    suspend fun changeFolder(folder: Uri) = setFolder(folder) { }

    suspend fun setWeekly(weekly: Boolean) {
        dataStore.edit { it[AUTO_BACKUP_WEEKLY] = weekly }
    }

    /** Empty for none. The next backup is a new file, even when nothing else changed. */
    suspend fun setPassphrase(passphrase: String) {
        val wrapped = wrap(passphrase)
        dataStore.edit {
            it.setPassphrase(wrapped)
            it.remove(LAST_CONTENT)
            it.remove(CHECKED_ON)
        }
    }

    suspend fun turnOff() {
        dataStore.edit { prefs ->
            prefs[AUTO_BACKUP_ON] = false
            (FOLDER_KEYS + PASSPHRASE).forEach { prefs.remove(it) }
        }
        forgetAccess()
    }

    /** Gives the folder back and deletes the key. Also part of "Delete everything". */
    suspend fun forgetAccess() = withContext(Dispatchers.IO) {
        releaseFolders(except = null)
        keyWrap.delete()
    }

    /** Null without one. Throws when the key is gone. */
    suspend fun passphrase(settings: AutoBackupSettings): String? = settings.wrappedPassphrase?.let {
        withContext(Dispatchers.IO) { keyWrap.unwrap(Base64.getDecoder().decode(it)).decodeToString() }
    }

    suspend fun setUnfinishedFile(file: Uri?) {
        dataStore.edit {
            if (file == null || it[AUTO_BACKUP_ON] != true) it.remove(UNFINISHED_FILE) else it[UNFINISHED_FILE] = file.toString()
        }
    }

    /**
     * [saved] is the new file, or null when nothing had changed. [used] is what the backup ran with: if she
     * changed the folder or passphrase meanwhile, this result isn't news.
     */
    suspend fun succeeded(used: AutoBackupSettings, saved: SavedBackup?, content: String) {
        dataStore.edit {
            if (!it.stillUses(used)) return@edit
            it[CHECKED_ON] = LocalDate.now().toString()
            if (saved != null) {
                it[LAST_CONTENT] = content
                it[LAST_FILE] = saved.uri
                it[SAVED_FILES] = Json.encodeToString(it.savedFiles() + saved)
            }
            it.remove(UNFINISHED_FILE)
            it.remove(PROBLEM)
            it.remove(FAILURES)
        }
    }

    suspend fun failed(used: AutoBackupSettings, problem: AutoBackupProblem) {
        dataStore.edit {
            if (!it.stillUses(used)) return@edit
            it[PROBLEM] = problem.name
            it[FAILURES] = (it[FAILURES] ?: 0) + 1
        }
    }

    /** Drops the files that [isGone] says are deleted. */
    suspend fun forgetFiles(isGone: (SavedBackup) -> Boolean) {
        dataStore.edit { it[SAVED_FILES] = Json.encodeToString(it.savedFiles().filterNot(isGone)) }
    }

    private fun Preferences.savedFiles(): List<SavedBackup> =
        get(SAVED_FILES)?.let { runCatching { Json.decodeFromString<List<SavedBackup>>(it) }.getOrNull() }.orEmpty()

    private suspend fun setFolder(folder: Uri, alsoSet: (MutablePreferences) -> Unit) {
        val name = withContext(Dispatchers.IO) {
            // If Android won't let Solene keep the folder, the first backup finds out and says so.
            runCatching { context.contentResolver.takePersistableUriPermission(folder, FOLDER_ACCESS) }
            releaseFolders(except = folder)
            runCatching { folderName(folder) }.getOrNull()
        }
        dataStore.edit { prefs ->
            FOLDER_KEYS.forEach { prefs.remove(it) }
            prefs[FOLDER] = folder.toString()
            prefs[FOLDER_NAME] = name.orEmpty()
            alsoSet(prefs)
        }
    }

    private fun folderName(folder: Uri): String? = context.contentResolver.query(
        folder.treeDocument(), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null,
    )?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** Folders are the only thing Solene ever keeps a permission for. */
    private fun releaseFolders(except: Uri?) {
        context.contentResolver.persistedUriPermissions.filter { it.uri != except }.forEach {
            runCatching { context.contentResolver.releasePersistableUriPermission(it.uri, FOLDER_ACCESS) }
        }
    }

    private suspend fun wrap(passphrase: String): String? {
        if (passphrase.isEmpty()) return null
        return withContext(Dispatchers.IO) { Base64.getEncoder().encodeToString(keyWrap.wrap(passphrase.encodeToByteArray())) }
    }

    private fun MutablePreferences.setPassphrase(wrapped: String?) {
        if (wrapped == null) remove(PASSPHRASE) else set(PASSPHRASE, wrapped)
    }

    private fun MutablePreferences.stillUses(used: AutoBackupSettings) =
        get(AUTO_BACKUP_ON) == true && get(FOLDER) == used.folder && get(PASSPHRASE) == used.wrappedPassphrase

    private companion object {
        const val FOLDER_ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val FOLDER = stringPreferencesKey("auto_backup_folder")
        val FOLDER_NAME = stringPreferencesKey("auto_backup_folder_name")
        val PASSPHRASE = stringPreferencesKey("auto_backup_passphrase_wrapped")
        val CHECKED_ON = stringPreferencesKey("auto_backup_checked_on")
        val LAST_FILE = stringPreferencesKey("auto_backup_last_file")
        val LAST_CONTENT = stringPreferencesKey("auto_backup_last_content")
        val SAVED_FILES = stringPreferencesKey("auto_backup_saved_files")
        val UNFINISHED_FILE = stringPreferencesKey("auto_backup_unfinished_file")
        val PROBLEM = stringPreferencesKey("auto_backup_problem")
        val FAILURES = intPreferencesKey("auto_backup_failures")

        /** Everything that is about one folder. Not [SAVED_FILES], so coming back to a folder still tidies it up. */
        val FOLDER_KEYS = listOf(
            FOLDER, FOLDER_NAME, CHECKED_ON, LAST_FILE, LAST_CONTENT, UNFINISHED_FILE, PROBLEM, FAILURES,
        )
    }
}

/** These two are also in the backup itself. The folder and the passphrase stay on the phone. */
internal val AUTO_BACKUP_ON = booleanPreferencesKey("auto_backup_on")
internal val AUTO_BACKUP_WEEKLY = booleanPreferencesKey("auto_backup_weekly")

/** The folder itself, from what the folder picker returns. */
internal fun Uri.treeDocument(): Uri =
    DocumentsContract.buildDocumentUriUsingTree(this, DocumentsContract.getTreeDocumentId(this))
