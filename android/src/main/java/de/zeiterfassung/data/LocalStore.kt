package de.zeiterfassung.data

import de.zeiterfassung.shared.tr
import android.content.Context
import de.zeiterfassung.db.AppDb
import de.zeiterfassung.db.MetaEntity
import de.zeiterfassung.db.OutboxEntity
import de.zeiterfassung.db.RecordEntity
import de.zeiterfassung.db.ShiftHistoryEntity
import de.zeiterfassung.db.ZJsonHolder
import de.zeiterfassung.security.TokenStore
import de.zeiterfassung.shared.Absence
import de.zeiterfassung.shared.AppSettings
import de.zeiterfassung.shared.Break
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.MonthPayment
import de.zeiterfassung.shared.OvertimeAdjustment
import de.zeiterfassung.shared.Origin
import de.zeiterfassung.shared.RecordTypes
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.shared.SyncRecord
import de.zeiterfassung.shared.WageRule
import de.zeiterfassung.shared.WageType
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Offline-first: Jede Änderung geht ZUERST in die lokale DB (records + outbox),
 * der Sync holt sie erst später zum Server. Vor jedem direkten Speichern einer
 * Schicht prüft [Calculator.validate]; Fehlermeldungen sind auf Deutsch.
 */
class LocalStore(private val context: Context, db: AppDb) {

    private val db = db
    private val tokenStore = TokenStore(context)
    private val zone: ZoneId = ZoneId.systemDefault()
    private val calc = Calculator(zone)

    private val records = db.recordDao()
    private val outbox = db.outboxDao()
    private val meta = db.metaDao()
    private val history = db.shiftHistoryDao()

    /** Alle Datensätze als Dataset für den Calculator. Gelöschte sind schon entfernt. */
    fun datasetFlow(): Flow<Dataset> =
        records.observeAll().map { Dataset.fromRecords(it.map { r -> r.toSyncRecord() }) }

    suspend fun datasetOnce(): Dataset =
        Dataset.fromRecords(records.getAll().map { it.toSyncRecord() })

    suspend fun datasetNow(): Dataset = datasetFlow().first()

    fun outboxCountFlow(): Flow<Int> = outbox.observeCount()

    suspend fun outboxEntries(): List<OutboxEntity> = outbox.getAll()

    /** Entfernt nur die angegebenen Outbox-Einträge – nie die ganze Tabelle. */
    suspend fun clearOutbox(ids: List<Long>) {
        if (ids.isNotEmpty()) outbox.deleteByIds(ids)
    }

    fun settingsFlow(): Flow<AppSettings> =
        datasetFlow().map { it.settings }

    fun historyFlow(shiftId: String): Flow<List<ShiftHistoryEntity>> = history.observeForShift(shiftId)

    // ---------- Meta (lastRev, deviceName) ----------

    suspend fun lastRev(): Long = meta.getValue("lastRev")?.toLongOrNull() ?: 0L

    suspend fun setLastRev(rev: Long) {
        meta.set(MetaEntity("lastRev", rev.toString()))
    }

    /** After a sign-in: compare everything with the server once instead of only the changes. */
    suspend fun fullSyncPending(): Boolean = meta.getValue("fullSync") == "1"

    suspend fun setFullSyncPending(pending: Boolean) {
        meta.set(MetaEntity("fullSync", if (pending) "1" else ""))
    }

    suspend fun lastSyncAt(): Long? = meta.getValue("lastSyncAt")?.toLongOrNull()

    fun lastSyncAtFlow(): Flow<String?> = meta.observeValue("lastSyncAt")

    fun lastSyncErrorFlow(): Flow<String?> = meta.observeValue("lastSyncError")

    suspend fun setLastSyncSuccess(at: Long) {
        meta.set(MetaEntity("lastSyncAt", at.toString()))
        meta.set(MetaEntity("lastSyncError", ""))
    }

    suspend fun setLastSyncError(message: String) {
        meta.set(MetaEntity("lastSyncError", message))
    }

    // ---------- Schichten ----------

