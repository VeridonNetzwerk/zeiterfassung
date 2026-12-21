package de.zeiterfassung.shared

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** Deutsche Darstellung von Zeiten und Beträgen, einheitlich für App, Web-PDF und CSV. */
object Format {
    private val de = Locale.GERMANY
    private val dt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", de)
    private val time = DateTimeFormatter.ofPattern("HH:mm", de)
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy", de)

    /** 750 → "12:30" */
    fun hm(minutes: Long): String {
        val a = abs(minutes)
        return (if (minutes < 0) "−" else "") + "%d:%02d".format(a / 60, a % 60)
    }

    /** 750 → "+12:30", -60 → "−1:00", 0 → "±0:00" */
    fun signedHm(minutes: Long): String = when {
        minutes > 0 -> "+" + hm(minutes)
        minutes < 0 -> hm(minutes)
        else -> "±0:00"
    }

    /** 49700 → "497,00 €" */
    fun euro(cents: Long): String {
        val a = abs(cents)
        val euros = "%,d".format(de, a / 100)
        return (if (cents < 0) "−" else "") + euros + "," + "%02d".format(a % 100) + " €"
    }

    fun dateTime(millis: Long, zone: ZoneId): String = dt.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun time(millis: Long, zone: ZoneId): String = time.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun date(millis: Long, zone: ZoneId): String = date.format(Instant.ofEpochMilli(millis).atZone(zone))
    /** "14.12.2026" für ein Datum ohne Uhrzeit. */
    fun shortDate(d: java.time.LocalDate): String = date.format(d)
    fun weekdayName(day: Int): String = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")[day - 1]

    /**
     * Pausen einer Schicht als Text: "12:00–12:30, 16:00–16:15".
     * Pausen ohne Uhrzeit erscheinen als "30 min", eine laufende als "12:00–…".
     * Leer, wenn es keine Pause gibt.
     */
    fun breaks(shift: Shift, zone: ZoneId): String = shift.breaks.joinToString(", ") { b ->
        when {
            b.minutes != null -> "${b.minutes} min" + if (b.auto) " (automatisch)" else ""
            b.start != null && b.end != null -> time(b.start, zone) + "–" + time(b.end, zone)
            b.start != null -> time(b.start, zone) + "–…"
            else -> ""
        }
    }

    fun monthName(ym: YearMonth): String =
        ym.month.getDisplayName(TextStyle.FULL_STANDALONE, de).replaceFirstChar { it.uppercase() } + " " + ym.year

    /** "14,20" / "14.20" / "14" → 1420; null bei ungültiger Eingabe. */
    fun parseEuro(input: String): Long? {
        val t = input.trim().replace("€", "").replace(" ", "").replace(".", ",")
        if (t.isEmpty()) return null
        val parts = t.split(",")
        if (parts.size > 2) return null
        val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
        val frac = parts.getOrNull(1)?.let { (it + "00").take(2).toLongOrNull() ?: return null } ?: 0
        return whole * 100 + frac
    }

    /** "12:30" / "12,5" / "-7" → Minuten; null bei ungültiger Eingabe. */
    fun parseHours(input: String): Long? {
        var t = input.trim().replace("−", "-").replace("h", "").trim()
        val neg = t.startsWith("-")
        t = t.removePrefix("-").removePrefix("+")
        val m = if (":" in t) {
            val (h, mm) = t.split(":").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
            val hv = h.ifEmpty { "0" }.toLongOrNull() ?: return null
            val mv = mm.toLongOrNull() ?: return null
            if (mv !in 0..59) return null
            hv * 60 + mv
        } else {
            val d = t.replace(",", ".").toDoubleOrNull() ?: return null
            Math.round(d * 60)
        }
        return if (neg) -m else m
    }
}
