package de.zeiterfassung.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Wie eine Schicht entstanden ist. */
@Serializable
enum class Origin { LIVE, MANUAL }

/**
 * Eine Pause. Entweder mit Uhrzeiten (live gestempelt: [start], [end]) oder nur als
 * Länge in Minuten (nachgetragen: [minutes]).
 */
@Serializable
data class Break(
    val start: Long? = null,
    val end: Long? = null,
    val minutes: Int? = null,
    /** Automatisch abgezogene Pause laut Einstellung (nicht gestempelt). */
    val auto: Boolean = false,
) {
    val running: Boolean get() = minutes == null && start != null && end == null

    fun durationMillis(now: Long): Long = when {
        minutes != null -> minutes * 60_000L
        start != null && end != null -> (end - start).coerceAtLeast(0)
        start != null -> (now - start).coerceAtLeast(0)
        else -> 0
    }
}

/** Eine Schicht. Zeiten sind Epoch-Millisekunden. [end] ist null, solange sie läuft. */
@Serializable
data class Shift(
    val id: String,
    val start: Long,
    val end: Long? = null,
    val breaks: List<Break> = emptyList(),
    val note: String = "",
    val origin: Origin = Origin.LIVE,
    /** Zeitpunkt der letzten nachträglichen Änderung von Beginn, Ende oder Pausen. */
    val editedAt: Long? = null,
) {
    val running: Boolean get() = end == null
    val onBreak: Boolean get() = breaks.any { it.running }

    fun breakMillis(now: Long): Long = breaks.sumOf { it.durationMillis(end ?: now) }

    fun workedMillis(now: Long): Long {
        val until = end ?: now
        return ((until - start) - breakMillis(now)).coerceAtLeast(0)
    }

    fun workedMinutes(now: Long): Long = workedMillis(now) / 60_000L
}

@Serializable
enum class WageType { HOURLY, SALARY }

/**
 * Lohnregel, gültig ab [validFrom] (ISO-Datum) bis die nächste Regel beginnt.
 * [amountCents] ist bei HOURLY der Stundenlohn, bei SALARY das Monatsgehalt.
 * [capMinutes] sind die monatlich ausgezahlten Stunden, [payout] sagt, wie sie gelten.
 */
@Serializable
data class WageRule(
    val id: String,
    val validFrom: String,
    val type: WageType = WageType.HOURLY,
    val amountCents: Long,
    val capMinutes: Long,
    val payout: Payout = Payout.LIMIT,
)

@Serializable
enum class Payout {
    /** Gearbeitete Stunden bis zur Grenze, der Rest geht aufs Konto. Weniger Stunden = weniger Geld. */
    LIMIT,
    /** Jeden Monat gleich viel; Mehr- und Minusstunden gehen aufs Konto. */
    FIXED,
    /** Alles wird ausgezahlt, nichts geht aufs Konto. */
    ALL,
}

/** Manuelle Buchung aufs Überstundenkonto, positiv oder negativ. */
@Serializable
data class OvertimeAdjustment(
    val id: String,
    val date: String,
    val minutes: Long,
    val note: String = "",
)

/** Was für einen Monat tatsächlich ausgezahlt wurde. id = yearMonth ("2026-11"). */
@Serializable
data class MonthPayment(
    val id: String,
    val yearMonth: String,
    val receivedCents: Long? = null,
    val receivedDate: String? = null,
    val note: String = "",
)

/**
 * Ein Arbeitstag im Wochenplan. [day] ist 1 = Montag … 7 = Sonntag,
 * [start] und [end] sind Uhrzeiten "HH:MM" (Ende vor Beginn = über Mitternacht).
 */
@Serializable
data class WorkDay(
    val day: Int,
    val start: String,
    val end: String,
)

@Serializable
enum class AbsenceKind {
    SICK, VACATION,
    /** Bezahlter Feiertag: von Hand eingetragen oder berechnet (siehe [Absence.automatic]). */
    HOLIDAY,
}

/**
 * Ein Tag, an dem nicht gearbeitet wurde, der aber bezahlt zählt (Krankheit, Urlaub, Feiertag).
 * [minutes] zählt wie gearbeitete Zeit in die Monatsabrechnung.
 */
@Serializable
data class Absence(
    val id: String,
    val date: String,
    val kind: AbsenceKind,
    val minutes: Long,
    val note: String = "",
) {
    /** Calculated from the country's holidays, never stored. */
    val automatic: Boolean get() = id.startsWith(AUTO_HOLIDAY_ID)
}

const val AUTO_HOLIDAY_ID = "holiday-"

@Serializable
data class AppSettings(
    val id: String = "global",
    val employerName: String = "",
    val reminderHours: Int = 9,
    /** Normale Arbeitszeiten, je Wochentag höchstens ein Eintrag. Leer = kein Plan. */
    val schedule: List<WorkDay> = emptyList(),
    /** Pause, die automatisch abgezogen wird, wenn keine gestempelt wurde. 0 = aus. */
    val autoBreakMinutes: Int = 0,
    /** Ab dieser Schichtlänge (brutto) gilt die automatische Pause. 0 = immer. */
    val autoBreakAfterMinutes: Int = 0,
    /** Nachfragen, wenn laut Plan gearbeitet werden sollte, aber nichts erfasst ist. */
    val missedShiftReminder: Boolean = true,
    /** Sprachcode aus I18n.LANGUAGES; leer = Sprache des Geräts. */
    val language: String = "",
    /** Land (ISO 3166-1, "DE") und Region ("BY"); leer = noch nicht eingerichtet bzw. ganzes Land. */
    val country: String = "",
    val region: String = "",
    /** Währung (ISO 4217); leer = Währung des Landes. */
    val currency: String = "",
    /** Ab diesem Datum zählen Feiertage an Arbeitstagen wie gearbeitet; leer = sie zählen nicht. */
    val holidaysPaidFrom: String = "",
    /** Zeitzone ("Europe/Berlin"), nach der der Server Tage und Monate zuordnet; leer = die des Servers. */
    val timeZone: String = "",
)

object RecordTypes {
    const val SHIFT = "shift"
    const val WAGE = "wage"
    const val ADJUSTMENT = "adjustment"
    const val PAYMENT = "payment"
    const val SETTINGS = "settings"
    const val ABSENCE = "absence"
    val ALL = setOf(SHIFT, WAGE, ADJUSTMENT, PAYMENT, SETTINGS, ABSENCE)
}

/** Ein Datensatz, wie er zwischen App, Web und Server synchronisiert wird. */
@Serializable
data class SyncRecord(
    val type: String,
    val id: String,
    val data: JsonElement? = null,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val device: String? = null,
    val rev: Long = 0,
)

@Serializable
data class SyncRequest(val since: Long = 0, val changes: List<SyncRecord> = emptyList())

@Serializable
data class SyncResponse(val rev: Long, val changes: List<SyncRecord>)

val ZJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}
