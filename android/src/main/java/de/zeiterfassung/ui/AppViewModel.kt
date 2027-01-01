package de.zeiterfassung.ui

import de.zeiterfassung.shared.tr
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.zeiterfassung.App
import de.zeiterfassung.AppController
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.shared.WageType
import de.zeiterfassung.sync.SyncResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Alles, was die UI gleichzeitig anzeigen braucht. */
data class UiState(
    /** False until the database has been read for the first time. */
    val loaded: Boolean = false,
    /** Fresh install: nothing recorded and no country chosen yet. */
    val needsSetup: Boolean = false,
    /** Changes with language, country or currency; the activity then restarts. */
    val formats: String = "",
    val dataset: Dataset = Dataset(),
    val outboxCount: Int = 0,
    val lastSyncAt: Long? = null,
    val lastSyncError: String? = null,
    val serverUrl: String = "",
    /** Akzentfarbe: id aus AKZENTE oder "dynamisch". */
    val accent: String = "gruen",
    val loggedIn: Boolean = false,
    /** "system", "hell" oder "dunkel". */
    val themeMode: String = "system",
    /** Datum (ISO), an dem „Heute nicht nachfragen" gewählt wurde. */
    val missedDismissed: String? = null,
)

/** Zwischenhalter: combine unterstützt max. 5 direkte Flow-Parameter. */
private data class SyncMeta(
    val dataset: Dataset,
    val outboxCount: Int,
    val lastSyncAt: String?,
    val lastError: String?,
    val serverUrl: String,
)

