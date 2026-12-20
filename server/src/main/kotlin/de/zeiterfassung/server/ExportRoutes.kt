package de.zeiterfassung.server

import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.time.LocalDate
import java.time.YearMonth

/** Export als PDF oder CSV: pro Monat oder als freier Zeitraum. */
fun Route.exportRoutes(app: App) {
    get("/export/{ym}/pdf") {
        call.auth(app)
        val ym = parseMonth(call.parameters["ym"])
        val bytes = app.export.monthPdf(app.dataset(), ym, app.clock())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "Arbeitszeit-$ym.pdf").toString()
        )
        call.respondBytes(bytes, ContentType.Application.Pdf)
    }

    get("/export/{ym}/csv") {
        call.auth(app)
        val ym = parseMonth(call.parameters["ym"])
        val csv = app.export.csv(app.dataset(), ym.atDay(1), ym.atEndOfMonth(), app.clock())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "Arbeitszeit-$ym.csv").toString()
        )
        call.respondText(csv, ContentType.Text.CSV.withParameter("charset", "utf-8"))
    }

    get("/export/csv") {
        call.auth(app)
        val from = runCatching { LocalDate.parse(call.request.queryParameters["from"]) }
            .getOrElse { badRequest("Ungültiges Startdatum (erwartet JJJJ-MM-TT).") }
        val to = runCatching { LocalDate.parse(call.request.queryParameters["to"]) }
            .getOrElse { badRequest("Ungültiges Enddatum (erwartet JJJJ-MM-TT).") }
        if (to.isBefore(from)) badRequest("Das Enddatum liegt vor dem Startdatum.")
        val csv = app.export.csv(app.dataset(), from, to, app.clock())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "Arbeitszeit-$from-bis-$to.csv").toString()
        )
        call.respondText(csv, ContentType.Text.CSV.withParameter("charset", "utf-8"))
    }
}

private fun parseMonth(raw: String?): YearMonth =
    runCatching { YearMonth.parse(raw) }.getOrElse { badRequest("Ungültiger Monat (erwartet JJJJ-MM).") }