package de.zeiterfassung.server

import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable

// ---- Antwort-/Anfrage-Typen nach API-Vertrag ----

@Serializable data class SetupRequest(val username: String, val password: String)
@Serializable data class LoginRequest(val username: String, val password: String, val deviceName: String = "")
@Serializable data class PasswordRequest(val current: String, val next: String)
@Serializable data class OkResponse(val ok: Boolean = true)
@Serializable data class HealthResponse(val ok: Boolean, val hasUser: Boolean, val apkAvailable: Boolean = false)
@Serializable data class AppLoginResponse(val token: String, val deviceId: String)
@Serializable data class SessionInfo(
    val username: String,
    val csrf: String?,
    val kind: String,
    val deviceName: String,
    val created: Long,
    val lastUsed: Long,
)
@Serializable data class DeviceInfo(val deviceId: String, val kind: String, val name: String, val created: Long, val lastUsed: Long)
@Serializable data class ErrorResponse(val error: String)

/** Name des Sitzungs-Cookies für das Webinterface. */
const val SESSION_COOKIE = "ze_session"

/** Länge der Geräte-ID (Anfang des Token-Hashes, wie in der Geräte-Liste). */
const val DEVICE_ID_LENGTH = 12

private const val WEB_SESSION_IDLE_MS = 30L * 24 * 3600 * 1000
private const val SESSION_TOUCH_MS = 60_000L

private val devicePattern = Regex("^[0-9a-f]{" + DEVICE_ID_LENGTH + "}$")

private fun ApplicationCall.clientIp(): String = request.origin.remoteHost

private fun ApplicationCall.isHttps(app: App): Boolean = when (app.config.secureCookies) {
    "true" -> true
    "false" -> false
    else -> request.origin.scheme == "https"
}

/** Legt eine Sitzung an und gibt (Token, Zeile) zurück; der Server nur den Hash. */
private fun ApplicationCall.newSession(app: App, kind: String, name: String): Pair<String, SessionRow> {
    val token = Crypto.newToken()
    val now = app.clock()
    val row = SessionRow(Crypto.sha256(token), kind, name, now, now, if (kind == "web") Crypto.newToken() else null)
    app.db.addSession(row)
    return token to row
}

private fun ApplicationCall.setSessionCookie(app: App, token: String) {
    response.cookies.append(
        Cookie(
            name = SESSION_COOKIE,
            value = token,
            maxAge = (WEB_SESSION_IDLE_MS / 1000).toInt(),
            path = "/",
            secure = isHttps(app),
            httpOnly = true,
            extensions = mapOf("SameSite" to "Strict"),
        )
    )
}

/** Prüft das Login-Limiter-Kontingent für IP und Konto. */
private fun ApplicationCall.checkLoginAttempts(app: App, username: String) {
    if (app.limiter.blocked("ip:" + clientIp()) || app.limiter.blocked("user:" + username.trim().lowercase())) {
        throw ApiError(HttpStatusCode.TooManyRequests, "Zu viele Fehlversuche. Bitte in 15 Minuten erneut versuchen.")
    }
}

/**
 * Anmeldung für alle geschützten /api/v1-Routen: Gerätetoken per Bearer (App) oder
 * Sitzungs-Cookie (Web). Cookie-Anfragen außerhalb von GET brauchen zusätzlich den
 * CSRF-Header; der Token kommt aus GET /session.
 */
fun ApplicationCall.auth(app: App): SessionRow {
    val now = app.clock()
    val bearer = request.headers[HttpHeaders.Authorization]
        ?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotEmpty() }
    if (bearer != null) {
        val s = app.db.session(Crypto.sha256(bearer))?.takeIf { it.kind == "device" }
            ?: throw ApiError(HttpStatusCode.Unauthorized, "Nicht angemeldet.")
        if (now - s.lastUsed > SESSION_TOUCH_MS) app.db.touchSession(s.tokenHash, now)
        return s
    }
    val cookie = request.cookies[SESSION_COOKIE]
        ?: throw ApiError(HttpStatusCode.Unauthorized, "Nicht angemeldet.")
    val s = app.db.session(Crypto.sha256(cookie))?.takeIf { it.kind == "web" }
        ?: throw ApiError(HttpStatusCode.Unauthorized, "Nicht angemeldet.")
    if (now - s.lastUsed > WEB_SESSION_IDLE_MS) {
        app.db.deleteSession(s.tokenHash)
        throw ApiError(HttpStatusCode.Unauthorized, "Sitzung abgelaufen. Bitte neu anmelden.")
    }
    if (request.httpMethod != HttpMethod.Get) {
        val header = request.headers["X-CSRF-Token"] ?: ""
        if (s.csrf == null || !Crypto.safeEquals(header, s.csrf)) {
            throw ApiError(HttpStatusCode.Forbidden, "Ungültige Anfrage (CSRF). Bitte Seite neu laden.")
        }
    }
    if (now - s.lastUsed > SESSION_TOUCH_MS) app.db.touchSession(s.tokenHash, now)
    return s
}

