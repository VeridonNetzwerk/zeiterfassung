package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.request.receiveStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class RestoreResponse(val changes: Int)

private const val MAX_BACKUP_BYTES = 256L * 1024 * 1024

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

    // Restore one of the backups on the server.
    post("/backups/{name}/restore") {
        call.auth(app)
        val file = app.backups.file(call.parameters["name"].orEmpty())
            ?: throw ApiError(HttpStatusCode.NotFound, tr("Backup not found."))
        call.respond(RestoreResponse(app.restore(file)))
    }

    // Restore a downloaded backup file, for example on a new server. The body is the file.
    post("/backups/restore") {
        call.auth(app)
        val tmp = java.io.File.createTempFile("restore", ".db")
        try {
            val input = call.receiveStream()
            withContext(Dispatchers.IO) {
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BACKUP_BYTES) throw ApiError(HttpStatusCode.PayloadTooLarge, tr("Request is too large."))
                        out.write(buffer, 0, n)
                    }
                }
            }
            call.respond(RestoreResponse(app.restore(tmp)))
        } finally {
            tmp.delete()
        }
    }

    get("/backups/{name}") {
        call.auth(app)
        val file = app.backups.file(call.parameters["name"].orEmpty())
            ?: throw ApiError(HttpStatusCode.NotFound, tr("Backup not found."))
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file.name).toString()
        )
        call.respondFile(file)
    }
}