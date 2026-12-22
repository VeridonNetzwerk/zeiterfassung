package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import com.lowagie.text.Chunk
import com.lowagie.text.Document
import com.lowagie.text.Element
import com.lowagie.text.Font
import com.lowagie.text.PageSize
import com.lowagie.text.Paragraph
import com.lowagie.text.Phrase
import com.lowagie.text.pdf.BaseFont
import com.lowagie.text.pdf.FontSelector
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
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class Export(private val zone: ZoneId) {
    private val calc = Calculator(zone)
    private val green = Color(0x1E, 0x6B, 0x3B)
    private val red = Color(0xB3, 0x26, 0x1E)
    private val light = Color(0xE8, 0xEF, 0xE6)

    private class Face(val size: Float, val selector: FontSelector)

    /** The text font first, then fonts for Chinese, Japanese and Korean; the PDF picks per character. */
    private fun font(size: Float, style: Int = Font.NORMAL, color: Color = Color(0x1B, 0x2A, 0x20)): Face {
        val selector = FontSelector()
        val main = if (style == Font.BOLD) PdfFonts.bold else PdfFonts.regular
        if (main != null) selector.addFont(Font(main, size, Font.NORMAL, color))
        PdfFonts.asian.forEach { selector.addFont(Font(it, size, style, color)) }
        selector.addFont(Font(Font.HELVETICA, size, style, color))
        return Face(size, selector)
    }

    private fun phrase(text: String, face: Face): Phrase = face.selector.process(text)
    private fun paragraph(text: String, face: Face) = Paragraph(phrase(text, face)).apply { leading = face.size * 1.5f }

    private fun originText(s: Shift): String = buildString {
        append(if (s.origin == Origin.LIVE) tr("clocked live") else tr("added later"))
        s.editedAt?.let { append(", ").append(tr("changed on {0}", Format.dateTime(it, zone))) }
    }

    private fun absenceLabel(k: AbsenceKind) = when (k) {
        AbsenceKind.SICK -> tr("Sick")
        AbsenceKind.VACATION -> tr("Vacation")
        AbsenceKind.HOLIDAY -> tr("Public holiday")
    }

    private fun pauseMinutes(s: Shift, now: Long) = s.breakMillis(now) / 60_000L

    fun monthPdf(ds: Dataset, ym: YearMonth, now: Long): ByteArray {
        val m = calc.month(ds, ym, now)
        val shifts = ds.shifts.filter { calc.monthOf(it) == ym }.sortedBy { it.start }
        val absences = ds.absences.filter { it.date.startsWith(ym.toString()) }.sortedBy { it.date }
        val out = ByteArrayOutputStream()
        val doc = Document(if (Format.locale.country in LETTER) PageSize.LETTER else PageSize.A4, 40f, 40f, 40f, 50f)
        PdfWriter.getInstance(doc, out)
        doc.addTitle(tr("Working time record {0}", Format.monthName(ym)))
        doc.open()

        doc.add(paragraph(tr("Working time record"), font(20f, Font.BOLD)))
        doc.add(paragraph(listOf(Format.monthName(ym), ds.settings.employerName).filter { it.isNotBlank() }.joinToString(" · "), font(12f)))
        doc.add(Chunk.NEWLINE)

        val sum = PdfPTable(2).apply { widthPercentage = 60f; horizontalAlignment = Element.ALIGN_LEFT; setWidths(floatArrayOf(3f, 2f)) }
        fun row(label: String, value: String, color: Color? = null) {
            sum.addCell(PdfPCell(phrase(label, font(10f))).apply { border = 0; paddingBottom = 4f })
            sum.addCell(PdfPCell(phrase(value, font(10f, Font.BOLD, color ?: Color(0x1B, 0x2A, 0x20)))).apply {
                border = 0; horizontalAlignment = Element.ALIGN_RIGHT; paddingBottom = 4f
            })
        }
        row(tr("Worked"), "${Format.hm(m.workedMinutes)} h")
        if (m.absenceMinutes > 0) {
            row(if (m.holidayDays > 0) tr("Sick / Vacation / Holiday") else tr("Sick / Vacation"), "${Format.hm(m.absenceMinutes)} h")
            row(tr("Total"), "${Format.hm(m.totalMinutes)} h")
        }
        m.capMinutes?.let { row(tr("Payout limit"), "${Format.hm(it)} h") }
        row(tr("Payable"), "${Format.hm(m.payableMinutes)} h")
        row(tr("To overtime account"), "${Format.signedHm(m.toAccountMinutes)} h")
        m.expectedCents?.let { row(if (m.wageType == WageType.SALARY) tr("Expected (salary)") else tr("Expected"), Format.money(it)) }
        m.receivedCents?.let { row(m.receivedDate?.let { d -> tr("Received on {0}", Format.isoDate(d)) } ?: tr("Received"), Format.money(it)) }
        m.differenceCents?.let { d ->
            val extra = m.missingMinutes?.let { " (${Format.hm(it)} h)" } ?: ""
            row(tr("Difference"), Format.money(d) + extra, if (d < 0) red else green)
        }
        doc.add(sum)
        doc.add(Chunk.NEWLINE)

        val table = PdfPTable(7).apply {
            widthPercentage = 100f
            setWidths(floatArrayOf(2.1f, 1.35f, 1.35f, 2.0f, 1.5f, 2.4f, 2.3f))
            headerRows = 1
        }
        listOf(tr("Date"), tr("Start"), tr("End"), tr("Break"), tr("Working time"), tr("Recorded"), tr("Note")).forEach {
            table.addCell(PdfPCell(phrase(it, font(9f, Font.BOLD))).apply { backgroundColor = light; setPadding(5f); borderColor = light })
        }
        fun absCell(t: String, right: Boolean = false) = PdfPCell(phrase(t, font(9f))).apply {
            setPadding(5f); borderColor = light
            if (right) horizontalAlignment = Element.ALIGN_RIGHT
        }
        // Schichten und Krank/Urlaub nach Datum gemischt.
        val rows: List<Pair<LocalDate, Any>> = (shifts.map { calc.dateOf(it.start) to it } +
            absences.map { LocalDate.parse(it.date) to it }).sortedBy { it.first }
        for ((day, item) in rows) {
            if (item is de.zeiterfassung.shared.Absence) {
                table.addCell(absCell(Format.dayDate(day)))
                table.addCell(PdfPCell(phrase(absenceLabel(item.kind), font(9f, Font.BOLD))).apply { colspan = 3; setPadding(5f); borderColor = light })
                table.addCell(absCell(Format.hm(item.minutes), right = true))
                table.addCell(absCell(if (item.kind == AbsenceKind.HOLIDAY) tr("automatic") else tr("entered")))
                table.addCell(absCell(item.note))
                continue
            }
            val s = item as Shift
            val edited = s.editedAt != null || s.origin == Origin.MANUAL
            fun cell(t: String, right: Boolean = false, c: Color? = null) = PdfPCell(phrase(t, font(9f, Font.NORMAL, c ?: Color(0x1B, 0x2A, 0x20)))).apply {
                setPadding(5f); borderColor = light
                if (right) horizontalAlignment = Element.ALIGN_RIGHT
            }
            table.addCell(cell(Format.dayDate(calc.dateOf(s.start))))
            table.addCell(cell(Format.time(s.start, zone)))
            table.addCell(cell(s.end?.let { Format.time(it, zone) } ?: tr("running")))
            // Pausen mit Uhrzeit, damit sie nachweisbar sind: "30 min" und darunter "12:00–12:30".
            val pausenZeiten = Format.breaks(s, zone)
            table.addCell(cell(
                if (s.breaks.isEmpty()) tr("none")
                else "${pauseMinutes(s, now)} min" + when {
                    s.breaks.any { it.start != null } -> "\n$pausenZeiten"
                    s.breaks.all { it.auto } -> "\n(" + tr("automatic") + ")"
                    else -> ""
                },
            ))
            table.addCell(cell(Format.hm(s.workedMinutes(now)), right = true))
            table.addCell(cell(originText(s), c = if (edited) Color(0x8A, 0x5A, 0x00) else null))
            table.addCell(cell(s.note))
        }
        if (rows.isEmpty()) {
            table.addCell(PdfPCell(phrase(tr("No shifts in this month."), font(9f))).apply { colspan = 7; setPadding(6f); borderColor = light })
        }
        doc.add(table)
        doc.add(Chunk.NEWLINE)
        doc.add(
            paragraph(
                tr("Created on {0}.", Format.dateTime(now, zone)) + " " +
                    tr("“clocked live” = recorded live while working, “added later” = entered afterwards. Every change is logged with a timestamp."),
                font(8f, Font.NORMAL, Color(0x5A, 0x66, 0x5E)),
            )
        )
        doc.close()
        return out.toByteArray()
    }

    fun csv(ds: Dataset, from: LocalDate, to: LocalDate, now: Long): String {
        // Spreadsheets expect a semicolon where the comma is the decimal separator.
        val sep = if (Format.decimalSeparator == ',') ";" else ","
        val sb = StringBuilder("\uFEFF") // BOM, damit Excel Umlaute richtig zeigt
        sb.append(listOf(
            tr("Date"), tr("Start"), tr("End"), tr("Break (min)"), tr("Break times"), tr("Working time (h:mm)"), tr("Working time (decimal)"), tr("Recorded"), tr("Note"),
        ).joinToString(sep) { csvField(it, sep) } + "\r\n")
        ds.absences.mapNotNull { a -> runCatching { LocalDate.parse(a.date) }.getOrNull()?.let { it to a } }
            .filter { (d, _) -> !d.isBefore(from) && !d.isAfter(to) }
            .forEach { (d, a) ->
                sb.append(
                    listOf(
                        Format.date(d), "", "", "", "",
                        Format.hm(a.minutes),
                        Format.decimalHours(a.minutes),
                        absenceLabel(a.kind),
                        a.note,
                    ).joinToString(sep) { csvField(it, sep) }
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
                        Format.decimalHours(worked),
                        originText(s),
                        s.note,
                    ).joinToString(sep) { csvField(it, sep) }
                ).append("\r\n")
            }
        return sb.toString()
    }

    private fun csvField(v: String, sep: String): String {
        // Schutz gegen Formel-Injection in Tabellenprogrammen.
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it == sep[0] || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}

/** Countries that print on US Letter instead of A4. */
private val LETTER = setOf("US", "CA", "MX", "PH", "CL", "CO", "VE", "CR", "GT", "SV", "NI", "PA", "DO", "PR")

/**
 * System fonts for the PDF. The Docker image installs DejaVu (Latin, Cyrillic, Greek) and Droid
 * Sans Fallback (Chinese, Japanese, Korean). Only the used characters are embedded.
 */
private object PdfFonts {
    private fun load(path: String): BaseFont? {
        if (!File(path.substringBefore(",")).isFile) return null
        return runCatching { BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED) }.getOrNull()
    }

    private const val LINUX = "/usr/share/fonts/truetype"
    private const val WINDOWS = "C:/Windows/Fonts"

    val regular = load("$LINUX/dejavu/DejaVuSans.ttf") ?: load("$WINDOWS/segoeui.ttf")
    val bold = load("$LINUX/dejavu/DejaVuSans-Bold.ttf") ?: load("$WINDOWS/segoeuib.ttf")
    val asian = listOfNotNull(
        load("$LINUX/droid/DroidSansFallbackFull.ttf"),
        load("$WINDOWS/msyh.ttc,0"), load("$WINDOWS/malgun.ttf"),
    )
}
