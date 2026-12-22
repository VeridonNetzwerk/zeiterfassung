package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import de.zeiterfassung.shared.SyncRequest
import de.zeiterfassung.shared.SyncResponse
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** Synchronisierung: Änderungen pushen (POST) und Stand abrufen (GET). */
fun Route.syncRoutes(app: App) {
    post("/sync") {
        call.ensureBodyLimit()
        val s = call.auth(app)
        val req = call.receive<SyncRequest>()
        app.validateIncoming(req.changes)
        if (req.changes.isNotEmpty()) app.db.applyChanges(req.changes, s.name, app.clock())
        call.respond(SyncResponse(app.db.currentRev(), app.db.recordsSince(req.since)))
    }

    get("/sync") {
        call.auth(app)
        val since = call.request.queryParameters["since"]?.toLongOrNull() ?: 0L
        if (since < 0) badRequest(tr("Invalid sync state (since)."))
        call.respond(SyncResponse(app.db.currentRev(), app.db.recordsSince(since)))
    }
}