/** Prüft Passwort und Limiters und liefert den Benutzernamen. */
private fun ApplicationCall.checkCredentials(app: App, req: LoginRequest): String {
    val username = req.username.trim()
    checkLoginAttempts(app, username)
    val user = app.db.user()
    val ok = if (user != null && user.first == username) {
        Crypto.checkPassword(req.password, user.second)
    } else {
        Crypto.checkPassword(req.password, Crypto.dummyHash) // Antwortzeit konstant halten
        false
    }
    if (!ok) {
        app.limiter.fail("ip:" + clientIp())
        app.limiter.fail("user:" + username.lowercase())
        throw ApiError(HttpStatusCode.Unauthorized, "Benutzername oder Passwort ist falsch.")
    }
    app.limiter.reset("ip:" + clientIp())
    app.limiter.reset("user:" + username.lowercase())
    return username
}

/** Einrichtung, Anmeldung, Sitzung, Geräte und Passwortwechsel. */
fun Route.authRoutes(app: App) {
    get("/health") {
        call.respond(HealthResponse(ok = true, hasUser = app.db.hasUser(), apkAvailable = app.config.apkFile() != null))
    }

    post("/setup") {
        call.ensureBodyLimit()
        val req = call.receive<SetupRequest>()
        val ipKey = "ip:" + call.clientIp()
        if (app.limiter.blocked(ipKey)) {
            throw ApiError(HttpStatusCode.TooManyRequests, "Zu viele Fehlversuche. Bitte in 15 Minuten erneut versuchen.")
        }
        val name = req.username.trim()
        if (name.isEmpty() || name.length > 64) {
            app.limiter.fail(ipKey)
            badRequest("Bitte einen Benutzernamen mit 1 bis 64 Zeichen eingeben.")
        }
        PasswordRules.check(req.password)?.let {
            app.limiter.fail(ipKey)
            badRequest(it)
        }
        if (!app.db.createUser(name, Crypto.hashPassword(req.password))) {
            throw ApiError(HttpStatusCode.Conflict, "Die Einrichtung ist schon erledigt.")
        }
        app.limiter.reset(ipKey)
        // Nach der Einrichtung ist das Browser-Fenster direkt angemeldet.
        val (token, _) = call.newSession(app, "web", "Browser")
        call.setSessionCookie(app, token)
        call.respond(HttpStatusCode.Created, OkResponse())
    }

    post("/login") {
        call.ensureBodyLimit()
        val req = call.receive<LoginRequest>()
        call.checkCredentials(app, req)
        app.db.expireSessions("web", app.clock() - WEB_SESSION_IDLE_MS)
        val (token, _) = call.newSession(app, "web", "Browser")
        call.setSessionCookie(app, token)
        call.respond(OkResponse())
    }

    post("/app/login") {
        call.ensureBodyLimit()
        val req = call.receive<LoginRequest>()
        call.checkCredentials(app, req)
        val name = req.deviceName.trim().take(80).ifEmpty { "Android-Gerät" }
        val (token, row) = call.newSession(app, "device", name)
        call.respond(AppLoginResponse(token, row.tokenHash.take(DEVICE_ID_LENGTH)))
    }

    post("/logout") {
        val s = call.auth(app)
        app.db.deleteSession(s.tokenHash)
        // Cookie sofort entfernen (Max-Age=0), ohne die veraltete appendExpired-Hilfe.
        call.response.cookies.append(Cookie(SESSION_COOKIE, "", maxAge = 0, path = "/"))
        call.respond(HttpStatusCode.NoContent)
    }

    get("/session") {
        val s = call.auth(app)
        call.respond(SessionInfo(app.db.user()?.first ?: "", s.csrf, s.kind, s.name, s.created, s.lastUsed))
    }

    get("/devices") {
        call.auth(app)
        call.respond(
            app.db.sessions().map {
                DeviceInfo(it.tokenHash.take(DEVICE_ID_LENGTH), it.kind, it.name, it.created, it.lastUsed)
            }
        )
    }

    delete("/devices/{deviceId}") {
        call.auth(app)
        val id = call.parameters["deviceId"].orEmpty()
        if (!devicePattern.matches(id)) badRequest("Unbekannte Geräte-ID.")
        app.db.deleteSessionByPrefix(id)
        call.respond(HttpStatusCode.NoContent)
    }

    post("/password") {
        call.ensureBodyLimit()
        val s = call.auth(app)
        val req = call.receive<PasswordRequest>()
        val user = app.db.user() ?: throw ApiError(HttpStatusCode.Unauthorized, "Es ist kein Benutzer eingerichtet.")
        if (!Crypto.checkPassword(req.current, user.second)) {
            throw ApiError(HttpStatusCode.Unauthorized, "Das bisherige Passwort ist falsch.")
        }
        PasswordRules.check(req.next)?.let { badRequest(it) }
        app.db.setPassword(Crypto.hashPassword(req.next))
        // Alle anderen Sitzungen und Geräte abmelden, nur die aktuelle bleibt.
        app.db.deleteSessionsExcept(s.tokenHash)
        call.respond(HttpStatusCode.NoContent)
    }
}