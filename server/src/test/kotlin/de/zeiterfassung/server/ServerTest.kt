package de.zeiterfassung.server

import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Origin
import de.zeiterfassung.shared.RecordTypes
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.shared.SyncRecord
import de.zeiterfassung.shared.SyncRequest
import de.zeiterfassung.shared.SyncResponse
import de.zeiterfassung.shared.ZJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Integrationstests mit echter Db in einem temporären Ordner und eigenem Config je Test. */
class ServerTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun newApp(): App {
        val dir = Files.createTempDirectory("ze-test").toFile()
        return App(Config(dir, 0, zone, 3, 3, null, null, "auto", false))
    }

    private fun shiftRecord(id: String, start: Long, end: Long, updatedAt: Long, note: String = "") = SyncRecord(
        RecordTypes.SHIFT, id,
        ZJson.encodeToJsonElement(Shift.serializer(), Shift(id, start, end, note = note, origin = Origin.MANUAL)),
        updatedAt,
    )

    private fun ApplicationTestBuilder.jsonClient(): HttpClient =
        createClient { install(ContentNegotiation) { json(ZJson) } }

    /** Der erste Teil des Sitzungs-Cookies, wie er im Header zurückkommt. */
    private fun HttpResponse.sessionCookie(): String =
        headers.getAll(HttpHeaders.SetCookie)!!.first { it.startsWith("$SESSION_COOKIE=") }.substringBefore(";")

    private suspend fun ApplicationTestBuilder.richteEinrichtungEin(client: HttpClient) {
        val setup = client.post("/api/v1/setup") {
            contentType(ContentType.Application.Json); setBody(SetupRequest("flo", "ein-langes-passwort"))
        }
        assertEquals(HttpStatusCode.Created, setup.status)
    }

    @Test
    fun `Health-meldet-ob-ein-Benutzer-da-ist`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()

        val leer = client.get("/api/v1/health").body<HealthResponse>()
        assertTrue(leer.ok)
        assertFalse(leer.hasUser)

        richteEinrichtungEin(client)
        assertTrue(client.get("/api/v1/health").body<HealthResponse>().hasUser)
    }

    @Test
    fun `Einrichtung-lehnt-schwache-Passwoerter-und-doppelte-Einrichtung-ab`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()

        assertEquals(
            HttpStatusCode.BadRequest,
            client.post("/api/v1/setup") { contentType(ContentType.Application.Json); setBody(SetupRequest("flo", "kurz")) }.status
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            client.post("/api/v1/setup") { contentType(ContentType.Application.Json); setBody(SetupRequest("", "ein-langes-passwort")) }.status
        )
        val setup = client.post("/api/v1/setup") {
            contentType(ContentType.Application.Json); setBody(SetupRequest("flo", "ein-langes-passwort"))
        }
        assertEquals(HttpStatusCode.Created, setup.status)
        assertTrue(setup.sessionCookie().startsWith("$SESSION_COOKIE="))
        assertEquals(
            HttpStatusCode.Conflict,
            client.post("/api/v1/setup") { contentType(ContentType.Application.Json); setBody(SetupRequest("x", "noch-ein-passwort")) }.status
        )
    }

    @Test
    fun `Sync-Roundtrip-mit-steigender-Revision-und-Verlauf`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        val login = client.post("/api/v1/app/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort", "Pixel"))
        }.body<AppLoginResponse>()
        assertTrue(login.deviceId.isNotEmpty())

        val start = 1_790_000_000_000L
        val r1 = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(0, listOf(shiftRecord("a", start, start + 3_600_000, 1, "v1"), shiftRecord("a", start, start + 7_200_000, 2, "v2"))))
        }.body<SyncResponse>()
        assertEquals(2, r1.rev) // Jede Änderung erhöht die Revision.
        assertEquals(1, r1.changes.size)

        // Zweiter Datensatz: Revision steigt weiter.
        val r2 = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(r1.rev, listOf(shiftRecord("b", start + 8 * 3_600_000, start + 9 * 3_600_000, 3))))
        }.body<SyncResponse>()
        assertEquals(3, r2.rev)
        assertEquals(1, r2.changes.size)

        // Eine ältere Änderung überschreibt den neueren Stand nicht, landet aber im Verlauf.
        val alt = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(r2.rev, listOf(shiftRecord("a", start, start + 60_000, 1, "alt"))))
        }.body<SyncResponse>()
        assertEquals(3, alt.rev)
        assertTrue(alt.changes.isEmpty())
        val shift = ZJson.decodeFromJsonElement(Shift.serializer(), app.db.record(RecordTypes.SHIFT, "a")!!.data!!)
        assertEquals("v2", shift.note)
        assertEquals(3, app.db.history(RecordTypes.SHIFT, "a").size)
        assertEquals(3, app.db.currentRev())

        // Reiner Pull: alles seit 0 und nichts seit der aktuellen Revision.
        val pull = client.get("/api/v1/sync?since=0") { bearerAuth(login.token) }.body<SyncResponse>()
        assertEquals(3, pull.rev)
        assertEquals(2, pull.changes.size)
        val leer = client.get("/api/v1/sync?since=3") { bearerAuth(login.token) }.body<SyncResponse>()
        assertTrue(leer.changes.isEmpty())

        // Verlauf ist nur lesbar und nicht veränderbar.
        assertEquals(3, client.get("/api/v1/history/shift/a") { bearerAuth(login.token) }.body<List<HistoryEntry>>().size)
        val tamper = runCatching { app.db.tx { createStatement().use { it.execute("DELETE FROM history") } } }
        assertTrue(tamper.isFailure)

        // Unbekannter Typ wird mit 400 abgelehnt.
        val evil = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(0, listOf(SyncRecord("evil", "x", null, 1))))
        }
        assertEquals(HttpStatusCode.BadRequest, evil.status)
    }

    @Test
    fun `Unangemeldete-und-falsche-Anmeldungen-werden-abgelehnt`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()

        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/session").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/session") { bearerAuth("falsch-falsch") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/sync").status)

        richteEinrichtungEin(client)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/v1/login") { contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "falsch-falsch")) }.status
        )
    }

    @Test
    fun `Web-Sitzung-braucht-CSRF-und-monat-liefert-Summary-PDF-und-CSV`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        val resp = client.post("/api/v1/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort"))
        }
        assertEquals(HttpStatusCode.OK, resp.status)
        val cookie = resp.sessionCookie()
        assertTrue(resp.headers.getAll(HttpHeaders.SetCookie)!!.first().contains("HttpOnly"))
        assertTrue(resp.headers.getAll(HttpHeaders.SetCookie)!!.first().contains("SameSite=Strict"))

        val info = client.get("/api/v1/session") { header(HttpHeaders.Cookie, cookie) }.body<SessionInfo>()
        assertEquals("flo", info.username)
        assertEquals("web", info.kind)
        assertTrue(info.csrf != null && info.csrf.isNotEmpty())

        // Ohne CSRF-Header keine Änderung per Cookie.
        val ohneCsrf = client.post("/api/v1/sync") {
            header(HttpHeaders.Cookie, cookie); contentType(ContentType.Application.Json); setBody(SyncRequest())
        }
        assertEquals(HttpStatusCode.Forbidden, ohneCsrf.status)

        // Mit CSRF-Header klappt es.
        val start = System.currentTimeMillis() - 10 * 3_600_000L
        val ok = client.post("/api/v1/sync") {
            header(HttpHeaders.Cookie, cookie); header("X-CSRF-Token", info.csrf)
            contentType(ContentType.Application.Json)
            setBody(SyncRequest(0, listOf(shiftRecord("w1", start, start + 3_600_000, 5, "nachgetragen"))))
        }
        assertEquals(HttpStatusCode.OK, ok.status)

        // Monatsdetail, PDF und CSV.
        val ym = app.calc.monthOf(ZJson.decodeFromJsonElement(Shift.serializer(), app.db.record(RecordTypes.SHIFT, "w1")!!.data!!))
        val detail = client.get("/api/v1/month/$ym") { header(HttpHeaders.Cookie, cookie) }.body<MonthResponse>()
        assertEquals(1, detail.shifts.size)
        assertEquals("w1", detail.shifts.first().id)
        // Eine Änderung wurde gepusht: die Historien-Zählung der Schicht ist 1.
        assertEquals(1, detail.changed["w1"])

        val pdf = client.get("/api/v1/export/$ym/pdf") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, pdf.status)
        assertEquals("application/pdf", pdf.headers[HttpHeaders.ContentType]?.substringBefore(";"))
        assertEquals("%PDF", pdf.body<ByteArray>().take(4).toByteArray().decodeToString())

        val csv = client.get("/api/v1/export/$ym/csv") { header(HttpHeaders.AcceptLanguage, "de-DE"); header(HttpHeaders.Cookie, cookie) }.body<String>()
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("Datum;Beginn"))
        assertTrue(csv.contains(Format.date(start, zone)))
    }

    @Test
    fun `Geraetetoken-wird-angezeigt-und-widerrufen`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        val login = client.post("/api/v1/app/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort", "Pixel 8"))
        }.body<AppLoginResponse>()

        val geräte = client.get("/api/v1/devices") { bearerAuth(login.token) }.body<List<DeviceInfo>>()
        // Die Einrichtung hinterlässt eine Browser-Sitzung; das Gerät kommt zusätzlich dazu.
        assertEquals(2, geräte.size)
        val device = geräte.first { it.kind == "device" }
        assertEquals(login.deviceId, device.deviceId)
        assertEquals("Pixel 8", device.name)

        assertEquals(
            HttpStatusCode.NoContent,
            client.delete("/api/v1/devices/${login.deviceId}") { bearerAuth(login.token) }.status
        )
        // Nach dem Widerruf ist der Token wertlos.
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/session") { bearerAuth(login.token) }.status)
        assertTrue(app.db.sessions().none { it.tokenHash.startsWith(login.deviceId) })
    }

    @Test
    fun `Passwort-wechseln-prueft-altes-Passwort-und-Regeln`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        val login = client.post("/api/v1/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort"))
        }
        val cookie = login.sessionCookie()
        val csrf = client.get("/api/v1/session") { header(HttpHeaders.Cookie, cookie) }.body<SessionInfo>().csrf!!

        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/v1/password") {
                header(HttpHeaders.Cookie, cookie); header("X-CSRF-Token", csrf)
                contentType(ContentType.Application.Json); setBody(PasswordRequest("falsch", "ein-langes-passwort-zwei"))
            }.status
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            client.post("/api/v1/password") {
                header(HttpHeaders.Cookie, cookie); header("X-CSRF-Token", csrf)
                contentType(ContentType.Application.Json); setBody(PasswordRequest("ein-langes-passwort", "kurz"))
            }.status
        )
        assertEquals(
            HttpStatusCode.NoContent,
            client.post("/api/v1/password") {
                header(HttpHeaders.Cookie, cookie); header("X-CSRF-Token", csrf)
                contentType(ContentType.Application.Json); setBody(PasswordRequest("ein-langes-passwort", "ein-langes-passwort-zwei"))
            }.status
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/v1/login") { contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort")) }.status
        )
        assertEquals(HttpStatusCode.OK, client.post("/api/v1/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort-zwei"))
        }.status)
    }

    @Test
    fun `Login-Limiter-bremst-nach-vielen-Fehlversuchen-ab`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        repeat(10) {
            client.post("/api/v1/login") {
                contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "falsch-$it-falsch"))
            }
        }
        val gebremst = client.post("/api/v1/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort"))
        }
        assertEquals(HttpStatusCode.TooManyRequests, gebremst.status)
    }

    @Test
    fun `Backups-auflisten-erstellen-und-laden`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)

        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/backups").status)

        val login = client.post("/api/v1/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort"))
        }
        val cookie = login.sessionCookie()
        val csrf = client.get("/api/v1/session") { header(HttpHeaders.Cookie, cookie) }.body<SessionInfo>().csrf!!

        assertTrue(client.get("/api/v1/backups") { header(HttpHeaders.Cookie, cookie) }.body<List<BackupInfo>>().isEmpty())

        val info = client.post("/api/v1/backups") {
            header(HttpHeaders.Cookie, cookie); header("X-CSRF-Token", csrf)
        }.body<BackupInfo>()
        assertTrue(info.size > 0)
        assertEquals(1, client.get("/api/v1/backups") { header(HttpHeaders.Cookie, cookie) }.body<List<BackupInfo>>().size)

        val download = client.get("/api/v1/backups/${info.name}") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.OK, download.status)
        assertEquals("SQLite format 3", download.body<ByteArray>().take(15).toByteArray().decodeToString())

        // Unbekannte oder missbräuchliche Namen werden abgelehnt.
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/api/v1/backups/unbekannt.db") { header(HttpHeaders.Cookie, cookie) }.status
        )
    }

    @Test
    fun `SPA-Startseite-Fallback-und-API-404`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()

        val start = client.get("/")
        assertEquals(HttpStatusCode.OK, start.status)
        assertTrue(start.body<String>().contains("Zeiterfassung"))

        // Unbekannte Pfade fallen auf die SPA zurück.
        val fallback = client.get("/einstellungen")
        assertEquals(HttpStatusCode.OK, fallback.status)
        assertTrue(fallback.body<String>().contains("Zeiterfassung"))

        // Statische Dateien werden direkt ausgeliefert (kein SPA-Fallback, richtiger Typ).
        val css = client.get("/style.css")
        assertEquals(HttpStatusCode.OK, css.status)
        assertTrue(css.headers[HttpHeaders.ContentType]?.startsWith("text/css") == true)
        assertTrue(!css.body<String>().contains("<!doctype html>"))
        val js = client.get("/app.js")
        assertEquals(HttpStatusCode.OK, js.status)
        assertTrue(js.headers[HttpHeaders.ContentType]?.contains("javascript") == true)

        // Unbekannte API-Pfade liefern klares JSON-404.
        val api = client.get("/api/v1/unbekannt")
        assertEquals(HttpStatusCode.NotFound, api.status)
        assertTrue(api.body<ErrorResponse>().error.isNotEmpty())
    }

    @Test
    fun `Krank-und-Urlaub-werden-synchronisiert-und-im-Monat-gezaehlt`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)
        val login = client.post("/api/v1/app/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort", "Pixel"))
        }.body<AppLoginResponse>()
        val absence = de.zeiterfassung.shared.Absence("k1", "2026-11-16", de.zeiterfassung.shared.AbsenceKind.SICK, 360)
        val record = SyncRecord(RecordTypes.ABSENCE, "k1", ZJson.encodeToJsonElement(de.zeiterfassung.shared.Absence.serializer(), absence), 1)
        val r = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(0, listOf(record)))
        }
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        val month = app.monthDetail(java.time.YearMonth.of(2026, 11))
        assertEquals(360L, month.summary.absenceMinutes)
        assertEquals(1, month.absences.size)

        // Falsche ID im Inhalt wird abgelehnt.
        val falsch = record.copy(id = "anders")
        val r2 = client.post("/api/v1/sync") {
            bearerAuth(login.token); contentType(ContentType.Application.Json)
            setBody(SyncRequest(0, listOf(falsch)))
        }
        assertEquals(HttpStatusCode.BadRequest, r2.status)
    }

    @Test
    fun `Backup wiederherstellen bringt alte Daten als neue Aenderungen zurueck`() = testApplication {
        val app = newApp()
        application { module(app) }
        val client = jsonClient()
        richteEinrichtungEin(client)
        val token = client.post("/api/v1/app/login") {
            contentType(ContentType.Application.Json); setBody(LoginRequest("flo", "ein-langes-passwort", "Pixel"))
        }.body<AppLoginResponse>().token
        app.db.applyChanges(listOf(shiftRecord("a", 1_000_000, 5_000_000, 1, "alt"), shiftRecord("b", 6_000_000, 9_000_000, 1)), "Pixel", 1)
        val backup = java.io.File.createTempFile("backup", ".db").also { it.delete(); app.db.backupTo(it) }
        val before = app.db.currentRev()
        app.db.applyChanges(
            listOf(shiftRecord("a", 1_000_000, 5_000_000, 2, "neu"), shiftRecord("b", 0, 0, 2).copy(data = null, deleted = true), shiftRecord("c", 10_000_000, 12_000_000, 2)),
            "Pixel", 2,
        )

        suspend fun upload(bytes: ByteArray, auth: String?) = client.post("/api/v1/backups/restore") {
            auth?.let { bearerAuth(it) }; contentType(ContentType.Application.OctetStream); setBody(bytes)
        }
        assertEquals(HttpStatusCode.Unauthorized, upload(backup.readBytes(), null).status)
        assertEquals(HttpStatusCode.BadRequest, upload("keine Datenbank".toByteArray(), token).status)
        val r = upload(backup.readBytes(), token)
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        assertEquals(3, r.body<RestoreResponse>().changes)

        val live = app.dataset().shifts.associateBy { it.id }
        assertEquals(setOf("a", "b"), live.keys)
        assertEquals("alt", live.getValue("a").note)
        // Other devices get everything with the next sync, and the history is complete.
        assertEquals(setOf("a", "b", "c"), app.db.recordsSince(before + 3).map { it.id }.toSet())
        assertEquals(3, app.db.history(RecordTypes.SHIFT, "a").size)
        assertEquals(1, app.backups.list().size)
        assertTrue(app.db.hasUser())
        backup.delete()
    }

    @Test
    fun `Sprachen Laender und Feiertage werden ausgeliefert`() = testApplication {
        val app = newApp()
        application { module(app) }
        for (path in listOf("/lang/de.json", "/lang/zh-TW.json", "/countries.json", "/holidays/DE.json")) {
            val r = client.get(path)
            assertEquals(HttpStatusCode.OK, r.status, path)
            assertTrue(r.headers[HttpHeaders.ContentType]!!.contains("json"), path)
        }
        val german = client.get("/api/v1/session") { header(HttpHeaders.AcceptLanguage, "de-DE,de;q=0.9") }.bodyAsText()
        assertTrue("angemeldet" in german.lowercase(), german)
        val english = client.get("/api/v1/session") { header(HttpHeaders.AcceptLanguage, "en-US") }.bodyAsText()
        assertTrue("signed in" in english.lowercase(), english)
    }

    @Test
    fun `PDF enthaelt eingebettete Schriften fuer alle Sprachen`() {
        val now = 1_797_000_000_000
        for (lang in de.zeiterfassung.shared.I18n.LANGUAGES.keys) {
            de.zeiterfassung.shared.I18n.use(lang)
            Format.use(lang, "DE", "EUR")
            val pdf = Export(zone).monthPdf(de.zeiterfassung.shared.Dataset(), YearMonth.of(2026, 12), now)
            System.getenv("ZE_PDF_OUT")?.let { java.io.File(it, "$lang.pdf").writeBytes(pdf) }
            assertTrue(pdf.size > 1000, lang)
        }
    }
}
