package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.response.header
import io.ktor.server.response.respondFile
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * Statische Auslieferung der SPA. Der Root-Ordner web/ wird als Klassenpfad-Ressource
 * mitgebaut, die Dateien liegen also direkt im Klassenpfad (index.html, style.css, app.js).
 * Unbekannte Pfade fallen auf index.html zurück (SPA-Routing). Fehlt das Webinterface
 * im Klassenpfad, erscheint eine kurze deutsche Info-Seite.
 */
fun Route.webRoutes(app: App) {
    // Öffentlich: die App selbst enthält keine Daten oder Zugangsdaten.
    get("/download/zeiterfassung.apk") {
        val apk = app.config.apkFile()
        if (apk == null) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("There is no app to download on this server.")))
            return@get
        }
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "zeiterfassung.apk").toString(),
        )
        call.respondFile(apk)
    }

    get("/{...}") {
        // Pfadsegments direkt aus der Request-Path ableiten: zuverlässiger als
        // Parameters-Zugriff auf das Tailcard "{...}" (Ktor 3.0-Eigenheit).
        val raw = call.request.path().trim('/')
        val segments = if (raw.isEmpty()) listOf<String>() else raw.split('/')
        val rest = segments.joinToString("/")
        if (segments.firstOrNull() == "api") {
            // API-Pfade werden oben bedient; hier landet nur Unbekanntes als klares 404.
            call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path.")))
            return@get
        }
        // Nur sichere Pfade zulassen; alles Zweifelhafte fällt auf die Startseite zurück.
        val path = if (rest.isEmpty() || rest.contains("..") || rest.contains("\\")) "index.html" else rest
        val loader = call.application.environment.classLoader
        // Nur echte SPA-Dateien ausliefern; andere Klassenpfad-Ressourcen bleiben verborgen.
        val stream = if (isServeable(path)) loader.getResourceAsStream(path) else null
        if (stream != null) {
            val bytes = stream.use { it.readBytes() }
            call.respondBytes(bytes, contentTypeFor(path))
        } else {
            // SPA-Fallback und Notausstieg, wenn das Webinterface fehlt.
            val index = loader.getResourceAsStream("index.html")
            if (index != null) {
                val bytes = index.use { it.readBytes() }
                call.respondBytes(bytes, ContentType.Text.Html.withParameter("charset", "utf-8"))
            } else {
                call.respondText(
                    "<!DOCTYPE html><html lang=\"de\"><head><meta charset=\"utf-8\">" +
                        "<title>Zeiterfassung</title></head><body>" +
                        "<h1>Zeiterfassung</h1><p>The web interface is missing in this build. " +
                        "The API at /api/v1 is available.</p></body></html>",
                    ContentType.Text.Html.withParameter("charset", "utf-8"),
                )
            }
        }
    }
}

/** Auslieferung nur für typische Web-Dateien; alles andere (z. B. logback.xml) bleibt verborgen. */
private val serveableExtensions = setOf(
    "html", "css", "js", "mjs", "json", "svg", "png", "jpg", "jpeg", "ico",
    "webmanifest", "map", "woff", "woff2", "ttf",
)

private fun isServeable(path: String): Boolean =
    path.substringAfterLast('.', "").lowercase() in serveableExtensions

/** Content-Typ für die statischen SPA-Dateien. */
private fun contentTypeFor(path: String): ContentType = when (path.substringAfterLast('.', "").lowercase()) {
    "html" -> ContentType.Text.Html
    "css" -> ContentType.Text.CSS
    "js", "mjs" -> ContentType.Application.JavaScript
    "json" -> ContentType.Application.Json
    "svg" -> ContentType.Image.SVG
    "png" -> ContentType.Image.PNG
    "jpg", "jpeg" -> ContentType.Image.JPEG
    "ico" -> ContentType.parse("image/x-icon")
    "webmanifest" -> ContentType.parse("application/manifest+json")
    else -> ContentType.Application.OctetStream
}