package de.zeiterfassung

import de.zeiterfassung.shared.tr
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import de.zeiterfassung.data.LocalStore
import de.zeiterfassung.db.AppDb
import de.zeiterfassung.security.TokenStore
import de.zeiterfassung.shared.Countries
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.I18n
import de.zeiterfassung.shared.Region
import de.zeiterfassung.service.ShiftService
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.sync.SyncManager
import de.zeiterfassung.sync.SyncWorker
import de.zeiterfassung.widget.ShiftWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Orchestriert Aktionen: Jede Änderung geht ZUERST lokal in die DB, danach werden
 * Dienst, Widget und Sync angeschubsen. Wird von UI, Widget-Receiver und dem
 * Dienst selbst genutzt.
 */
class AppController(private val context: Context) {

    val db: AppDb = AppDb.build(context)
    val store: LocalStore = LocalStore(context, db)
    val tokenStore: TokenStore = TokenStore(context)
    val syncManager: SyncManager by lazy { SyncManager(store, db, tokenStore) }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ---------- Stempeln ----------

    fun clockIn() = scope.launch {
        cancelMissedNotification()
        store.clockIn() // SOFORT lokal speichern – Absturz/Neustart darf sie nicht verlieren
        startService()
        afterChange()
    }

    fun clockOut() = scope.launch {
        if (!store.clockOut()) return@launch // noch keine Minute: läuft weiter
        stopService()
        afterChange()
    }

    /** Verwirft die laufende Schicht (z. B. aus Versehen eingestempelt). */
    suspend fun discardRunning(): String? {
        val running = store.runningShift() ?: return tr("No shift is running.")
        store.deleteShift(running.id)
        stopService()
        afterChange()
        return null
    }

    fun togglePause() = scope.launch {
        store.togglePause()
        if (store.runningShift() != null) startService()
        afterChange()
    }

    /** Nachträgliche Änderung an einer Schicht; Fehlermeldung (deutsch) oder null. */
    suspend fun saveShiftManual(
        existing: Shift?,
        dateIso: String,
        startHHMM: String,
        endHHMM: String,
        pausen: List<de.zeiterfassung.data.PausenEingabe>,
        pauseOhneUhrzeitMinuten: Int,
        note: String,
        endNextDay: Boolean = false,
    ): String? {
        val error = store.saveManualShift(existing, dateIso, startHHMM, endHHMM, pausen, pauseOhneUhrzeitMinuten, note, endNextDay)
        if (error == null) {
            if (store.runningShift() != null) startService()
            afterChange()
        }
        return error
    }

    suspend fun deleteShift(id: String): String? {
        val running = store.runningShift()
        if (running != null && running.id == id) {
            store.clockOut() // erst beenden, dann löschen – nichts geht verloren
            stopService()
        }
        store.deleteShift(id)
        afterChange()
        return null
    }

    // ---------- Daten (Lohnregeln, Buchungen, Zahlungen, Einstellungen) ----------

    suspend fun savePayment(yearMonth: String, receivedCents: Long?, receivedDate: String?, note: String): String? {
        val error = store.savePayment(
            de.zeiterfassung.shared.MonthPayment(
                id = yearMonth,
                yearMonth = yearMonth,
                receivedCents = receivedCents,
                receivedDate = receivedDate,
                note = note,
            )
        )
        if (error == null) afterChange()
        return error
    }

    suspend fun saveAdjustment(dateIso: String, minutes: Long, note: String): String? {
        val error = store.saveAdjustment(
            de.zeiterfassung.shared.OvertimeAdjustment(
                id = java.util.UUID.randomUUID().toString(),
                date = dateIso,
                minutes = minutes,
                note = note,
            )
        )
        if (error == null) afterChange()
        return error
    }

    suspend fun deleteAdjustment(id: String): String? {
        store.deleteAdjustment(id)
        afterChange()
        return null
    }

    suspend fun saveWageRule(
        id: String?, validFrom: String, type: de.zeiterfassung.shared.WageType, amountCents: Long, capHours: Long, payout: de.zeiterfassung.shared.Payout,
    ): String? {
        val error = store.saveWageRule(
            de.zeiterfassung.shared.WageRule(
                // Only one rule can start on a day.
                id = id ?: store.datasetOnce().wages.firstOrNull { it.validFrom == validFrom }?.id ?: java.util.UUID.randomUUID().toString(),
                validFrom = validFrom,
                type = type,
                amountCents = amountCents,
                capMinutes = capHours * 60,
                payout = payout,
            )
        )
        if (error == null) afterChange()
        return error
    }

    suspend fun deleteWageRule(id: String): String? {
        store.deleteWageRule(id)
        afterChange()
        return null
    }

