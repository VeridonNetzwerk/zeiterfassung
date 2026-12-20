package de.zeiterfassung.ui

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
    val dataset: Dataset = Dataset(),
    val outboxCount: Int = 0,
    val lastSyncAt: Long? = null,
    val lastSyncError: String? = null,
    val serverUrl: String = "",
    val dynamicColor: Boolean = false,
    val loggedIn: Boolean = false,
    /** "system", "hell" oder "dunkel". */
    val themeMode: String = "system",
)

/** Zwischenhalter: combine unterstützt max. 5 direkte Flow-Parameter. */
private data class SyncMeta(
    val dataset: Dataset,
    val outboxCount: Int,
    val lastSyncAt: String?,
    val lastError: String?,
    val serverUrl: String,
)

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
            controller.tokenStore.dynamicColorFlow(),
            controller.tokenStore.hasTokenFlow(),
            controller.tokenStore.themeModeFlow(),
        ) { dynamicColor, loggedIn, themeMode -> Triple(dynamicColor, loggedIn, themeMode) },
    ) { meta, display ->
        UiState(
            dataset = meta.dataset,
            outboxCount = meta.outboxCount,
            lastSyncAt = meta.lastSyncAt?.toLongOrNull(),
            lastSyncError = meta.lastError?.takeIf { it.isNotEmpty() },
            serverUrl = meta.serverUrl,
            dynamicColor = display.first,
            loggedIn = display.second,
            themeMode = display.third,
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
            _messages.tryEmit("Eine Schicht muss mindestens 1 Minute dauern. Zum Verwerfen den Mülleimer oben rechts benutzen.")
            return
        }
        controller.clockOut()
    }

    fun discardRunning() {
        viewModelScope.launch { _messages.emit(controller.discardRunning() ?: "Schicht verworfen.") }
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
            val cents = euroInput?.let { Format.parseEuro(it) }
            if (euroInput != null && cents == null) {
                _messages.emit("Der Betrag konnte nicht gelesen werden.")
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
                _messages.emit("Bitte Stunden im Format 8:30 oder −7 eingeben.")
                return@launch
            }
            val error = controller.saveAdjustment(dateIso, minutes, note)
            if (error != null) _messages.emit(error)
        }
    }

    fun deleteAdjustment(id: String) {
        viewModelScope.launch { controller.deleteAdjustment(id) }
    }

    fun saveWageRule(validFrom: String, type: WageType, amountInput: String, capHoursInput: String) {
        viewModelScope.launch {
            val cents = Format.parseEuro(amountInput)
            if (cents == null) {
                _messages.emit("Der Betrag konnte nicht gelesen werden.")
                return@launch
            }
            val cap = capHoursInput.toLongOrNull()
            if (cap == null || cap <= 0) {
                _messages.emit("Bitte die Grenze in Stunden angeben (z. B. 35).")
                return@launch
            }
            val error = controller.saveWageRule(validFrom, type, cents, cap)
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
                _messages.emit("Die Erinnerungsdauer muss zwischen 1 und 24 Stunden liegen.")
                return@launch
            }
            val error = controller.saveSettings(employerName, hours)
            if (error != null) _messages.emit(error)
        }
    }

    fun setDynamicColor(on: Boolean) = controller.setDynamicColor(on)
    fun setThemeMode(mode: String) = controller.setThemeMode(mode)

    fun changeStamps(shiftId: String, changes: List<de.zeiterfassung.StampChange>) {
        if (changes.isEmpty()) return
        viewModelScope.launch {
            val error = controller.changeStamps(shiftId, changes)
            _messages.emit(error ?: "Zeit geändert.")
        }
    }

    fun deleteWorkSegment(
        shiftId: String,
        vonKind: de.zeiterfassung.StampKind, vonIndex: Int,
        bisKind: de.zeiterfassung.StampKind?, bisIndex: Int,
    ) {
        viewModelScope.launch {
            val error = controller.deleteWorkSegment(shiftId, vonKind, vonIndex, bisKind, bisIndex)
            _messages.emit(error ?: "Abschnitt gelöscht.")
        }
    }

    fun deleteBreak(shiftId: String, breakIndex: Int) {
        viewModelScope.launch {
            val error = controller.deleteBreak(shiftId, breakIndex)
            _messages.emit(error ?: "Pause gelöscht.")
        }
    }

    // ---------- Server ----------

    fun login(serverUrl: String, username: String, password: String) {
        viewModelScope.launch {
            if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
                _messages.emit("Bitte Adresse, Benutzername und Passwort angeben.")
                return@launch
            }
            val error = controller.login(serverUrl, username, password)
            _messages.emit(error ?: "Angemeldet. Gerätetoken sicher gespeichert.")
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            val result = controller.syncDirect()
            val message = when (result) {
                is SyncResult.Ok -> "Sync abgeschlossen (Rev ${result.rev})."
                is SyncResult.NotLoggedIn -> result.message
                is SyncResult.NetworkError -> result.message
                is SyncResult.ServerError -> result.message
            }
            _messages.emit(message)
        }
    }
}