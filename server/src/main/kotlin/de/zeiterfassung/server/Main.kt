package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import de.zeiterfassung.shared.ZJson
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.request.acceptLanguageItems
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.forwardedheaders.ForwardedHeaders
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory

fun main() {
    val config = Config.fromEnv()
    val log = LoggerFactory.getLogger("Main")
    val app = App(config)
    app.bootstrapAdmin()
    app.backups.start()
    log.info("Zeiterfassung-Server startet auf Port {} (Daten: {})", config.port, config.dataDir.absolutePath)
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(app) }.start(wait = true)
}

/** Baut die Anwendung zusammen: Plugins, Sicherheits-Header und Routen. Nutzen auch die Tests. */
fun Application.module(app: App) {
    val log = LoggerFactory.getLogger("Http")

    // X-Forwarded-* nur auswerten, wenn tatsächlich ein Reverse Proxy davor sitzt.
    if (app.config.trustProxy) {
        install(ForwardedHeaders)
        install(XForwardedHeaders)
    }

    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("X-Frame-Options", "DENY")
        header("Referrer-Policy", "no-referrer")
        header("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
        header(
            "Content-Security-Policy",
            "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; " +
                "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'; object-src 'none'",
        )
    }

    install(CallLogging) { filter { it.request.path().startsWith("/api/v1") } }
    install(ContentNegotiation) { json(ZJson) }

    install(StatusPages) {
        exception<ApiError> { call, cause -> call.respond(cause.status, ErrorResponse(cause.message)) }
        exception<SerializationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(tr("Invalid JSON body.")))
        }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(tr("Invalid request.")))
        }
        exception<Throwable> { call, cause ->
            log.error("Unerwarteter Fehler auf {} {}: {}", call.request.httpMethod, call.request.path(), cause.message)
            log.debug("Details zum unerwarteten Fehler", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse(tr("Internal server error.")))
        }
    }

    // Graceful Shutdown: Backup-Scheduler stoppen, Datenbank sauber schließen.
    monitor.subscribe(ApplicationStopped) {
        log.info("Server wird beendet: Backups gestoppt, Datenbank geschlossen.")
        app.backups.stop()
        app.db.close()
    }

    routing {
        route("/api/v1") {
            intercept(ApplicationCallPipeline.Plugins) {
                val wanted = runCatching { call.request.acceptLanguageItems() }.getOrNull()?.firstOrNull()?.value
                app.localize(java.util.Locale.forLanguageTag(wanted?.takeIf { it != "*" } ?: "en"))
            }
            authRoutes(app)
            syncRoutes(app)
            dataRoutes(app)
            exportRoutes(app)
            backupRoutes(app)
            // Unbekannte API-Pfade: klares JSON-404 statt SPA-Fallback.
            get("{...}") { call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path."))) }
            post("{...}") { call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path."))) }
            put("{...}") { call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path."))) }
            delete("{...}") { call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path."))) }
            patch("{...}") { call.respond(HttpStatusCode.NotFound, ErrorResponse(tr("Unknown API path."))) }
        }
        webRoutes(app)
    }
}