    suspend fun saveSettings(employerName: String, reminderHours: Int): String? {
        val current = store.datasetOnce().settings
        val error = store.saveSettings(current.copy(employerName = employerName.trim(), reminderHours = reminderHours))
        if (error == null) afterChange()
        return error
    }

    /**
     * The data as it is shown: missing country and currency filled in, paid holidays added.
     * Also switches language and formats. Never save this version, only the stored one.
     */
    fun present(ds: Dataset): Dataset {
        val s = Region.apply(ds, java.util.Locale.getDefault())
        val calc = de.zeiterfassung.shared.Calculator(java.time.ZoneId.systemDefault())
        return ds.copy(settings = s.copy(language = ds.settings.language)).withPaidHolidays(calc, System.currentTimeMillis())
    }

    /** Identifies the active language and formats. */
    fun formats(): String = I18n.language + "/" + Format.locale + "/" + Format.currency

    suspend fun saveRegion(language: String, country: String, region: String, currency: String, holidaysPaid: Boolean): String? {
        val current = store.datasetOnce().settings
        val error = store.saveSettings(
            current.copy(
                language = language, country = country, region = region, currency = currency,
                timeZone = java.time.ZoneId.systemDefault().id,
                // Closed months stay as they are.
                holidaysPaidFrom = if (!holidaysPaid) "" else current.holidaysPaidFrom.ifBlank {
                    java.time.LocalDate.now().withDayOfMonth(1).toString()
                },
            )
        )
        if (error == null) afterChange()
        return error
    }

    suspend fun saveSchedule(
        schedule: List<de.zeiterfassung.shared.WorkDay>,
        autoBreakMinutes: Int,
        autoBreakAfterMinutes: Int,
        missedReminder: Boolean,
    ): String? {
        val current = store.datasetOnce().settings
        val error = store.saveSettings(
            current.copy(
                schedule = schedule.sortedBy { it.day },
                autoBreakMinutes = autoBreakMinutes,
                autoBreakAfterMinutes = autoBreakAfterMinutes,
                missedShiftReminder = missedReminder,
            )
        )
        if (error == null) {
            afterChange()
            de.zeiterfassung.service.MissedShiftWorker.checkNow(context)
        }
        return error
    }

    // ---------- Krank / Urlaub / vergessene Schicht ----------

