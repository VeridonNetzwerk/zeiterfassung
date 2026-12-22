package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.time.YearMonth

/** Auswertungen: Jahresübersicht, Monatsdetail und Verlauf pro Datensatz. */
fun Route.dataRoutes(app: App) {
    get("/overview") {
        call.auth(app)
        val now = app.clock()
        val year = call.request.queryParameters["year"]?.toIntOrNull() ?: app.calc.dateOf(now).year
        call.respond(app.calc.overview(app.dataset(), year, now))
    }

    get("/month/{ym}") {
        call.auth(app)
        val ym = runCatching { YearMonth.parse(call.parameters["ym"]) }
            .getOrElse { badRequest(tr("Invalid month (expected YYYY-MM).")) }
        call.respond(app.monthDetail(ym))
    }

    get("/history/{type}/{id}") {
        call.auth(app)
        call.respond(app.db.history(call.parameters["type"].orEmpty(), call.parameters["id"].orEmpty()))
    }
}