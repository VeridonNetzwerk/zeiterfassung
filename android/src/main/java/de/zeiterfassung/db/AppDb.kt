package de.zeiterfassung.db

import androidx.room.Database
import androidx.room.RoomDatabase
import kotlinx.serialization.json.Json

/** JSON-Instanz mit der gemeinsamen Konfiguration aus shared (ZJson). */
object ZJsonHolder {
    val json: Json = de.zeiterfassung.shared.ZJson
    fun parse(s: String) = json.parseToJsonElement(s)
}

@Database(
    entities = [
        RecordEntity::class,
        OutboxEntity::class,
        MetaEntity::class,
        ShiftHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDb : RoomDatabase() {
    abstract fun recordDao(): RecordDao
    abstract fun outboxDao(): OutboxDao
    abstract fun metaDao(): MetaDao
    abstract fun shiftHistoryDao(): ShiftHistoryDao

    companion object {
        fun build(context: android.content.Context): AppDb =
            androidx.room.Room.databaseBuilder(context, AppDb::class.java, "zeiterfassung.db").build()
    }
}