package de.zeiterfassung.server

import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** Sicherungen: Liste, sofortige Erstellung und Download. */
fun Route.backupRoutes(app: App) {
    get("/backups") {
        call.auth(app)
        call.respond(app.backups.list())
    }

    post("/backups") {
        call.auth(app)
        call.respond(HttpStatusCode.Created, app.backups.create())
    }

    get("/backups/{name}") {
        call.auth(app)
        val file = app.backups.file(call.parameters["name"].orEmpty())
            ?: throw ApiError(HttpStatusCode.NotFound, "Backup nicht gefunden.")
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file.name).toString()
        )
        call.respondFile(file)
    }
}