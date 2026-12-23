package com.solene.app.data.cycle

import android.content.Context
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "cycle_day")
data class CycleDayEntity(
    @PrimaryKey @ColumnInfo(name = "date") val date: String,
    @ColumnInfo(name = "json") val json: String,
)

@Dao
abstract class CycleDayDao {
    @Query("SELECT date, json FROM cycle_day ORDER BY date")
    abstract fun observe(): Flow<List<CycleDayEntity>>

    @Query("SELECT COUNT(*) FROM cycle_day")
    abstract suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(row: CycleDayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(rows: List<CycleDayEntity>)

    @Query("DELETE FROM cycle_day WHERE date = :date")
    abstract suspend fun delete(date: String)

    @Query("DELETE FROM cycle_day")
    abstract suspend fun deleteAll()

    @Transaction
    open suspend fun replaceAll(rows: List<CycleDayEntity>) {
        deleteAll()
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

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCycleDayStore(context: Context) : CycleDayStore {
    private val appContext = context.applicationContext
    private val gate = Mutex()
    @Volatile private var db: SoleneCycleDatabase? = null
    private val generation = MutableStateFlow(0)

    override val rows: Flow<List<CycleDayRow>> = generation.flatMapLatest {
        val open = db
        if (open == null) {
            flowOf(emptyList())
        } else {
            open.cycleDays().observe().map { list -> list.map { CycleDayRow(it.date, it.json) } }
        }
    }

    override suspend fun ensureOpen() {
        database()
    }

    override suspend fun replaceAll(rows: List<CycleDayRow>) {
        database().cycleDays().replaceAll(rows.map { CycleDayEntity(it.date, it.json) })
    }

    override suspend fun upsert(row: CycleDayRow) {
        database().cycleDays().upsert(CycleDayEntity(row.date, row.json))
    }

    override suspend fun delete(date: String) {
        database().cycleDays().delete(date)
    }

    override suspend fun count(): Int = database().cycleDays().count()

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
        db ?: SoleneCycleDatabase.create(appContext).also {
            db = it
            generation.value = generation.value + 1
        }
    }
}
