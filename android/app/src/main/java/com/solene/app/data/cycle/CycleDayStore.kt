package com.solene.app.data.cycle

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One stored day. [json] is the existing StoredCycleDay text, so new fields need no table change. */
data class CycleDayRow(val date: String, val json: String)

/** Where a test pretends the process died during the one-time copy out of DataStore. */
internal enum class CycleDayMigrationStop { AFTER_INSERT, AFTER_VERIFY, AFTER_MARK }

/**
 * Day logs. Production uses Room. Tests get [InMemoryCycleDayStore] unless they pass something else.
 * Null vs empty is not this type's job: an empty table is just no rows.
 */
interface CycleDayStore {
    val rows: Flow<List<CycleDayRow>>

    /** Opens the database if a later read needs rows that are already on disk. */
    suspend fun ensureOpen() {}

    suspend fun replaceAll(rows: List<CycleDayRow>)

    suspend fun upsert(row: CycleDayRow)

    suspend fun delete(date: String)

    suspend fun count(): Int

    /** Clears every row. Room also deletes the database file. */
    suspend fun wipe()
}

/** Process-local store. Each repository built without a store gets its own. */
class InMemoryCycleDayStore : CycleDayStore {
    private val state = MutableStateFlow<List<CycleDayRow>>(emptyList())
    override val rows: Flow<List<CycleDayRow>> = state.asStateFlow()

    override suspend fun replaceAll(rows: List<CycleDayRow>) {
        state.value = rows.sortedBy { it.date }
    }

    override suspend fun upsert(row: CycleDayRow) {
        state.value = (state.value.filterNot { it.date == row.date } + row).sortedBy { it.date }
    }

    override suspend fun delete(date: String) {
        state.value = state.value.filterNot { it.date == date }
    }

    override suspend fun count(): Int = state.value.size

    override suspend fun wipe() {
        state.value = emptyList()
    }
}
