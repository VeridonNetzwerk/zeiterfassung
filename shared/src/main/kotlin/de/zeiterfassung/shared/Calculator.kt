package de.zeiterfassung.shared

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Alle Daten einer Person, aus denen gerechnet wird. Gelöschte Datensätze sind schon entfernt. */
data class Dataset(
    val shifts: List<Shift> = emptyList(),
    val wages: List<WageRule> = emptyList(),
    val adjustments: List<OvertimeAdjustment> = emptyList(),
    val payments: List<MonthPayment> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val absences: List<Absence> = emptyList(),
) {
    /** Noch nichts erfasst und nichts eingestellt: frische Installation. */
    val isEmpty: Boolean
        get() = shifts.isEmpty() && wages.isEmpty() && adjustments.isEmpty() && payments.isEmpty() &&
            absences.isEmpty() && settings.copy(language = "") == AppSettings()

    /**
     * Ergänzt bezahlte Feiertage als berechnete Abwesenheiten: an Arbeitstagen laut Plan ohne
     * eigenen Eintrag, ab dem eingestellten Datum bis zum Ende des laufenden Monats.
     */
    fun withPaidHolidays(calc: Calculator, now: Long): Dataset {
        val from = runCatching { LocalDate.parse(settings.holidaysPaidFrom) }.getOrNull() ?: return this
        val until = YearMonth.from(calc.dateOf(now)).atEndOfMonth()
        val taken = shifts.mapTo(HashSet()) { calc.dateOf(it.start).toString() }
        absences.mapTo(taken) { it.date }
        val extra = Countries.holidays(settings.country, settings.region).values
            .filter { !it.date.isBefore(from) && !it.date.isAfter(until) && it.date.toString() !in taken }
            .mapNotNull { h ->
                val minutes = calc.scheduledMinutes(settings, h.date)
                if (minutes <= 0) null
                else Absence("$AUTO_HOLIDAY_ID${h.date}", h.date.toString(), AbsenceKind.HOLIDAY, minutes, h.name)
            }
        return if (extra.isEmpty()) this else copy(absences = absences + extra)
    }

    companion object {
        /** Baut ein Dataset aus synchronisierten Datensätzen (nur die aktuellen, nicht gelöschten). */
        fun fromRecords(records: Collection<SyncRecord>): Dataset {
            val live = records.filter { !it.deleted && it.data != null }
            fun <T> decode(type: String, ser: kotlinx.serialization.KSerializer<T>) =
                live.filter { it.type == type }.mapNotNull {
                    runCatching { ZJson.decodeFromJsonElement(ser, it.data!!) }.getOrNull()
                }
            return Dataset(
                shifts = decode(RecordTypes.SHIFT, Shift.serializer()),
                wages = decode(RecordTypes.WAGE, WageRule.serializer()),
                adjustments = decode(RecordTypes.ADJUSTMENT, OvertimeAdjustment.serializer()),
                payments = decode(RecordTypes.PAYMENT, MonthPayment.serializer()),
                settings = decode(RecordTypes.SETTINGS, AppSettings.serializer()).firstOrNull() ?: AppSettings(),
                absences = decode(RecordTypes.ABSENCE, Absence.serializer()),
            )
        }
    }
}

@Serializable
data class MonthSummary(
    val yearMonth: String,
    /** Nur die tatsächlich gearbeitete Zeit aus Schichten. */
    val workedMinutes: Long,
    /** Krank, Urlaub und Feiertage; zählt wie Arbeitszeit. */
    val absenceMinutes: Long = 0,
    /** Gearbeitet + Krank/Urlaub: Grundlage für Auszahlung und Konto. */
    val totalMinutes: Long = workedMinutes + absenceMinutes,
    /** null = keine Lohnregel, also keine Grenze. */
    val capMinutes: Long?,
    val payableMinutes: Long,
    val toAccountMinutes: Long,
    val wageType: WageType?,
    val expectedCents: Long?,
    val receivedCents: Long?,
    val receivedDate: String?,
    val paymentNote: String,
    /** erhalten − erwartet, nur wenn beides bekannt ist. */
    val differenceCents: Long?,
    /** Fehlbetrag umgerechnet in Stunden (nur bei Stundenlohn und negativer Differenz). */
    val missingMinutes: Long?,
    val closed: Boolean,
    val shiftCount: Int,
    val sickDays: Int = 0,
    val vacationDays: Int = 0,
    val holidayDays: Int = 0,
)

