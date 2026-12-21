package de.zeiterfassung.server

import com.lowagie.text.Chunk
import com.lowagie.text.Document
import com.lowagie.text.Element
import com.lowagie.text.Font
import com.lowagie.text.PageSize
import com.lowagie.text.Paragraph
import com.lowagie.text.Phrase
import com.lowagie.text.pdf.PdfPCell
import com.lowagie.text.pdf.PdfPTable
import com.lowagie.text.pdf.PdfWriter
import de.zeiterfassung.shared.AbsenceKind
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Origin
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.shared.WageType
import java.awt.Color
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class Export(private val zone: ZoneId) {
    private val calc = Calculator(zone)
    private val green = Color(0x1E, 0x6B, 0x3B)
    private val red = Color(0xB3, 0x26, 0x1E)
    private val light = Color(0xE8, 0xEF, 0xE6)

    private fun font(size: Float, style: Int = Font.NORMAL, color: Color = Color(0x1B, 0x2A, 0x20)) =
        Font(Font.HELVETICA, size, style, color)

    private fun originText(s: Shift): String = buildString {
        append(if (s.origin == Origin.LIVE) "gestempelt" else "nachgetragen")
        s.editedAt?.let { append(", geändert am ").append(Format.dateTime(it, zone)) }
    }

    private fun absenceLabel(k: AbsenceKind) = if (k == AbsenceKind.SICK) "Krank" else "Urlaub"

    private fun pauseMinutes(s: Shift, now: Long) = s.breakMillis(now) / 60_000L

    fun monthPdf(ds: Dataset, ym: YearMonth, now: Long): ByteArray {
        val m = calc.month(ds, ym, now)
        val shifts = ds.shifts.filter { calc.monthOf(it) == ym }.sortedBy { it.start }
        val absences = ds.absences.filter { it.date.startsWith(ym.toString()) }.sortedBy { it.date }
        val out = ByteArrayOutputStream()
        val doc = Document(PageSize.A4, 40f, 40f, 40f, 50f)
        PdfWriter.getInstance(doc, out)
        doc.addTitle("Arbeitszeitnachweis ${Format.monthName(ym)}")
        doc.open()

        doc.add(Paragraph("Arbeitszeitnachweis", font(20f, Font.BOLD)))
        doc.add(Paragraph("${Format.monthName(ym)} · ${ds.settings.employerName}", font(12f)))
        doc.add(Chunk.NEWLINE)

        val sum = PdfPTable(2).apply { widthPercentage = 60f; horizontalAlignment = Element.ALIGN_LEFT; setWidths(floatArrayOf(3f, 2f)) }
        fun row(label: String, value: String, color: Color? = null) {
            sum.addCell(PdfPCell(Phrase(label, font(10f))).apply { border = 0; paddingBottom = 4f })
            sum.addCell(PdfPCell(Phrase(value, font(10f, Font.BOLD, color ?: Color(0x1B, 0x2A, 0x20)))).apply {
                border = 0; horizontalAlignment = Element.ALIGN_RIGHT; paddingBottom = 4f
            })
        }
        row("Gearbeitet", "${Format.hm(m.workedMinutes)} h")
        if (m.absenceMinutes > 0) {
            row("Krank / Urlaub", "${Format.hm(m.absenceMinutes)} h")
            row("Gesamt", "${Format.hm(m.totalMinutes)} h")
        }
        m.capMinutes?.let { row("Auszahlungsgrenze", "${Format.hm(it)} h") }
        row("Auszahlbar", "${Format.hm(m.payableMinutes)} h")
        row("Aufs Überstundenkonto", "${Format.signedHm(m.toAccountMinutes)} h")
        m.expectedCents?.let { row(if (m.wageType == WageType.SALARY) "Erwartet (Gehalt)" else "Erwartet", Format.euro(it)) }
        m.receivedCents?.let { row("Erhalten" + (m.receivedDate?.let { d -> " am ${LocalDate.parse(d).let { "%02d.%02d.%d".format(it.dayOfMonth, it.monthValue, it.year) }}" } ?: ""), Format.euro(it)) }
        m.differenceCents?.let { d ->
            val extra = m.missingMinutes?.let { " (${Format.hm(it)} h)" } ?: ""
            row("Differenz", Format.euro(d) + extra, if (d < 0) red else green)
        }
        doc.add(sum)
        doc.add(Chunk.NEWLINE)

        val table = PdfPTable(7).apply {
            widthPercentage = 100f
            setWidths(floatArrayOf(2.0f, 1.1f, 1.1f, 2.2f, 1.3f, 2.6f, 2.7f))
            headerRows = 1
        }
        listOf("Datum", "Beginn", "Ende", "Pause", "Arbeitszeit", "Erfassung", "Notiz").forEach {
            table.addCell(PdfPCell(Phrase(it, font(9f, Font.BOLD))).apply { backgroundColor = light; setPadding(5f); borderColor = light })
        }
        val dayFmt = java.time.format.DateTimeFormatter.ofPattern("EE dd.MM.", java.util.Locale.GERMANY)
        fun absCell(t: String, right: Boolean = false) = PdfPCell(Phrase(t, font(9f))).apply {
            setPadding(5f); borderColor = light
            if (right) horizontalAlignment = Element.ALIGN_RIGHT
        }
        // Schichten und Krank/Urlaub nach Datum gemischt.
        val rows: List<Pair<LocalDate, Any>> = (shifts.map { calc.dateOf(it.start) to it } +
            absences.map { LocalDate.parse(it.date) to it }).sortedBy { it.first }
        for ((day, item) in rows) {
            if (item is de.zeiterfassung.shared.Absence) {
                table.addCell(absCell(dayFmt.format(day)))
                table.addCell(PdfPCell(Phrase(absenceLabel(item.kind), font(9f, Font.BOLD))).apply { colspan = 3; setPadding(5f); borderColor = light })
                table.addCell(absCell(Format.hm(item.minutes), right = true))
                table.addCell(absCell("eingetragen"))
                table.addCell(absCell(item.note))
                continue
            }
            val s = item as Shift
            val edited = s.editedAt != null || s.origin == Origin.MANUAL
            fun cell(t: String, right: Boolean = false, c: Color? = null) = PdfPCell(Phrase(t, font(9f, Font.NORMAL, c ?: Color(0x1B, 0x2A, 0x20)))).apply {
                setPadding(5f); borderColor = light
                if (right) horizontalAlignment = Element.ALIGN_RIGHT
            }
            table.addCell(cell(dayFmt.format(calc.dateOf(s.start))))
            table.addCell(cell(Format.time(s.start, zone)))
            table.addCell(cell(s.end?.let { Format.time(it, zone) } ?: "läuft"))
            // Pausen mit Uhrzeit, damit sie nachweisbar sind: "30 min" und darunter "12:00–12:30".
            val pausenZeiten = Format.breaks(s, zone)
            table.addCell(cell(
                if (s.breaks.isEmpty()) "keine"
                else "${pauseMinutes(s, now)} min" + when {
                    s.breaks.any { it.start != null } -> "\n$pausenZeiten"
                    s.breaks.all { it.auto } -> "\n(automatisch)"
                    else -> ""
                },
            ))
            table.addCell(cell(Format.hm(s.workedMinutes(now)), right = true))
            table.addCell(cell(originText(s), c = if (edited) Color(0x8A, 0x5A, 0x00) else null))
            table.addCell(cell(s.note))
        }
        if (rows.isEmpty()) {
            table.addCell(PdfPCell(Phrase("Keine Schichten in diesem Monat.", font(9f))).apply { colspan = 7; setPadding(6f); borderColor = light })
        }
        doc.add(table)
        doc.add(Chunk.NEWLINE)
        doc.add(
            Paragraph(
                "Erstellt am ${Format.dateTime(now, zone)}. „gestempelt“ = live beim Arbeiten erfasst, " +
                    "„nachgetragen“ = nachträglich eingegeben. Jede Änderung ist mit Zeitpunkt protokolliert.",
                font(8f, Font.NORMAL, Color(0x5A, 0x66, 0x5E)),
            )
        )
        doc.close()
        return out.toByteArray()
    }

    fun csv(ds: Dataset, from: LocalDate, to: LocalDate, now: Long): String {
        val sb = StringBuilder("\uFEFF") // BOM, damit Excel Umlaute richtig zeigt
        sb.append("Datum;Beginn;Ende;Pause (min);Pausenzeiten;Arbeitszeit (h:mm);Arbeitszeit (Dezimal);Erfassung;Notiz\r\n")
        ds.absences.mapNotNull { a -> runCatching { LocalDate.parse(a.date) }.getOrNull()?.let { it to a } }
            .filter { (d, _) -> !d.isBefore(from) && !d.isAfter(to) }
            .forEach { (d, a) ->
                sb.append(
                    listOf(
                        "%02d.%02d.%d".format(d.dayOfMonth, d.monthValue, d.year), "", "", "", "",
                        Format.hm(a.minutes),
                        "%.2f".format(java.util.Locale.GERMANY, a.minutes / 60.0),
                        absenceLabel(a.kind),
                        a.note,
                    ).joinToString(";") { csvField(it) }
                ).append("\r\n")
            }
        ds.shifts.filter { val d = calc.dateOf(it.start); !d.isBefore(from) && !d.isAfter(to) }
            .sortedBy { it.start }
            .forEach { s ->
                val worked = s.workedMinutes(now)
                sb.append(
                    listOf(
                        Format.date(s.start, zone),
                        Format.time(s.start, zone),
                        s.end?.let { Format.time(it, zone) } ?: "",
                        pauseMinutes(s, now).toString(),
                        Format.breaks(s, zone),
                        Format.hm(worked),
                        "%.2f".format(java.util.Locale.GERMANY, worked / 60.0),
                        originText(s),
                        s.note,
                    ).joinToString(";") { csvField(it) }
                ).append("\r\n")
            }
        return sb.toString()
    }

    private fun csvField(v: String): String {
        // Schutz gegen Formel-Injection in Tabellenprogrammen.
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
