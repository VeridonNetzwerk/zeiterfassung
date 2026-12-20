package de.zeiterfassung.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import de.zeiterfassung.shared.SyncRecord
import kotlinx.coroutines.flow.Flow

/**
 * Ein Datensatz in der lokalen DB. Spiegelt [SyncRecord]: der eigentliche Inhalt liegt
 * als JSON in [dataJson], Metadaten (updated, deleted, Gerät, Sync-Revision) daneben.
 */
@Entity(tableName = "records", primaryKeys = ["type", "id"])
data class RecordEntity(
    val type: String,
    val id: String,
    val dataJson: String,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val device: String? = null,
    val syncedRev: Long = 0,
) {
    fun toSyncRecord(): SyncRecord = SyncRecord(
        type = type,
        id = id,
        data = runCatching { ZJsonHolder.parse(dataJson) }.getOrNull(),
        updatedAt = updatedAt,
        deleted = deleted,
        device = device,
        rev = syncedRev,
    )
}

/** Nicht gesyncte Änderungen. Wird nach dem Sync geleert. */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val autoId: Long = 0,
    val type: String,
    val id: String,
    val dataJson: String,
    val deleted: Boolean = false,
    val updatedAt: Long,
    val createdAt: Long,
)

/** Einzelne Schlüssel-Werte, z. B. lastRev und deviceName. */
@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

/**
 * Lokale Änderungs-Historie pro Schicht. Wird nur angehängt (nie geändert, nie gelöscht),
 * damit der Nachweis glaubwürdig bleibt.
 */
@Entity(tableName = "shift_history")
data class ShiftHistoryEntity(
    @PrimaryKey(autoGenerate = true) val autoId: Long = 0,
    val shiftId: String,
    val versionJson: String,
    val createdAt: Long,
    val device: String,
)

@Dao
interface RecordDao {
    @Query("SELECT * FROM records")
    fun observeAll(): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records")
    suspend fun getAll(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE type = :type AND id = :id")
    suspend fun get(type: String, id: String): RecordEntity?

    @Query("SELECT * FROM records WHERE type = :type AND deleted = 0")
    suspend fun getLive(type: String): List<RecordEntity>

    @Upsert
    suspend fun upsert(record: RecordEntity)

    @Query("DELETE FROM records WHERE type = :type AND id = :id")
    suspend fun delete(type: String, id: String)

    @Query("UPDATE records SET syncedRev = :rev WHERE type = :type AND id = :id")
    suspend fun markSynced(type: String, id: String, rev: Long)
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<OutboxEntity>>

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM outbox ORDER BY createdAt ASC")
    suspend fun getAll(): List<OutboxEntity>

    @Insert
    suspend fun insert(entry: OutboxEntity)

    @Query("DELETE FROM outbox WHERE autoId IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE `key` = :key")
    fun observeValue(key: String): Flow<String?>

    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun getValue(key: String): String?

    @Upsert
    suspend fun set(entry: MetaEntity)
}

@Dao
interface ShiftHistoryDao {
    @Query("SELECT * FROM shift_history WHERE shiftId = :shiftId ORDER BY createdAt ASC")
    fun observeForShift(shiftId: String): Flow<List<ShiftHistoryEntity>>

    @Query("SELECT * FROM shift_history WHERE shiftId = :shiftId ORDER BY createdAt ASC")
    suspend fun getForShift(shiftId: String): List<ShiftHistoryEntity>

    @Insert
    suspend fun insert(entry: ShiftHistoryEntity)
}