    suspend fun runningShift(): Shift? =
        records.getLive(RecordTypes.SHIFT)
            .mapNotNull { decode<Shift>(it) }
            .firstOrNull { it.running }

    /** Stempelt ein: legt die laufende Schicht SOFORT lokal an. */
    suspend fun clockIn(): Shift {
        val now = System.currentTimeMillis()
        val shift = Shift(id = UUID.randomUUID().toString(), start = now, origin = Origin.LIVE)
        saveShift(shift, validate = true)
        return shift
    }

    suspend fun clockOut(): Boolean {
        val running = runningShift() ?: return false
        val now = System.currentTimeMillis()
        // Eine Schicht dauert mindestens 1 Minute; vorher wird nicht ausgestempelt.
        if (now - running.start < de.zeiterfassung.shared.MIN_SHIFT_MILLIS) return false
        // Keine Pause gestempelt: die automatische Pause laut Einstellung zählt.
        val ended = calc.withAutoBreak(running.copy(end = now), datasetOnce().settings)
        saveShift(ended, validate = false) // Ausstempeln lehnt nie ab
        return true
    }

    suspend fun togglePause(): Boolean {
        val running = runningShift() ?: return false
        val now = System.currentTimeMillis()
        val next = if (running.onBreak) {
            // Pause beenden
            val breaks = running.breaks.map {
                if (it.running) it.copy(end = now) else it
            }
            saveShift(running.copy(breaks = breaks), validate = false)
        } else {
            // Pause starten
            val breaks = running.breaks + Break(start = now)
            saveShift(running.copy(breaks = breaks), validate = false)
        }
        return next == null // saveShift gibt bei Erfolg null zurück
    }

    /**
     * Speichert eine Schicht (live oder nachgetragen). Gibt eine Fehlermeldung zurück
     * (deutsch) oder null bei Erfolg. Nachträgliche Änderungen an Beginn/Ende/Pausen
     * setzen editedAt und einen Eintrag in der lokalen Historie.
     */
    suspend fun saveShift(shift: Shift, validate: Boolean = true): String? {
        val dataset = datasetOnce()
        if (validate) {
            val error = calc.validate(shift, dataset.shifts, System.currentTimeMillis())
            if (error != null) return error
        }
        val existing = records.get(RecordTypes.SHIFT, shift.id)
        val old = existing?.let { decode<Shift>(it) }
        // Ein früheres „geändert am" bleibt erhalten.
        var updated = if (shift.editedAt == null && old?.editedAt != null) shift.copy(editedAt = old.editedAt) else shift
        // "Geändert" gilt, sobald Beginn, Ende oder Pausen nachträglich verändert werden.
        if (old != null && (old.start != shift.start || old.end != shift.end || old.breaks != shift.breaks)) {
            updated = shift.copy(editedAt = System.currentTimeMillis())
        }
        writeRecord(RecordTypes.SHIFT, updated.id, updated)
        if (old != null) {
            // Nur anhängend: jede Version wird festgehalten.
            history.insert(
                ShiftHistoryEntity(
                    shiftId = shift.id,
                    versionJson = ZJsonHolder.json.encodeToString(Shift.serializer(), shift),
                    createdAt = System.currentTimeMillis(),
                    device = tokenStore.deviceName(db),
                )
            )
        }
        return null
    }

