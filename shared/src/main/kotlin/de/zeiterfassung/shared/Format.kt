package de.zeiterfassung.shared

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/**
 * Times, dates and amounts for the current language and country, shared by the app,
 * the PDF and the CSV export. [use] is called at start and when the settings change.
 */
object Format {
    private class Style(val locale: Locale, val currency: Currency) {
        val time: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        // Always with a four-digit year, in the order of the country.
        val date: DateTimeFormatter = DateTimeFormatter.ofPattern(
            DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale,
            ).replace(Regex("y+"), "yyyy"),
            locale,
        )
        val decimal: Char = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    }

    @Volatile private var style = Style(Locale.US, Currency.getInstance("USD"))

    val locale: Locale get() = style.locale
    val currency: Currency get() = style.currency
    val currencySymbol: String get() = style.currency.getSymbol(style.locale)
    val decimalSeparator: Char get() = style.decimal

    /** Language "de", country "AT", currency "EUR". Unknown values keep the previous currency. */
    fun use(language: String, country: String, currency: String) {
        val base = Locale.forLanguageTag(language)
        val locale = Locale.Builder().setLanguage(base.language)
            // With another country than China or Taiwan only the script tells the two apart.
            .apply { if (base.language == "zh") setScript(if (base.country == "TW") "Hant" else "Hans") }
            .setRegion(country.ifBlank { base.country }).build()
        val cur = runCatching { Currency.getInstance(currency) }.getOrDefault(style.currency)
        style = Style(locale, cur)
    }

    /** Some locales use a narrow no-break space, which PDF fonts may lack. */
    private fun String.plainSpaces() = replace('\u202f', '\u00a0')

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

    /** Amounts are stored in hundredths for every currency: 49700 → "497,00 €", "$497.00", "¥497". */
    fun money(cents: Long): String {
        val st = style
        val f = NumberFormat.getCurrencyInstance(st.locale)
        f.currency = st.currency
        val digits = st.currency.defaultFractionDigits.coerceIn(0, 2)
        f.minimumFractionDigits = digits
        f.maximumFractionDigits = digits
        val t = f.format(BigDecimal.valueOf(abs(cents), 2)).plainSpaces()
        return if (cents < 0) "−$t" else t
    }

    /** Amount for an input field, without symbol and grouping: 123456 → "1234,56". */
    fun moneyInput(cents: Long): String {
        val a = abs(cents)
        val whole = (if (cents < 0) "−" else "") + a / 100
        return if (style.currency.defaultFractionDigits == 0) whole else "$whole$decimalSeparator%02d".format(a % 100)
    }

    /** 90 → "1,50", with the decimal separator of the country. */
    fun decimalHours(minutes: Long): String = "%.2f".format(Locale.ROOT, minutes / 60.0).replace('.', decimalSeparator)

    fun date(d: LocalDate): String = style.date.format(d)
    fun date(millis: Long, zone: ZoneId): String = date(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
    fun time(millis: Long, zone: ZoneId): String = time(Instant.ofEpochMilli(millis).atZone(zone).toLocalTime())
    fun time(t: LocalTime): String = style.time.format(t).plainSpaces()

    /** Clock time from the schedule ("16:30") in the format of the country. */
    fun clock(hhmm: String): String = runCatching { time(LocalTime.parse(hhmm)) }.getOrDefault(hhmm)
    fun dateTime(millis: Long, zone: ZoneId): String = date(millis, zone) + " " + time(millis, zone)

    /** ISO date from storage ("2026-12-14") as a readable date; other text stays as it is. */
    fun isoDate(iso: String): String = runCatching { date(LocalDate.parse(iso)) }.getOrDefault(iso)

    /** "Monday, December 21" in the order of the language. */
    fun longDay(d: LocalDate): String {
        val full = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.FULL, null, IsoChronology.INSTANCE, style.locale,
        )
        // Drop the year together with the separators that belong to it.
        val noYear = full.replace(Regex("(,? ?'de' |, | |^)y+( 'г'\\.|년 |年)?"), "").trim().trim(',')
        return DateTimeFormatter.ofPattern(noYear, style.locale).format(d)
    }

    /** Short date with weekday: "Mo, 21.12.2026". */
    fun dayDate(d: LocalDate): String = weekdayShort(d.dayOfWeek.value) + ", " + date(d)

    /** 1 = Monday … 7 = Sunday */
    fun weekdayName(day: Int): String =
        DayOfWeek.of(day).getDisplayName(TextStyle.FULL_STANDALONE, style.locale).replaceFirstChar { it.uppercase(style.locale) }
    fun weekdayShort(day: Int): String =
        DayOfWeek.of(day).getDisplayName(TextStyle.SHORT_STANDALONE, style.locale).trimEnd('.').replaceFirstChar { it.uppercase(style.locale) }

    fun number(value: Double, digits: Int): String = "%.${digits}f".format(style.locale, value)

    /**
     * Pausen einer Schicht als Text: "12:00–12:30, 16:00–16:15".
     * Pausen ohne Uhrzeit erscheinen als "30 min", eine laufende als "12:00–…".
     * Leer, wenn es keine Pause gibt.
     */
    fun breaks(shift: Shift, zone: ZoneId): String = shift.breaks.joinToString(", ") { b ->
        when {
            b.minutes != null -> tr("{0} min", b.minutes) + if (b.auto) " (" + tr("automatic") + ")" else ""
            b.start != null && b.end != null -> time(b.start, zone) + "–" + time(b.end, zone)
            b.start != null -> time(b.start, zone) + "–…"
            else -> ""
        }
    }

    fun monthName(ym: YearMonth): String {
        val pattern = when (style.locale.language) {
            "ja", "zh" -> "y年M月"
            "ko" -> "y년 M월"
            else -> "LLLL y"
        }
        return DateTimeFormatter.ofPattern(pattern, style.locale).format(ym).replaceFirstChar { it.uppercase(style.locale) }
    }

    /**
     * "14,20", "14.20", "1.234,50", "1,234.50" or "14 €" → hundredths; null if invalid.
     * A single separator followed by one or two digits is the decimal separator.
     */
    fun parseMoney(input: String): Long? {
        var t = input.filter { it.isDigit() || it in ".,-−'" }.replace('−', '-').replace("'", "").trim('.')
        if (input.any { it.isLetter() } && t.isEmpty()) return null
        val neg = t.startsWith("-")
        t = t.removePrefix("-")
        if (t.isEmpty() || '-' in t) return null
        val sep = t.indexOfLast { it == '.' || it == ',' }
        val isDecimal = sep >= 0 && t.length - sep - 1 in 0..2
        val wholePart = if (isDecimal) t.substring(0, sep) else t
        val groups = wholePart.split('.', ',')
        if (groups.size > 1 && groups.drop(1).any { it.length != 3 }) return null
        val whole = groups.joinToString("").ifEmpty { "0" }.toLongOrNull() ?: return null
        val frac = if (isDecimal) t.substring(sep + 1).padEnd(2, '0').toLongOrNull() ?: return null else 0
        val value = whole * 100 + frac
        return if (neg) -value else value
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