    /**
     * Trägt Krank, Urlaub oder Feiertag von [fromIso] bis [toIso] ein. Ein einzelner Tag gilt
     * immer; bei mehreren Tagen nur die Tage, an denen laut Plan gearbeitet wird
     * (ohne Plan: alle Tage außer den in dem Land üblichen freien Tagen). [minutesPerDay] null = Stunden laut Plan.
     * Ein vorhandener Eintrag am selben Tag wird ersetzt. Gibt Fehler oder null zurück.
     */
    suspend fun addAbsences(
        fromIso: String, toIso: String,
        kind: de.zeiterfassung.shared.AbsenceKind,
        minutesPerDay: Long?, note: String,
    ): String? {
        val from = runCatching { java.time.LocalDate.parse(fromIso.trim()) }.getOrNull() ?: return tr("Please enter a valid date.")
        val to = runCatching { java.time.LocalDate.parse(toIso.trim()) }.getOrNull() ?: from
        if (to.isBefore(from)) return tr("The end is before the start.")
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > 366) return tr("At most one year at a time.")
        val ds = store.datasetOnce()
        val calc = de.zeiterfassung.shared.Calculator(java.time.ZoneId.systemDefault())
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        val region = Region.resolve(ds, java.util.Locale.getDefault())
        val weekend = Countries[region.country]?.weekend ?: listOf(6, 7)
        // A paid holiday during a vacation counts as a holiday, not as a vacation day.
        val holidays = if (kind == de.zeiterfassung.shared.AbsenceKind.VACATION && ds.settings.holidaysPaidFrom.isNotBlank())
            Countries.holidays(region.country, region.region) else emptyMap()
        val chosen = if (days.size == 1) days else days.filter { d ->
            if (d in holidays) false
            else if (ds.settings.schedule.isEmpty()) d.dayOfWeek.value !in weekend
            else calc.scheduleFor(ds.settings, d) != null
        }
        if (chosen.isEmpty()) return tr("According to the work schedule, there is no working day in this period.")
        for (d in chosen) {
            val minutes = minutesPerDay ?: calc.scheduledMinutes(ds.settings, d).takeIf { it > 0 }
                ?: return tr("There is no work schedule for {0}. Please enter hours per day.", Format.date(d))
            ds.absences.filter { it.date == d.toString() }.forEach { store.deleteAbsence(it.id) }
            store.saveAbsence(
                de.zeiterfassung.shared.Absence(
                    id = java.util.UUID.randomUUID().toString(),
                    date = d.toString(), kind = kind, minutes = minutes, note = note.trim(),
                )
            )?.let { return it }
        }
        afterChange()
        cancelMissedNotification()
        return null
    }

    suspend fun deleteAbsence(id: String): String? {
        store.deleteAbsence(id)
        afterChange()
        return null
    }

    /**
     * „Standardzeit eintragen" für heute: Ist die geplante Schicht schon vorbei,
     * wird sie komplett nachgetragen (mit automatischer Pause). Läuft sie laut Plan
     * noch, gilt man ab dem geplanten Beginn als eingestempelt.
     */
    suspend fun fillStandardToday(): String? {
        val ds = store.datasetOnce()
        val zone = java.time.ZoneId.systemDefault()
        val calc = de.zeiterfassung.shared.Calculator(zone)
        val now = System.currentTimeMillis()
        val (start, end) = calc.scheduledRange(ds.settings, calc.dateOf(now))
            ?: return tr("There are no working hours scheduled for today.")
        if (store.runningShift() != null) return tr("A shift is already running.")
        val base = de.zeiterfassung.shared.Shift(
            id = java.util.UUID.randomUUID().toString(),
            start = start,
            end = if (now >= end) end else null,
            origin = de.zeiterfassung.shared.Origin.MANUAL,
            note = tr("Usual hours from the work schedule"),
        )
        val shift = calc.withAutoBreak(base, ds.settings)
        val error = store.saveShift(shift, validate = true)
        if (error == null) {
            if (shift.running) startService()
            afterChange()
            cancelMissedNotification()
        }
        return error
    }

    /** „Heute nicht nachfragen". */
    suspend fun dismissMissedToday() {
        store.setMissedDismissed(java.time.LocalDate.now().toString())
        cancelMissedNotification()
    }

    fun cancelMissedNotification() {
        androidx.core.app.NotificationManagerCompat.from(context)
            .cancel(de.zeiterfassung.service.MissedShiftWorker.NOTIFICATION_ID)
    }

    fun setAccent(accent: String) {
        scope.launch { tokenStore.setAccent(accent) }
    }

    fun setThemeMode(mode: String) {
        scope.launch { tokenStore.setThemeMode(mode) }
    }

    /**
     * Ändert Stempelzeiten einer Schicht (Einstempeln, Pause-Beginn, Pause-Ende,
     * Ausstempeln) auf neue Uhrzeiten am selben Tag. Alle Änderungen werden
     * zusammen geprüft und als eine neue Fassung gespeichert.
     * [StampChange.breakIndex] zählt nur die Pausen mit Uhrzeit. Fehlermeldung oder null.
     */
    suspend fun changeStamps(shiftId: String, changes: List<StampChange>): String? {
        var shift = store.datasetOnce().shifts.firstOrNull { it.id == shiftId } ?: return tr("Shift not found.")
        val zone = java.time.ZoneId.systemDefault()
        fun moved(old: Long, h: Int, m: Int): Long = java.time.Instant.ofEpochMilli(old).atZone(zone)
            .withHour(h).withMinute(m).withSecond(0).withNano(0).toInstant().toEpochMilli()
        val timed = shift.breaks.withIndex().filter { it.value.start != null }.map { it.index }
        for (c in changes) {
            shift = when (c.kind) {
                StampKind.START -> shift.copy(start = moved(shift.start, c.hour, c.minute))
                StampKind.END -> shift.copy(end = moved(shift.end ?: return tr("The shift is still running."), c.hour, c.minute))
                StampKind.BREAK_START, StampKind.BREAK_END -> {
                    val i = timed.getOrNull(c.breakIndex) ?: return tr("Break not found.")
                    shift.copy(breaks = shift.breaks.mapIndexed { j, b ->
                        when {
                            j != i -> b
                            c.kind == StampKind.BREAK_START -> b.copy(start = moved(b.start!!, c.hour, c.minute))
                            else -> b.copy(end = moved(b.end ?: return tr("The break is still running."), c.hour, c.minute))
                        }
                    })
                }
            }
        }
        val error = store.saveShift(shift, validate = true)
        if (error == null) afterChange()
        return error
    }

    /**
     * Löscht einen Arbeitsabschnitt: die Zeit zählt danach nicht mehr als Arbeit.
     * Erster Abschnitt: Beginn rückt ans Ende der ersten Pause. Letzter Abschnitt:
     * Ende rückt an den Beginn der letzten Pause (läuft er noch, ist die Schicht
     * damit beendet). Mittlerer Abschnitt: die beiden Pausen drumherum werden eine.
     * Ohne Pausen wird die ganze Schicht gelöscht. Grenzen über [StampKind] und die
     * Nummer unter den Pausen mit Uhrzeit; [bisKind] null heißt „läuft noch".
     */
    suspend fun deleteWorkSegment(
        shiftId: String,
        vonKind: StampKind, vonIndex: Int,
        bisKind: StampKind?, bisIndex: Int,
    ): String? {
        val shift = store.datasetOnce().shifts.firstOrNull { it.id == shiftId } ?: return tr("Shift not found.")
        val timed = shift.breaks.withIndex().filter { it.value.start != null }.map { it.index }
        fun real(i: Int) = timed.getOrNull(i)
        val updated = when {
            vonKind == StampKind.START && (bisKind == StampKind.END || bisKind == null) -> {
                store.deleteShift(shift.id)
                if (shift.running) stopService()
                afterChange()
                return null
            }
            vonKind == StampKind.START && bisKind == StampKind.BREAK_START -> {
                val i = real(bisIndex) ?: return tr("Break not found.")
                val b = shift.breaks[i]
                val e = b.end ?: return tr("The break is still running. Either continue working or delete the break.")
                shift.copy(start = e, breaks = shift.breaks.filterIndexed { j, _ -> j != i })
            }
            vonKind == StampKind.BREAK_END && (bisKind == StampKind.END || bisKind == null) -> {
                val i = real(vonIndex) ?: return tr("Break not found.")
                shift.copy(end = shift.breaks[i].start, breaks = shift.breaks.filterIndexed { j, _ -> j != i })
            }
            vonKind == StampKind.BREAK_END && bisKind == StampKind.BREAK_START -> {
                val i = real(vonIndex) ?: return tr("Break not found.")
                val k = real(bisIndex) ?: return tr("Break not found.")
                val merged = shift.breaks[i].copy(end = shift.breaks[k].end)
                shift.copy(breaks = shift.breaks.mapIndexedNotNull { j, b -> when (j) { i -> merged; k -> null; else -> b } })
            }
            else -> return tr("This segment cannot be deleted.")
        }
        // Bliebe weniger als 1 Minute übrig, ist die Schicht als Ganzes weg.
        val end = updated.end
        if (end != null && end - updated.start < de.zeiterfassung.shared.MIN_SHIFT_MILLIS) {
            store.deleteShift(shift.id)
            if (shift.running) stopService()
            afterChange()
            return null
        }
        val error = store.saveShift(updated, validate = true)
        if (error == null) {
            if (shift.running && !updated.running) stopService()
            afterChange()
        }
        return error
    }

    /** Löscht eine Pause mit Uhrzeit aus einer Schicht. */
    suspend fun deleteBreak(shiftId: String, breakIndex: Int): String? {
        val shift = store.datasetOnce().shifts.firstOrNull { it.id == shiftId } ?: return tr("Shift not found.")
        val i = shift.breaks.withIndex().filter { it.value.start != null }.getOrNull(breakIndex)?.index
            ?: return tr("Break not found.")
        val error = store.saveShift(shift.copy(breaks = shift.breaks.filterIndexed { j, _ -> j != i }), validate = true)
        if (error == null) afterChange()
        return error
    }

    // ---------- Server ----------

    suspend fun login(serverUrl: String, username: String, password: String): String? {
        val error = syncManager.login(serverUrl, username, password)
        if (error == null) syncNow()
        return error
    }

    /** New server address with the sign-in this phone already has. */
    suspend fun changeAddress(serverUrl: String): String? {
        val error = syncManager.changeAddress(serverUrl)
        if (error == null) syncNow()
        return error
    }

    fun syncNow() = SyncWorker.syncNow(context)

    /** Direkt (ohne Worker), z. B. für den "Jetzt synchronisieren"-Knopf mit Sofort-Feedback. */
    suspend fun syncDirect(): de.zeiterfassung.sync.SyncResult {
        val result = syncManager.syncOnce()
        runCatching { ShiftWidget().updateAll(context) }
        return result
    }

    // ---------- Interne Helfer ----------

    private fun startService() {
        ContextCompat.startForegroundService(context, Intent(context, ShiftService::class.java))
    }

    private fun stopService() {
        context.stopService(Intent(context, ShiftService::class.java))
    }

    /** Nach jeder Änderung: sofortiger Sync + Widget aktualisieren. */
    private fun afterChange() {
        syncNow()
        scope.launch { runCatching { ShiftWidget().updateAll(context) } }
    }

    /** Beim App-Start/Neustart: falls eine Schicht läuft, den Dienst wieder aufbauen. */
    fun resumeIfShiftRunning() = scope.launch {
        if (store.runningShift() != null) startService()
    }
}

/** Welche Stempelzeit einer Schicht gemeint ist. */
enum class StampKind { START, BREAK_START, BREAK_END, END }

/** Eine Stempelzeit, die auf [hour]:[minute] gesetzt werden soll. */
data class StampChange(val kind: StampKind, val breakIndex: Int, val hour: Int, val minute: Int)