    /** Nachträge-Formular: Datum + Uhrzeiten + Pausenminuten + Notiz. */
    suspend fun saveManualShift(
        existing: Shift?,
        dateIso: String,
        startHHMM: String,
        endHHMM: String,
        pausen: List<PausenEingabe>,
        pauseOhneUhrzeitMinuten: Int,
        note: String,
        endNextDay: Boolean = false,
    ): String? {
        val startMillis = parseDateTime(dateIso, startHHMM) ?: return tr("Please enter date and start.")
        // Schichten dürfen über Mitternacht gehen: [endNextDay] adds einen Tag zum Ende.
        val endMillis = if (endHHMM.isBlank()) null
            else parseDateTime(dateIso, endHHMM)?.let { if (endNextDay) it + 86_400_000L else it }
        if (endHHMM.isNotBlank() && endMillis == null) return tr("Please enter a valid end time.")
        val id = existing?.id ?: UUID.randomUUID().toString()
        // Pausen mit Uhrzeit. Liegt eine Uhrzeit vor dem Schichtbeginn, gehört sie
        // zum Folgetag (Schicht über Mitternacht).
        fun pausenZeit(hhmm: String): Long? =
            parseDateTime(dateIso, hhmm)?.let { if (it < startMillis) it + 86_400_000L else it }
        val breaks = mutableListOf<Break>()
        pausen.forEachIndexed { i, p ->
            if (p.von.isBlank() && p.bis.isBlank()) return@forEachIndexed
            val von = pausenZeit(p.von) ?: return tr("Break {0}: please enter a valid start time.", i + 1)
            val bis = pausenZeit(p.bis) ?: return tr("Break {0}: please enter a valid end time.", i + 1)
            breaks += Break(start = von, end = bis)
        }
        if (pauseOhneUhrzeitMinuten > 0) breaks += Break(minutes = pauseOhneUhrzeitMinuten)
        var shift = Shift(
            id = id,
            start = startMillis,
            end = endMillis,
            breaks = breaks,
            note = note,
            origin = existing?.origin ?: Origin.MANUAL,
            editedAt = existing?.editedAt,
        )
        // Neu nachgetragen und ohne Pause: automatische Pause laut Einstellung.
        if (existing == null) shift = calc.withAutoBreak(shift, datasetOnce().settings)
        return saveShift(shift, validate = true)
    }