@Serializable
data class Overlap(val firstId: String, val secondId: String)

@Serializable
data class Overview(
    val year: Int,
    val months: List<MonthSummary>,
    val currentMonth: MonthSummary,
    val overtimeBalanceMinutes: Long,
    /** Kontostand inklusive dem, was der laufende Monat voraussichtlich beiträgt. */
    val overtimePreviewMinutes: Long,
    val openCents: Long,
    val weekMinutes: Long,
    val todayMinutes: Long,
    val overlaps: List<Overlap>,
    val employerName: String,
)

class Calculator(private val zone: ZoneId) {

    fun dateOf(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    fun monthOf(shift: Shift): YearMonth = YearMonth.from(dateOf(shift.start))

    /** Die Regel, die an [date] gilt: die mit dem spätesten validFrom ≤ date. */
    fun ruleAt(wages: List<WageRule>, date: LocalDate): WageRule? =
        wages.filter { runCatching { LocalDate.parse(it.validFrom) }.getOrNull()?.let { f -> !f.isAfter(date) } == true }
            .maxByOrNull { LocalDate.parse(it.validFrom) }

    private fun absenceMonth(a: Absence): YearMonth? =
        runCatching { YearMonth.from(LocalDate.parse(a.date)) }.getOrNull()

    fun month(ds: Dataset, ym: YearMonth, now: Long): MonthSummary {
        val shifts = ds.shifts.filter { monthOf(it) == ym }.sortedBy { it.start }
        val absences = ds.absences.filter { absenceMonth(it) == ym }
        val worked = shifts.sumOf { it.workedMinutes(now) }
        val absent = absences.sumOf { it.minutes.coerceAtLeast(0) }
        val total = worked + absent
        val monthEnd = ym.atEndOfMonth()
        val endRule = ruleAt(ds.wages, monthEnd)
        val closed = ym.isBefore(YearMonth.from(dateOf(now)))
        val cap = endRule?.takeIf { it.payout != Payout.ALL }?.capMinutes
        val fixed = endRule?.payout == Payout.FIXED
        val payable = if (cap == null) total else if (fixed) cap else minOf(total, cap)
        // Minusstunden stehen erst fest, wenn der Monat vorbei ist.
        val toAccount = (total - payable).let { if (closed) it else it.coerceAtLeast(0) }
        // Schichten und Abwesenheiten chronologisch, jeweils mit ihrem Tag und ihren Minuten.
        val items = (shifts.map { dateOf(it.start) to it.workedMinutes(now) } +
            absences.map { LocalDate.parse(it.date) to it.minutes.coerceAtLeast(0) }).sortedBy { it.first }

        val expected: Long? = when {
            endRule == null -> null
            endRule.type == WageType.SALARY -> endRule.amountCents
            else -> {
                // Auszahlbare Minuten chronologisch den Schichten zuordnen, jede mit dem Lohn ihres Tages.
                var remaining = payable
                var centMinutes = 0L
                for ((day, minutes) in items) {
                    if (remaining <= 0) break
                    val take = minOf(minutes, remaining)
                    val rule = ruleAt(ds.wages, day) ?: endRule
                    val rate = if (rule.type == WageType.HOURLY) rule.amountCents else endRule.amountCents
                    centMinutes += take * rate
                    remaining -= take
                }
                // Feste Auszahlung: auch nicht gearbeitete Stunden werden bezahlt.
                centMinutes += remaining * endRule.amountCents
                roundDiv(centMinutes, 60)
            }
        }
        val payment = ds.payments.firstOrNull { it.yearMonth == ym.toString() }
        val received = payment?.receivedCents
        val diff = if (expected != null && received != null) received - expected else null
        val missing = if (diff != null && diff < 0 && endRule?.type == WageType.HOURLY && endRule.amountCents > 0) {
            roundDiv(-diff * 60, endRule.amountCents)
        } else null
        return MonthSummary(
            yearMonth = ym.toString(),
            workedMinutes = worked,
            absenceMinutes = absent,
            totalMinutes = total,
            capMinutes = cap,
            payableMinutes = payable,
            toAccountMinutes = toAccount,
            wageType = endRule?.type,
            expectedCents = expected,
            receivedCents = received,
            receivedDate = payment?.receivedDate,
            paymentNote = payment?.note ?: "",
            differenceCents = diff,
            missingMinutes = missing,
            closed = closed,
            shiftCount = shifts.size,
            sickDays = absences.count { it.kind == AbsenceKind.SICK },
            vacationDays = absences.count { it.kind == AbsenceKind.VACATION },
            holidayDays = absences.count { it.kind == AbsenceKind.HOLIDAY },
        )
    }

    /**
     * Alle Monate, in denen es Schichten oder Zahlungen gibt, aufsteigend. Bei fester Auszahlung
     * auch leere Monate dazwischen, denn dort entstehen Minusstunden.
     */
    fun activeMonths(ds: Dataset, now: Long): List<YearMonth> {
        val active = (ds.shifts.map { monthOf(it) } + ds.absences.mapNotNull { absenceMonth(it) } + ds.payments.mapNotNull { runCatching { YearMonth.parse(it.yearMonth) }.getOrNull() })
            .distinct().sorted()
        val current = YearMonth.from(dateOf(now))
        val empty = generateSequence(active.firstOrNull()) { it.plusMonths(1) }.takeWhile { it.isBefore(current) }
            .filter { ruleAt(ds.wages, it.atEndOfMonth())?.payout == Payout.FIXED }
        return (active + empty).distinct().sorted()
    }

    /** Stand des Überstundenkontos: abgeschlossene Monate + manuelle Buchungen. */
    fun overtimeBalance(ds: Dataset, now: Long): Long {
        val current = YearMonth.from(dateOf(now))
        val fromMonths = activeMonths(ds, now).filter { it.isBefore(current) }.sumOf { month(ds, it, now).toAccountMinutes }
        return fromMonths + ds.adjustments.sumOf { it.minutes }
    }

    fun overtimePreview(ds: Dataset, now: Long): Long =
        overtimeBalance(ds, now) + month(ds, YearMonth.from(dateOf(now)), now).toAccountMinutes

    /** Bewegungen des Kontos, chronologisch: Monate und Buchungen. */
    fun accountMovements(ds: Dataset, now: Long): List<AccountMovement> {
        val current = YearMonth.from(dateOf(now))
        val fromMonths = activeMonths(ds, now).filter { it.isBefore(current) }.map {
            val m = month(ds, it, now)
            AccountMovement(date = it.atEndOfMonth().toString(), minutes = m.toAccountMinutes, label = Format.monthName(it), adjustmentId = null)
        }.filter { it.minutes != 0L }
        val adj = ds.adjustments.map { AccountMovement(it.date, it.minutes, it.note, it.id) }
        var sum = 0L
        return (fromMonths + adj).sortedBy { it.date }.map { sum += it.minutes; it.copy(balanceAfter = sum) }
    }

    fun minutesBetween(ds: Dataset, from: LocalDate, toInclusive: LocalDate, now: Long): Long =
        ds.shifts.filter { val d = dateOf(it.start); !d.isBefore(from) && !d.isAfter(toInclusive) }
            .sumOf { it.workedMinutes(now) }

    fun weekMinutes(ds: Dataset, now: Long): Long {
        val today = dateOf(now)
        val first = java.time.DayOfWeek.of(Countries[ds.settings.country]?.firstDay ?: 1)
        return minutesBetween(ds, today.with(TemporalAdjusters.previousOrSame(first)), today, now)
    }

    fun overlaps(shifts: List<Shift>, now: Long): List<Overlap> {
        val sorted = shifts.sortedBy { it.start }
        val result = mutableListOf<Overlap>()
        for (i in sorted.indices) {
            val a = sorted[i]
            val aEnd = a.end ?: now
            for (j in i + 1 until sorted.size) {
                val b = sorted[j]
                if (b.start >= aEnd) break
                result += Overlap(a.id, b.id)
            }
        }
        // Mehr als eine laufende Schicht ist auch ein Konflikt.
        val running = sorted.filter { it.running }
        for (i in 1 until running.size) {
            val o = Overlap(running[0].id, running[i].id)
            if (o !in result) result += o
        }
        return result
    }

    fun overview(ds: Dataset, year: Int, now: Long): Overview {
        val currentYm = YearMonth.from(dateOf(now))
        val months = activeMonths(ds, now).filter { it.year == year }.map { month(ds, it, now) }.sortedByDescending { it.yearMonth }
        val open = activeMonths(ds, now).map { month(ds, it, now) }
            .sumOf { m -> m.differenceCents?.takeIf { it < 0 }?.let { -it } ?: 0L }
        return Overview(
            year = year,
            months = months,
            currentMonth = month(ds, currentYm, now),
            overtimeBalanceMinutes = overtimeBalance(ds, now),
            overtimePreviewMinutes = overtimePreview(ds, now),
            openCents = open,
            weekMinutes = weekMinutes(ds, now),
            todayMinutes = dateOf(now).let { minutesBetween(ds, it, it, now) },
            overlaps = overlaps(ds.shifts, now),
            employerName = ds.settings.employerName,
        )
    }

    /** Prüft eine Schicht vor dem direkten Speichern. Gibt eine Fehlermeldung zurück oder null. */
    fun validate(shift: Shift, others: List<Shift>, now: Long): String? {
        if (shift.end != null && shift.end <= shift.start) return tr("The end is before the start.")
        if (shift.end != null && shift.end - shift.start < MIN_SHIFT_MILLIS) return tr("A shift must last at least 1 minute.")
        if (shift.end != null && ChronoUnit.HOURS.between(Instant.ofEpochMilli(shift.start), Instant.ofEpochMilli(shift.end)) > 24)
            return tr("A shift can last at most 24 hours.")
        if (shift.start > now + 60_000) return tr("The shift starts in the future.")
        val total = (shift.end ?: now) - shift.start
        if (shift.breakMillis(now) > total) return tr("The breaks are longer than the shift.")
        val sEndBreaks = shift.end ?: now
        val timed = shift.breaks.filter { it.start != null }.sortedBy { it.start }
        for (b in timed) {
            val bs = b.start!!
            val be = b.end
            if (be != null && be <= bs) return tr("A break ends before it begins ({0}).", Format.time(bs, zone))
            if (bs < shift.start || (be ?: bs) > sEndBreaks)
                return tr("The break at {0} is not within the shift.", Format.time(bs, zone))
        }
        timed.zipWithNext().firstOrNull { (a, b) -> (a.end ?: now) > b.start!! }?.let { (_, b) ->
            return tr("Breaks overlap ({0}).", Format.time(b.start!!, zone))
        }
        val rest = others.filter { it.id != shift.id }
        if (shift.running && rest.any { it.running }) return tr("A shift is already running.")
        val sEnd = shift.end ?: now
        val clash = rest.firstOrNull { o -> shift.start < (o.end ?: now) && o.start < sEnd }
        if (clash != null) return tr("Overlaps with the shift on {0}.", Format.dateTime(clash.start, zone))
        return null
    }

    // ---------- Arbeitsplan, automatische Pause, vergessene Schicht ----------

    /** Der Plan für [date] oder null, wenn an dem Wochentag nicht gearbeitet wird. */
    fun scheduleFor(settings: AppSettings, date: LocalDate): WorkDay? =
        settings.schedule.firstOrNull { it.day == date.dayOfWeek.value && parseHHMM(it.start) != null && parseHHMM(it.end) != null }

    /** Beginn und Ende laut Plan an [date] als Epoch-Millis (Ende ggf. am Folgetag). */
    fun scheduledRange(settings: AppSettings, date: LocalDate): Pair<Long, Long>? {
        val wd = scheduleFor(settings, date) ?: return null
        val (sh, sm) = parseHHMM(wd.start)!!
        val (eh, em) = parseHHMM(wd.end)!!
        val start = date.atTime(sh, sm).atZone(zone).toInstant().toEpochMilli()
        var end = date.atTime(eh, em).atZone(zone).toInstant().toEpochMilli()
        if (end <= start) end += 86_400_000L
        return start to end
    }

    /** Minuten, die laut Plan an [date] gearbeitet werden (abzüglich automatischer Pause). */
    fun scheduledMinutes(settings: AppSettings, date: LocalDate): Long {
        val (start, end) = scheduledRange(settings, date) ?: return 0
        val gross = (end - start) / 60_000L
        return gross - autoBreakFor(settings, gross)
    }

    /** Länge der automatischen Pause für eine Schicht mit [grossMinutes] Bruttolänge. */
    fun autoBreakFor(settings: AppSettings, grossMinutes: Long): Int {
        val b = settings.autoBreakMinutes
        if (b <= 0) return 0
        return if (grossMinutes >= maxOf(settings.autoBreakAfterMinutes.toLong(), b + 1L)) b else 0
    }

    /** Hängt die automatische Pause an eine beendete Schicht ohne gestempelte Pause. */
    fun withAutoBreak(shift: Shift, settings: AppSettings): Shift {
        val end = shift.end ?: return shift
        if (shift.breaks.isNotEmpty()) return shift
        val minutes = autoBreakFor(settings, (end - shift.start) / 60_000L)
        return if (minutes > 0) shift.copy(breaks = listOf(Break(minutes = minutes, auto = true))) else shift
    }

    /**
     * Laut Plan sollte heute gearbeitet werden, die Schicht hätte vor mindestens
     * [graceMinutes] beginnen sollen, und es gibt weder eine Schicht noch Krank/Urlaub.
     */
    fun missedShift(ds: Dataset, now: Long, graceMinutes: Long = 15): WorkDay? {
        val today = dateOf(now)
        val wd = scheduleFor(ds.settings, today) ?: return null
        val (start, _) = scheduledRange(ds.settings, today) ?: return null
        if (now < start + graceMinutes * 60_000L) return null
        if (ds.shifts.any { dateOf(it.start) == today || (it.end ?: now) > start && it.start < now }) return null
        if (ds.absences.any { it.date == today.toString() }) return null
        if (today in Countries.holidays(ds.settings.country, ds.settings.region)) return null
        return wd
    }

    private fun parseHHMM(t: String): Pair<Int, Int>? {
        val p = t.trim().split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) h to m else null
    }

    private fun roundDiv(a: Long, b: Long): Long = Math.floorDiv(a + b / 2, b)
}

@Serializable
data class AccountMovement(
    val date: String,
    val minutes: Long,
    val label: String,
    val adjustmentId: String?,
    val balanceAfter: Long = 0,
)

/** Kürzeste erlaubte Schicht: 1 Minute. */
const val MIN_SHIFT_MILLIS = 60_000L
