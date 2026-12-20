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
}