    /** Weiches Löschen: Grabstein für den Sync, im Verlauf bleibt alles erhalten. */
    suspend fun deleteShift(id: String) {
        val tombstone = SyncRecord(
            type = RecordTypes.SHIFT,
            id = id,
            data = null,
            updatedAt = System.currentTimeMillis(),
            deleted = true,
            device = tokenStore.deviceName(db),
        )
        records.upsert(
            RecordEntity(
                type = RecordTypes.SHIFT,
                id = id,
                dataJson = records.get(RecordTypes.SHIFT, id)?.dataJson ?: "",
                updatedAt = tombstone.updatedAt,
                deleted = true,
                device = tombstone.device,
                syncedRev = records.get(RecordTypes.SHIFT, id)?.syncedRev ?: 0,
            )
        )
        outbox.insert(
            OutboxEntity(
                type = RecordTypes.SHIFT,
                id = id,
                dataJson = "",
                deleted = true,
                updatedAt = tombstone.updatedAt,
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    // ---------- Lohnregeln, Buchungen, Zahlungen, Einstellungen ----------

    suspend fun saveWageRule(rule: WageRule): String? {
        if (rule.validFrom.isBlank()) return tr("Please enter a valid-from date.")
        if (rule.amountCents < 0) return tr("The amount must not be negative.")
        if (rule.capMinutes <= 0) return tr("The limit must be greater than 0 hours.")
        writeRecord(RecordTypes.WAGE, rule.id, rule)
        return null
    }

    suspend fun deleteWageRule(id: String) = writeTombstone(RecordTypes.WAGE, id)

    suspend fun saveAdjustment(adj: OvertimeAdjustment): String? {
        if (adj.minutes == 0L) return tr("The hours must not be 0.")
        writeRecord(RecordTypes.ADJUSTMENT, adj.id, adj)
        return null
    }

    suspend fun deleteAdjustment(id: String) = writeTombstone(RecordTypes.ADJUSTMENT, id)

    suspend fun savePayment(payment: MonthPayment): String? {
        writeRecord(RecordTypes.PAYMENT, payment.yearMonth, payment)
        return null
    }

    suspend fun saveAbsence(absence: Absence): String? {
        if (runCatching { java.time.LocalDate.parse(absence.date) }.isFailure) return tr("Please enter a valid date.")
        if (absence.minutes < 0) return tr("The hours must not be negative.")
        writeRecord(RecordTypes.ABSENCE, absence.id, absence)
        return null
    }

    suspend fun deleteAbsence(id: String) = writeTombstone(RecordTypes.ABSENCE, id)

    /** „Heute nicht nachfragen": Datum (ISO), an dem die Frage nach der vergessenen Schicht weggeklickt wurde. */
    fun missedDismissedFlow(): Flow<String?> = meta.observeValue("missedDismissed")

    suspend fun missedDismissed(): String? = meta.getValue("missedDismissed")

    suspend fun setMissedDismissed(dateIso: String) {
        meta.set(MetaEntity("missedDismissed", dateIso))
    }

    suspend fun missedNotified(): String? = meta.getValue("missedNotified")

    suspend fun setMissedNotified(dateIso: String) {
        meta.set(MetaEntity("missedNotified", dateIso))
    }

    suspend fun saveSettings(settings: AppSettings): String? {
        writeRecord(RecordTypes.SETTINGS, settings.id, settings)
        return null
    }

    // ---------- Internes ----------

    private suspend fun writeRecord(type: String, id: String, obj: Any) {
        val now = System.currentTimeMillis()
        val json = when (type) {
            RecordTypes.SHIFT -> ZJsonHolder.json.encodeToString(Shift.serializer(), obj as Shift)
            RecordTypes.WAGE -> ZJsonHolder.json.encodeToString(WageRule.serializer(), obj as WageRule)
            RecordTypes.ADJUSTMENT -> ZJsonHolder.json.encodeToString(OvertimeAdjustment.serializer(), obj as OvertimeAdjustment)
            RecordTypes.PAYMENT -> ZJsonHolder.json.encodeToString(MonthPayment.serializer(), obj as MonthPayment)
            RecordTypes.ABSENCE -> ZJsonHolder.json.encodeToString(Absence.serializer(), obj as Absence)
            else -> ZJsonHolder.json.encodeToString(AppSettings.serializer(), obj as AppSettings)
        }
        val existing = records.get(type, id)
        records.upsert(
            RecordEntity(
                type = type,
                id = id,
                dataJson = json,
                updatedAt = now,
                deleted = false,
                device = tokenStore.deviceName(db),
                syncedRev = existing?.syncedRev ?: 0,
            )
        )
        outbox.insert(OutboxEntity(type = type, id = id, dataJson = json, updatedAt = now, createdAt = now))
    }

    private suspend fun writeTombstone(type: String, id: String) {
        val now = System.currentTimeMillis()
        val existing = records.get(type, id)
        records.upsert(
            RecordEntity(
                type = type,
                id = id,
                dataJson = existing?.dataJson ?: "",
                updatedAt = now,
                deleted = true,
                device = tokenStore.deviceName(db),
                syncedRev = existing?.syncedRev ?: 0,
            )
        )
        outbox.insert(OutboxEntity(type = type, id = id, dataJson = "", deleted = true, updatedAt = now, createdAt = now))
    }

    private inline fun <reified T> decode(entity: RecordEntity): T? =
        runCatching {
            ZJsonHolder.json.decodeFromJsonElement(
                kotlinx.serialization.serializer<T>(),
                ZJsonHolder.parse(entity.dataJson),
            )
        }.getOrNull()

    private fun parseDateTime(dateIso: String, timeHHMM: String): Long? {
        val d = runCatching { java.time.LocalDate.parse(dateIso.trim()) }.getOrNull() ?: return null
        val t = timeHHMM.trim().split(":")
        val hh = t.getOrNull(0)?.toIntOrNull() ?: return null
        val mm = t.getOrNull(1)?.toIntOrNull() ?: 0
        if (hh !in 0..23 || mm !in 0..59) return null
        return d.atTime(hh, mm).atZone(zone).toInstant().toEpochMilli()
    }

    // Helfer für die UI: Überstundenkonto und Woche
    suspend fun weekMinutes(now: Long): Long = calc.weekMinutes(datasetOnce(), now)

    fun formatMinutes(minutes: Long): String = Format.hm(minutes)

    fun wageTypeLabel(type: WageType): String =
        if (type == WageType.HOURLY) tr("Hourly wage") else tr("Monthly salary")
}

/** Eine Pause, wie sie im Dialog eingegeben wird: Uhrzeiten als "HH:MM". */
data class PausenEingabe(val von: String, val bis: String)
