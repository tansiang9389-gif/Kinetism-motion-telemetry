package com.kinetism.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * One cached server row, stored as JSON. [kind] is the table, [rowKey] the row's
 * `client_id` (for device-created rows) or `id`. [pending] marks a local change the
 * server has not confirmed yet; a refresh never deletes pending rows.
 */
@Entity(
    tableName = "cached_rows",
    primaryKeys = ["kind", "rowKey"],
    indices = [Index(value = ["kind", "patientId", "sortKey"])],
)
data class CachedRow(
    val kind: String,
    val rowKey: String,
    val patientId: String?,
    val sortKey: String,
    val json: String,
    val pending: Boolean = false,
)

/** A queued upload. Processed strictly in order; [failed] items wait for a person. */
@Entity(tableName = "outbox")
data class OutboxItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val rowKey: String,
    val payload: String,
    val createdAtMillis: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
    val failed: Boolean = false,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cached_rows WHERE kind = :kind ORDER BY sortKey DESC")
    fun observe(kind: String): Flow<List<CachedRow>>

    @Query("SELECT * FROM cached_rows WHERE kind = :kind AND patientId = :patientId ORDER BY sortKey DESC")
    fun observeForPatient(
        kind: String,
        patientId: String,
    ): Flow<List<CachedRow>>

    @Query("SELECT * FROM cached_rows WHERE kind = :kind ORDER BY sortKey DESC")
    suspend fun all(kind: String): List<CachedRow>

    @Upsert
    suspend fun upsert(rows: List<CachedRow>)

    @Query("DELETE FROM cached_rows WHERE kind = :kind AND pending = 0")
    suspend fun deleteSynced(kind: String)

    @Query("UPDATE cached_rows SET pending = 0 WHERE kind = :kind AND rowKey = :rowKey")
    suspend fun markSynced(
        kind: String,
        rowKey: String,
    )

    @Query("DELETE FROM cached_rows WHERE pending = 0")
    suspend fun clearSynced()

    /** Server rows replace the synced cache of [kind]; pending local rows survive. */
    @Transaction
    suspend fun replace(
        kind: String,
        rows: List<CachedRow>,
    ) {
        deleteSynced(kind)
        upsert(rows)
    }
}

@Dao
interface OutboxDao {
    @Insert
    suspend fun insert(item: OutboxItem): Long

    @Query("SELECT * FROM outbox WHERE failed = 0 ORDER BY id ASC LIMIT 1")
    suspend fun next(): OutboxItem?

    @Query("SELECT * FROM outbox ORDER BY id ASC")
    fun observeAll(): Flow<List<OutboxItem>>

    @Update
    suspend fun update(item: OutboxItem)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE outbox SET failed = 0, lastError = NULL WHERE failed = 1")
    suspend fun retryFailed()

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int
}

@Database(entities = [CachedRow::class, OutboxItem::class], version = 1, exportSchema = true)
abstract class KinetismDatabase : RoomDatabase() {
    abstract fun cache(): CacheDao

    abstract fun outbox(): OutboxDao

    companion object {
        /** One database per login, so queued uploads are never sent under another person's account. */
        fun forUser(
            context: Context,
            userId: String,
        ): KinetismDatabase {
            val safe = userId.filter { it.isLetterOrDigit() || it == '-' }.take(64)
            return Room.databaseBuilder(context.applicationContext, KinetismDatabase::class.java, "kinetism-$safe.db").build()
        }

        /** The demo keeps nothing on disk. */
        fun inMemory(context: Context): KinetismDatabase = Room.inMemoryDatabaseBuilder(context.applicationContext, KinetismDatabase::class.java).build()
    }
}
