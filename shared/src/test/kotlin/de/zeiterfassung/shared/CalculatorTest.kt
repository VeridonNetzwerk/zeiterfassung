package de.zeiterfassung.shared

import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CalculatorTest {
    @kotlin.test.BeforeTest
    fun german() {
        I18n.use("de")
        Format.use("de", "DE", "EUR")
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private val calc = Calculator(zone)
    private var n = 0

    private fun t(s: String): Long = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    /** Schicht am [day] von [from] bis [to] (HH:mm), mit [pause] Minuten Pause. */
    private fun shift(day: String, from: String, to: String, pause: Int = 0) = Shift(
        id = "s${n++}",
        start = t("${day}T$from"),
        end = t("${day}T$to"),
        breaks = if (pause > 0) listOf(Break(minutes = pause)) else emptyList(),
        origin = Origin.MANUAL,
    )

    /** [hours] Stunden verteilt auf Schichten im Monat [ym]. */
    private fun hoursIn(ym: String, hours: Int): List<Shift> =
        (1..hours / 5).map { shift("$ym-%02d".format(it), "08:00", "13:00") } +
            (if (hours % 5 > 0) listOf(shift("$ym-28", "08:00", "%02d:00".format(8 + hours % 5))) else emptyList())

    private val hourly = WageRule("w1", "2026-01-01", WageType.HOURLY, 1420, 35 * 60)
    private val now = t("2026-12-19T14:43")

    @Test
    fun `mehr als die Grenze geht aufs Konto`() {
        val ds = Dataset(shifts = hoursIn("2026-11", 42), wages = listOf(hourly))
        val m = calc.month(ds, YearMonth.of(2026, 11), now)
        assertEquals(42 * 60L, m.workedMinutes)
        assertEquals(35 * 60L, m.payableMinutes)
        assertEquals(7 * 60L, m.toAccountMinutes)
        assertEquals(49700L, m.expectedCents)
    }

    @Test
    fun `weniger als die Grenze zapft das Konto nicht an`() {
        val ds = Dataset(shifts = hoursIn("2026-10", 42) + hoursIn("2026-11", 28), wages = listOf(hourly))
        val nov = calc.month(ds, YearMonth.of(2026, 11), now)
        assertEquals(28 * 60L, nov.payableMinutes)
        assertEquals(0L, nov.toAccountMinutes)
        assertEquals(28 * 1420L, nov.expectedCents)
        assertEquals(7 * 60L, calc.overtimeBalance(ds, now))
    }

    @Test
    fun `Pausen werden abgezogen`() {
        val s = shift("2026-11-02", "06:00", "14:30", pause = 30)
        assertEquals(8 * 60L, s.workedMinutes(now))
    }

    @Test
    fun `Schicht ueber Mitternacht zaehlt zum Starttag`() {
        val s = Shift("x", start = t("2026-11-30T22:00"), end = t("2026-12-01T02:00"))
        val ds = Dataset(shifts = listOf(s), wages = listOf(hourly))
        assertEquals(240L, calc.month(ds, YearMonth.of(2026, 11), now).workedMinutes)
        assertEquals(0L, calc.month(ds, YearMonth.of(2026, 12), now).workedMinutes)
    }

    @Test
    fun `Lohnwechsel mitten im Monat rechnet chronologisch`() {
        val newRate = WageRule("w2", "2026-11-16", WageType.HOURLY, 1500, 35 * 60)
        val shifts = listOf(
            shift("2026-11-02", "08:00", "18:00"), // 10 h zu 14,20
            shift("2026-11-20", "08:00", "18:00"), // 10 h zu 15,00
        )
        val m = calc.month(Dataset(shifts, listOf(hourly, newRate)), YearMonth.of(2026, 11), now)
        assertEquals(10 * 1420L + 10 * 1500L, m.expectedCents)
    }

    @Test
    fun `nur die ersten auszahlbaren Stunden werden mit ihrem Tageslohn bezahlt`() {
        val newRate = WageRule("w2", "2026-11-16", WageType.HOURLY, 2000, 35 * 60)
        val shifts = (1..8).map { shift("2026-11-%02d".format(it), "08:00", "13:00") } // 40 h vor dem Wechsel
        val m = calc.month(Dataset(shifts, listOf(hourly, newRate)), YearMonth.of(2026, 11), now)
        assertEquals(35 * 1420L, m.expectedCents)
    }

    @Test
    fun `Differenz und fehlende Stunden`() {
        val ds = Dataset(
            shifts = hoursIn("2026-09", 41),
            wages = listOf(hourly),
            payments = listOf(MonthPayment("2026-09", "2026-09", receivedCents = 44020)),
        )
        val m = calc.month(ds, YearMonth.of(2026, 9), now)
        assertEquals(-5680L, m.differenceCents)
        assertEquals(240L, m.missingMinutes)
        assertEquals(5680L, calc.overview(ds, 2026, now).openCents)
    }

    @Test
    fun `Monatsgehalt erwartet immer das volle Gehalt`() {
        val salary = WageRule("g", "2026-01-01", WageType.SALARY, 250000, 35 * 60)
        val ds = Dataset(shifts = hoursIn("2026-11", 20), wages = listOf(salary))
        val m = calc.month(ds, YearMonth.of(2026, 11), now)
        assertEquals(250000L, m.expectedCents)
        assertEquals(0L, m.toAccountMinutes)
    }

    @Test
    fun `ohne Lohnregel keine Grenze und kein Betrag`() {
        val m = calc.month(Dataset(shifts = hoursIn("2026-11", 40)), YearMonth.of(2026, 11), now)
        assertNull(m.expectedCents)
        assertEquals(40 * 60L, m.payableMinutes)
    }

    @Test
    fun `laufender Monat zaehlt erst in der Vorschau`() {
        val ds = Dataset(shifts = hoursIn("2026-12", 40), wages = listOf(hourly))
        assertEquals(0L, calc.overtimeBalance(ds, now))
        assertEquals(5 * 60L, calc.overtimePreview(ds, now))
    }

    @Test
    fun `manuelle Buchungen veraendern das Konto`() {
        val ds = Dataset(
            shifts = hoursIn("2026-11", 42), wages = listOf(hourly),
            adjustments = listOf(OvertimeAdjustment("a", "2026-12-01", -3 * 60, "Freizeit")),
        )
        assertEquals(4 * 60L, calc.overtimeBalance(ds, now))
    }

    @Test
    fun `laufende Schicht und laufende Pause`() {
        val s = Shift("r", start = t("2026-12-19T06:02"), breaks = listOf(Break(start = t("2026-12-19T10:00"), end = t("2026-12-19T10:30"))))
        assertEquals(8 * 60L + 11, s.workedMinutes(now))
        val onBreak = s.copy(breaks = listOf(Break(start = t("2026-12-19T14:13"))))
        assertEquals(8 * 60L + 11, onBreak.workedMinutes(now))
    }

    @Test
    fun `Ueberschneidungen werden erkannt`() {
        val a = shift("2026-11-02", "08:00", "12:00")
        val b = shift("2026-11-02", "11:00", "15:00")
        val c = shift("2026-11-02", "15:00", "16:00")
        assertEquals(listOf(Overlap(a.id, b.id)), calc.overlaps(listOf(a, b, c), now))
        assertNotNull(calc.validate(b, listOf(a), now))
        assertNull(calc.validate(c, listOf(a, b), now))
    }

    @Test
    fun `Formatierung`() {
        assertEquals("12:30", Format.hm(750))
        assertEquals("+12:30", Format.signedHm(750))
        assertEquals("−1:05", Format.signedHm(-65))
        assertEquals("497,00\u00a0€", Format.money(49700))
        assertEquals("1.234,50\u00a0€", Format.money(123450))
        assertEquals(1420L, Format.parseMoney("14,20"))
        assertEquals(1420L, Format.parseMoney("14.2"))
        assertEquals(750L, Format.parseHours("12:30"))
        assertEquals(-420L, Format.parseHours("-7"))
        assertEquals(90L, Format.parseHours("1,5"))
    }

    @Test
    fun `Pausen mit Uhrzeit werden geprueft und als Text gezeigt`() {
        val basis = Shift("p", t("2026-12-01T08:00"), t("2026-12-01T16:00"))
        val gut = basis.copy(breaks = listOf(
            Break(start = t("2026-12-01T12:00"), end = t("2026-12-01T12:30")),
            Break(start = t("2026-12-01T14:00"), end = t("2026-12-01T14:15")),
        ))
        assertNull(calc.validate(gut, emptyList(), now))
        assertEquals("12:00–12:30, 14:00–14:15", Format.breaks(gut, zone))
        assertEquals(7 * 60 + 15L, gut.workedMinutes(now))

        val ausserhalb = basis.copy(breaks = listOf(Break(start = t("2026-12-01T07:00"), end = t("2026-12-01T07:30"))))
        assertNotNull(calc.validate(ausserhalb, emptyList(), now))

        val ueberschneidend = basis.copy(breaks = listOf(
            Break(start = t("2026-12-01T12:00"), end = t("2026-12-01T12:30")),
            Break(start = t("2026-12-01T12:15"), end = t("2026-12-01T12:45")),
        ))
        assertNotNull(calc.validate(ueberschneidend, emptyList(), now))

        val verkehrt = basis.copy(breaks = listOf(Break(start = t("2026-12-01T12:30"), end = t("2026-12-01T12:00"))))
        assertNotNull(calc.validate(verkehrt, emptyList(), now))
    }

    @Test
    fun `Erinnerung steht standardmaessig auf 9 Stunden`() {
        assertEquals(9, AppSettings().reminderHours)
    }

    @Test
    fun `Schicht muss mindestens eine Minute dauern`() {
        val kurz = Shift("k", t("2026-12-01T08:00"), t("2026-12-01T08:00") + 30_000)
        assertEquals("Eine Schicht muss mindestens 1 Minute dauern.", calc.validate(kurz, emptyList(), now))
        val genau = Shift("g", t("2026-12-01T08:00"), t("2026-12-01T08:01"))
        assertNull(calc.validate(genau, emptyList(), now))
    }

    @Test
    fun `feste Auszahlung sammelt Minusstunden, auch in leeren Monaten`() {
        // now liegt im Dezember 2026: September +5, Oktober leer, November −10, Dezember läuft.
        val ds = Dataset(shifts = hoursIn("2026-09", 40) + hoursIn("2026-11", 25) + hoursIn("2026-12", 6), wages = listOf(hourly.copy(payout = Payout.FIXED)))
        val november = calc.month(ds, YearMonth.of(2026, 11), now)
        assertEquals(-10 * 60L, november.toAccountMinutes)
        assertEquals(35 * 60L, november.payableMinutes)
        assertEquals(49700L, november.expectedCents)
        assertEquals((5 - 35 - 10) * 60L, calc.overtimeBalance(ds, now))
        assertEquals(calc.overtimeBalance(ds, now), calc.overtimePreview(ds, now))
        assertEquals(calc.overtimeBalance(ds, now), calc.accountMovements(ds, now).last().balanceAfter)

        val alles = calc.month(ds.copy(wages = listOf(hourly.copy(payout = Payout.ALL))), YearMonth.of(2026, 9), now)
        assertEquals(0L, alles.toAccountMinutes)
        assertEquals(40 * 1420L, alles.expectedCents)
    }

    // ---------- Arbeitsplan, Krank/Urlaub, automatische Pause ----------

    private val plan = AppSettings(
        schedule = listOf(WorkDay(1, "08:00", "14:30"), WorkDay(3, "12:00", "18:30")),
        autoBreakMinutes = 30,
    )

    @Test
    fun `Krank und Urlaub zaehlen wie Arbeitszeit`() {
        val ds = Dataset(
            shifts = hoursIn("2026-11", 30),
            wages = listOf(hourly),
            absences = listOf(
                Absence("a1", "2026-11-16", AbsenceKind.SICK, 6 * 60),
                Absence("a2", "2026-11-17", AbsenceKind.VACATION, 6 * 60),
            ),
        )
        val m = calc.month(ds, YearMonth.of(2026, 11), now)
        assertEquals(30 * 60L, m.workedMinutes)
        assertEquals(12 * 60L, m.absenceMinutes)
        assertEquals(42 * 60L, m.totalMinutes)
        assertEquals(35 * 60L, m.payableMinutes)
        assertEquals(7 * 60L, m.toAccountMinutes)
        assertEquals(49700L, m.expectedCents)
        assertEquals(1, m.sickDays)
        assertEquals(1, m.vacationDays)
    }

    @Test
    fun `Plan-Minuten ziehen die automatische Pause ab`() {
        // Montag 2026-12-14: 08:00–14:30 = 6:30 brutto, minus 30 min
        assertEquals(6 * 60L, calc.scheduledMinutes(plan, java.time.LocalDate.parse("2026-12-14")))
        // Sonntag: kein Plan
        assertEquals(0L, calc.scheduledMinutes(plan, java.time.LocalDate.parse("2026-12-20")))
    }

    @Test
    fun `automatische Pause nur ohne gestempelte Pause und ab Schwelle`() {
        val ohne = shift("2026-12-01", "08:00", "14:00")
        assertEquals(30, calc.withAutoBreak(ohne, plan).breaks.single().minutes)
        assertEquals(true, calc.withAutoBreak(ohne, plan).breaks.single().auto)
        assertEquals(330L, calc.withAutoBreak(ohne, plan).workedMinutes(now))

        val mit = shift("2026-12-01", "08:00", "14:00", pause = 15)
        assertEquals(mit, calc.withAutoBreak(mit, plan))

        val schwelle = plan.copy(autoBreakAfterMinutes = 6 * 60)
        val kurz = shift("2026-12-01", "08:00", "12:00")
        assertEquals(kurz, calc.withAutoBreak(kurz, schwelle))
        // Kürzer als die Pause selbst: nie abziehen.
        val winzig = shift("2026-12-01", "08:00", "08:20")
        assertEquals(winzig, calc.withAutoBreak(winzig, plan))
    }

    @Test
    fun `vergessene Schicht wird erkannt`() {
        val montag = "2026-12-14"
        val ds = Dataset(settings = plan)
        assertNull(calc.missedShift(ds, t("${montag}T08:10")), "vor Ablauf der Karenz")
        assertEquals(1, calc.missedShift(ds, t("${montag}T08:20"))?.day)
        assertNull(calc.missedShift(ds, t("2026-12-15T10:00")), "Dienstag ist frei")
        val gestempelt = ds.copy(shifts = listOf(Shift("x", t("${montag}T08:05"))))
        assertNull(calc.missedShift(gestempelt, t("${montag}T09:00")))
        val krank = ds.copy(absences = listOf(Absence("k", montag, AbsenceKind.SICK, 360)))
        assertNull(calc.missedShift(krank, t("${montag}T09:00")))
    }
}
