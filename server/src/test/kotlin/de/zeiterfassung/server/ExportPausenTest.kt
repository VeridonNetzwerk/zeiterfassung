package de.zeiterfassung.server

import de.zeiterfassung.shared.Break
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Shift
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertTrue

class ExportPausenTest {
    @kotlin.test.BeforeTest
    fun german() {
        de.zeiterfassung.shared.I18n.use("de")
        de.zeiterfassung.shared.Format.use("de", "DE", "EUR")
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private fun t(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    private val ds = Dataset(
        shifts = listOf(
            Shift(
                "a", t("2026-12-01T08:00"), t("2026-12-01T16:30"),
                breaks = listOf(Break(start = t("2026-12-01T12:00"), end = t("2026-12-01T12:30"))),
            ),
        ),
    )

    @Test
    fun `CSV enthaelt die Uhrzeiten der Pausen`() {
        val csv = Export(zone).csv(ds, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), t("2026-12-20T10:00"))
        assertTrue(csv.contains("Pausenzeiten"), csv)
        assertTrue(csv.contains(";30;12:00–12:30;8:00;"), csv)
    }

    @Test
    fun `PDF wird mit Pausenzeiten erzeugt`() {
        val pdf = Export(zone).monthPdf(ds, YearMonth.of(2026, 12), t("2026-12-20T10:00"))
        assertTrue(pdf.size > 1000)
    }

    private val mitAbwesenheit = ds.copy(
        shifts = ds.shifts + Shift("b", t("2026-12-02T08:00"), t("2026-12-02T14:00"),
            breaks = listOf(Break(minutes = 30, auto = true))),
        absences = listOf(de.zeiterfassung.shared.Absence("k", "2026-12-03", de.zeiterfassung.shared.AbsenceKind.SICK, 360)),
    )

    @Test
    fun `CSV enthaelt Krank und automatische Pause`() {
        val csv = Export(zone).csv(mitAbwesenheit, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), t("2026-12-20T10:00"))
        assertTrue(csv.contains("03.12.2026;;;;;6:00;6,00;Krank;"), csv)
        assertTrue(csv.contains(";30;30 min (automatisch);5:30;"), csv)
    }

    @Test
    fun `PDF mit Krank und automatischer Pause`() {
        val pdf = Export(zone).monthPdf(mitAbwesenheit, YearMonth.of(2026, 12), t("2026-12-20T10:00"))
        assertTrue(pdf.size > 1000)
    }
}