private data class Anzeige(val accent: String, val loggedIn: Boolean, val themeMode: String, val missedDismissed: String?)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val controller: AppController = (app as App).controller

    val state: StateFlow<UiState> = combine(
        combine(
            controller.store.datasetFlow(),
            controller.store.outboxCountFlow(),
            controller.store.lastSyncAtFlow(),
            controller.store.lastSyncErrorFlow(),
            controller.tokenStore.serverUrlFlow(),
        ) { dataset, outboxCount, lastSyncAt, lastError, serverUrl ->
            SyncMeta(dataset, outboxCount, lastSyncAt, lastError, serverUrl)
        },
        combine(
            controller.tokenStore.accentFlow(),
            controller.tokenStore.hasTokenFlow(),
            controller.tokenStore.themeModeFlow(),
            controller.store.missedDismissedFlow(),
        ) { accent, loggedIn, themeMode, dismissed -> Anzeige(accent, loggedIn, themeMode, dismissed) },
    ) { meta, display ->
        UiState(
            loaded = true,
            needsSetup = meta.dataset.isEmpty && meta.dataset.settings.country.isBlank(),
            dataset = controller.present(meta.dataset),
            formats = controller.formats(),
            outboxCount = meta.outboxCount,
            lastSyncAt = meta.lastSyncAt?.toLongOrNull(),
            lastSyncError = meta.lastError?.takeIf { it.isNotEmpty() },
            serverUrl = meta.serverUrl,
            accent = display.accent,
            loggedIn = display.loggedIn,
            themeMode = display.themeMode,
            missedDismissed = display.missedDismissed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState())

    /** Ein-Klick-Meldungen (Fehler, Erfolg) für Snackbar/Toast. */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Tick alle Sekunde, damit die laufende Zeit sekundengenau zählt. */
    val ticker: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, System.currentTimeMillis())

    // ---------- Stempeln ----------

    fun clockIn() = controller.clockIn()
    fun clockOut() {
        val running = state.value.dataset.shifts.firstOrNull { it.running }
        if (running != null && System.currentTimeMillis() - running.start < de.zeiterfassung.shared.MIN_SHIFT_MILLIS) {
            _messages.tryEmit(tr("A shift must last at least 1 minute. To discard it, use the trash can at the top right."))
            return
        }
        controller.clockOut()
    }

    fun discardRunning() {
        viewModelScope.launch { _messages.emit(controller.discardRunning() ?: tr("Shift discarded.")) }
    }
    fun togglePause() = controller.togglePause()

    fun saveShift(
        existing: Shift?, dateIso: String, startHHMM: String, endHHMM: String,
        pausen: List<de.zeiterfassung.data.PausenEingabe>, pauseOhneUhrzeitMinuten: Int,
        endNextDay: Boolean, note: String,
    ) {
        viewModelScope.launch {
            val error = controller.saveShiftManual(existing, dateIso, startHHMM, endHHMM, pausen, pauseOhneUhrzeitMinuten, note, endNextDay)
            if (error != null) _messages.emit(error)
        }
    }

    fun deleteShift(id: String) {
        viewModelScope.launch { controller.deleteShift(id) }
    }

    // ---------- Daten ----------

    fun savePayment(yearMonth: String, euroInput: String?, dateIso: String?, note: String) {
        viewModelScope.launch {
            val cents = euroInput?.let { Format.parseMoney(it) }
            if (euroInput != null && cents == null) {
                _messages.emit(tr("The amount could not be read."))
                return@launch
            }
            val error = controller.savePayment(yearMonth, cents, dateIso?.takeIf { it.isNotBlank() }, note)
            if (error != null) _messages.emit(error)
        }
    }

    fun saveAdjustment(dateIso: String, hoursInput: String, note: String) {
        viewModelScope.launch {
            val minutes = Format.parseHours(hoursInput)
            if (minutes == null) {
                _messages.emit(tr("Please enter hours in the format 8:30 or −7."))
                return@launch
            }
            val error = controller.saveAdjustment(dateIso, minutes, note)
            if (error != null) _messages.emit(error)
        }
    }

    fun deleteAdjustment(id: String) {
        viewModelScope.launch { controller.deleteAdjustment(id) }
    }

    fun saveWageRule(id: String?, validFrom: String, type: WageType, amountInput: String, capHoursInput: String, payout: de.zeiterfassung.shared.Payout) {
        viewModelScope.launch {
            val cents = Format.parseMoney(amountInput)
            if (cents == null) {
                _messages.emit(tr("The amount could not be read."))
                return@launch
            }
            val cap = capHoursInput.toLongOrNull()
            if (cap == null || cap <= 0) {
                _messages.emit(tr("Please enter the limit in hours (e.g. 35)."))
                return@launch
            }
            val error = controller.saveWageRule(id, validFrom, type, cents, cap, payout)
            if (error != null) _messages.emit(error)
        }
    }

    fun deleteWageRule(id: String) {
        viewModelScope.launch { controller.deleteWageRule(id) }
    }

    fun saveSettings(employerName: String, reminderHoursInput: String) {
        viewModelScope.launch {
            val hours = reminderHoursInput.toIntOrNull()
            if (hours == null || hours !in 1..24) {
                _messages.emit(tr("The reminder duration must be between 1 and 24 hours."))
                return@launch
            }
            val error = controller.saveSettings(employerName, hours)
            if (error != null) _messages.emit(error)
        }
    }

    fun setAccent(accent: String) = controller.setAccent(accent)

    // ---------- Arbeitsplan, Krank/Urlaub, vergessene Schicht ----------

    /** Language, country and currency; the time zone always comes from the phone. */
    fun saveRegion(language: String, country: String, region: String, currency: String, holidaysPaid: Boolean, onSaved: () -> Unit) {
        viewModelScope.launch {
            val error = controller.saveRegion(language, country, region, currency, holidaysPaid)
            if (error == null) onSaved()
            _messages.emit(error ?: tr("Saved."))
        }
    }

    /** [tage]: Wochentag 1–7 → (von, bis) als "HH:MM"; nur aktive Tage. */
    fun saveSchedule(tage: Map<Int, Pair<String, String>>, autoBreakInput: String, afterHoursInput: String, reminder: Boolean, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            val plan = mutableListOf<de.zeiterfassung.shared.WorkDay>()
            for ((day, zeiten) in tage.toSortedMap()) {
                val von = de.zeiterfassung.ui.parseUhrzeit(zeiten.first)
                val bis = de.zeiterfassung.ui.parseUhrzeit(zeiten.second)
                if (von == null || bis == null) {
                    _messages.emit(tr("{0}: please specify start and end (e.g. 08:00).", Format.weekdayName(day)))
                    return@launch
                }
                if (von == bis) {
                    _messages.emit(tr("{0}: start and end are the same.", Format.weekdayName(day)))
                    return@launch
                }
                plan += de.zeiterfassung.shared.WorkDay(day, de.zeiterfassung.ui.uhrzeitText(von.first, von.second), de.zeiterfassung.ui.uhrzeitText(bis.first, bis.second))
            }
            val pause = autoBreakInput.trim().ifEmpty { "0" }.toIntOrNull()
            if (pause == null || pause !in 0..240) {
                _messages.emit(tr("The automatic break must be between 0 and 240 minutes."))
                return@launch
            }
            val ab = Format.parseHours(afterHoursInput.trim().ifEmpty { "0" })
            if (ab == null || ab < 0 || ab > 24 * 60) {
                _messages.emit(tr("Please enter “From shift length” in hours, e.g. 6 or 0."))
                return@launch
            }
            val error = controller.saveSchedule(plan, pause, ab.toInt(), reminder)
            if (error == null) onSaved()
            _messages.emit(error ?: tr("Work schedule saved."))
        }
    }

    fun addAbsences(fromIso: String, toIso: String, kind: de.zeiterfassung.shared.AbsenceKind, hoursInput: String, note: String) {
        viewModelScope.launch {
            val minutes = if (hoursInput.isBlank()) null else Format.parseHours(hoursInput)
            if (hoursInput.isNotBlank() && (minutes == null || minutes < 0)) {
                _messages.emit(tr("Please enter hours per day in the format 6 or 6:30."))
                return@launch
            }
            val error = controller.addAbsences(fromIso, toIso, kind, minutes, note)
            _messages.emit(
                error ?: when (kind) {
                    de.zeiterfassung.shared.AbsenceKind.SICK -> tr("Sick day recorded.")
                    de.zeiterfassung.shared.AbsenceKind.VACATION -> tr("Vacation recorded.")
                    de.zeiterfassung.shared.AbsenceKind.HOLIDAY -> tr("Public holiday recorded.")
                }
            )
        }
    }

    fun deleteAbsence(id: String) {
        viewModelScope.launch { _messages.emit(controller.deleteAbsence(id) ?: tr("Entry deleted.")) }
    }

    fun fillStandardToday() {
        viewModelScope.launch { _messages.emit(controller.fillStandardToday() ?: tr("Usual hours recorded.")) }
    }

    fun dismissMissedToday() {
        viewModelScope.launch { controller.dismissMissedToday() }
    }
    fun setThemeMode(mode: String) = controller.setThemeMode(mode)

    fun changeStamps(shiftId: String, changes: List<de.zeiterfassung.StampChange>) {
        if (changes.isEmpty()) return
        viewModelScope.launch {
            val error = controller.changeStamps(shiftId, changes)
            _messages.emit(error ?: tr("Time changed."))
        }
    }

    fun deleteWorkSegment(
        shiftId: String,
        vonKind: de.zeiterfassung.StampKind, vonIndex: Int,
        bisKind: de.zeiterfassung.StampKind?, bisIndex: Int,
    ) {
        viewModelScope.launch {
            val error = controller.deleteWorkSegment(shiftId, vonKind, vonIndex, bisKind, bisIndex)
            _messages.emit(error ?: tr("Segment deleted."))
        }
    }

    fun deleteBreak(shiftId: String, breakIndex: Int) {
        viewModelScope.launch {
            val error = controller.deleteBreak(shiftId, breakIndex)
            _messages.emit(error ?: tr("Break deleted."))
        }
    }

    // ---------- Server ----------

    fun login(serverUrl: String, username: String, password: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            val keepLogin = state.value.loggedIn && username.isBlank() && password.isBlank()
            if (serverUrl.isBlank() || !keepLogin && (username.isBlank() || password.isBlank())) {
                _messages.emit(tr("Please specify address, username, and password."))
                return@launch
            }
            val error = if (keepLogin) controller.changeAddress(serverUrl) else controller.login(serverUrl, username, password)
            if (error == null) onSuccess()
            _messages.emit(error ?: tr("Signed in. Device token saved securely."))
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            val result = controller.syncDirect()
            val message = when (result) {
                is SyncResult.Ok -> tr("Sync complete (Rev {0}).", result.rev)
                is SyncResult.NotLoggedIn -> result.message
                is SyncResult.NetworkError -> result.message
                is SyncResult.ServerError -> result.message
            }
            _messages.emit(message)
        }
    }
}