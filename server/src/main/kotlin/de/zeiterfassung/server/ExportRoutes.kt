package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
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
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "working-time-$ym.pdf").toString()
        )
        call.respondBytes(bytes, ContentType.Application.Pdf)
    }

    get("/export/{ym}/csv") {
        call.auth(app)
        val ym = parseMonth(call.parameters["ym"])
        val csv = app.export.csv(app.dataset(), ym.atDay(1), ym.atEndOfMonth(), app.clock())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "working-time-$ym.csv").toString()
        )
        call.respondText(csv, ContentType.Text.CSV.withParameter("charset", "utf-8"))
    }

    get("/export/csv") {
        call.auth(app)
        val from = runCatching { LocalDate.parse(call.request.queryParameters["from"]) }
            .getOrElse { badRequest(tr("Invalid start date (expected YYYY-MM-DD).")) }
        val to = runCatching { LocalDate.parse(call.request.queryParameters["to"]) }
            .getOrElse { badRequest(tr("Invalid end date (expected YYYY-MM-DD).")) }
        if (to.isBefore(from)) badRequest(tr("The end date is before the start date."))
        val csv = app.export.csv(app.dataset(), from, to, app.clock())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "working-time-$from-to-$to.csv").toString()
        )
        call.respondText(csv, ContentType.Text.CSV.withParameter("charset", "utf-8"))
    }
}

private fun parseMonth(raw: String?): YearMonth =
    runCatching { YearMonth.parse(raw) }.getOrElse { badRequest(tr("Invalid month (expected YYYY-MM).")) }