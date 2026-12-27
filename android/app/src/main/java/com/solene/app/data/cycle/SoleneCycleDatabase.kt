package com.solene.app.data.cycle

import android.content.Context
import com.solene.app.data.crypto.DataLock
import com.solene.app.data.crypto.dataLock
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.logging.Level
import java.util.logging.Logger

/** One logged day. The date is only inside [sealedDay], so the table doesn't say which days were logged. */
@Entity(tableName = "cycle_day")
class CycleDayEntity(
    /** HMAC of the date, so the same day always lands on the same row. */
    @PrimaryKey @ColumnInfo(name = "date_id") val dateId: String,
    /** The date and the day's json, sealed with [DataLock]. */
    @ColumnInfo(name = "sealed_day", typeAffinity = ColumnInfo.BLOB) val sealedDay: ByteArray,
)

@Dao
abstract class CycleDayDao {
    @Query("SELECT date_id, sealed_day FROM cycle_day")
    abstract fun observe(): Flow<List<CycleDayEntity>>

    @Query("SELECT date_id, sealed_day FROM cycle_day")
    abstract suspend fun all(): List<CycleDayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(row: CycleDayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(rows: List<CycleDayEntity>)

    @Query("DELETE FROM cycle_day WHERE date_id = :dateId")
    abstract suspend fun delete(dateId: String)

    @Query("DELETE FROM cycle_day")
    abstract suspend fun deleteAll()

    @Query("DELETE FROM cycle_day WHERE date_id NOT IN (:keep)")
    abstract suspend fun deleteAllExcept(keep: List<String>)

    @Transaction
    open suspend fun replaceAll(rows: List<CycleDayEntity>, keep: List<String>) {
        deleteAllExcept(keep)
        if (rows.isNotEmpty()) upsertAll(rows)
    }
}

@Database(entities = [CycleDayEntity::class], version = 1, exportSchema = true)
abstract class SoleneCycleDatabase : RoomDatabase() {
    abstract fun cycleDays(): CycleDayDao

    companion object {
        const val NAME = "solene_cycle_days.db"

        fun create(context: Context): SoleneCycleDatabase =
            Room.databaseBuilder(context, SoleneCycleDatabase::class.java, NAME).build()
    }
}

/** Day logs in Room, each row sealed. Above this nothing changes: rows come out plain and sorted by date. */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomCycleDayStore(context: Context) : CycleDayStore {
    private val appContext = context.applicationContext
    private val lock = appContext.dataLock
    private val gate = Mutex()
    @Volatile private var db: SoleneCycleDatabase? = null
    private val generation = MutableStateFlow(0)

    override val rows: Flow<List<CycleDayRow>> = generation.flatMapLatest {
        val open = db
        if (open == null) {
            flowOf(emptyList())
        } else {
            // Opened off the main thread, then sorted, since the table can't sort by a sealed date.
            open.cycleDays().observe().map { list -> opened(lock.keys(), list).sortedBy { it.date } }.flowOn(Dispatchers.Default)
        }
    }

    override suspend fun ensureOpen() {
        database()
    }

    override suspend fun replaceAll(rows: List<CycleDayRow>) {
        val dao = database().cycleDays()
        val keys = lock.keys()
        val existing = dao.all()
        val (sealed, keep) = withContext(Dispatchers.Default) {
            // A row that can't be opened with a working key stays in the table, it's never deleted unseen.
            val unreadable = mutableListOf<String>()
            val unchanged = HashMap<CycleDayRow, CycleDayEntity>()
            existing.forEach { entity -> openOne(keys, entity)?.let { unchanged[it] = entity } ?: unreadable.add(entity.dateId) }
            // Most saves change one day of the whole list, so only that one is sealed again.
            rows.map { unchanged[it] ?: seal(keys, it) } to unreadable
        }
        dao.replaceAll(sealed, keep)
    }

    override suspend fun upsert(row: CycleDayRow) {
        val dao = database().cycleDays()
        val keys = lock.keys()
        dao.upsert(withContext(Dispatchers.Default) { seal(keys, row) })
    }

    override suspend fun delete(date: String) {
        val dao = database().cycleDays()
        dao.delete(DataLock.rowId(lock.keys(), date))
    }

    /** Rows that open. One that doesn't isn't a day she can see, so the copy check after a migration leaves it out. */
    override suspend fun count(): Int {
        val dao = database().cycleDays()
        val keys = lock.keys()
        val all = dao.all()
        return withContext(Dispatchers.Default) { opened(keys, all).size }
    }

    override suspend fun wipe() {
        gate.withLock {
            val current = db
            if (current != null) runCatching { current.cycleDays().deleteAll() }
            db = null
            generation.value = generation.value + 1
            if (current != null) runCatching { current.close() }
            // Still inside the lock. A reader that opens the database before this would keep writing to the deleted file.
            withContext(Dispatchers.IO) { appContext.deleteDatabase(SoleneCycleDatabase.NAME) }
        }
    }

    private suspend fun database(): SoleneCycleDatabase = gate.withLock {
        db ?: run {
            // The key goes on disk before the database file does. A database without a key file means the key is gone.
            lock.keys()
            SoleneCycleDatabase.create(appContext).also {
                db = it
                generation.value = generation.value + 1
            }
        }
    }

    internal companion object {
        private val logger = Logger.getLogger("RoomCycleDayStore")

        fun seal(keys: DataLock.Keys, row: CycleDayRow) = CycleDayEntity(
            dateId = DataLock.rowId(keys, row.date),
            sealedDay = DataLock.seal(keys.data, "${row.date}\n${row.json}".encodeToByteArray()),
        )

        /** Skips a row that doesn't open, so one damaged day doesn't hide the rest. */
        fun opened(keys: DataLock.Keys, rows: List<CycleDayEntity>): List<CycleDayRow> = rows.mapNotNull { openOne(keys, it) }

        fun openOne(keys: DataLock.Keys, row: CycleDayEntity): CycleDayRow? = runCatching {
            val text = DataLock.open(keys.data, row.sealedDay).decodeToString()
            val split = text.indexOf('\n')
            check(split > 0)
            CycleDayRow(text.substring(0, split), text.substring(split + 1))
        }.onFailure { logger.log(Level.WARNING, "A day log row can't be opened, leaving it in place", it) }.getOrNull()
    }
}
