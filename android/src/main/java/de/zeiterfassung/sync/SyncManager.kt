package de.zeiterfassung.sync

import android.content.Context
import de.zeiterfassung.data.LocalStore
import de.zeiterfassung.db.AppDb
import de.zeiterfassung.db.RecordEntity
import de.zeiterfassung.db.ZJsonHolder
import de.zeiterfassung.security.TokenStore
import de.zeiterfassung.shared.RecordTypes
import de.zeiterfassung.shared.SyncRecord
import de.zeiterfassung.shared.SyncRequest
import de.zeiterfassung.shared.SyncResponse
import de.zeiterfassung.shared.ZJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Ergebnis eines Sync-Laufs, für die Statusanzeige in der UI. */
sealed class SyncResult {
    data class Ok(val rev: Long, val applied: Int) : SyncResult()
    data class NotLoggedIn(val message: String) : SyncResult()
    data class NetworkError(val message: String) : SyncResult()
    data class ServerError(val message: String) : SyncResult()
}

@Serializable
private data class LoginRequest(val username: String, val password: String, val deviceName: String)

@Serializable
private data class LoginResponse(val token: String, val deviceId: String = "")

@Serializable
private data class ErrorResponse(val error: String = "")

/**
 * Spricht den Server: Gerätetoken-Anmeldung und Sync (Push der Outbox + Pull seit
 * lastRev). Incoming-Änderungen ersetzen den lokalen Datensatz nur, wenn er nicht
 * neuer ist (updatedAt ≥ lokal), damit nichts verloren geht.
 */
class SyncManager(
    private val store: LocalStore,
    private val db: AppDb,
    private val tokenStore: TokenStore,
) {

    private val mutex = Mutex()

    private var client: HttpClient? = null

    private fun httpClient(): HttpClient = client ?: HttpClient(CIO) {
        install(ContentNegotiation) { json(ZJson) }
    }.also { client = it }

    /** Anmeldung: Benutzer + Passwort → langlebiges Gerätetoken (verschlüsselt gespeichert). */
    suspend fun login(serverUrl: String, username: String, password: String): String? {
        val url = serverUrl.trim().trimEnd('/') + "/api/v1/app/login"
        val deviceName = tokenStore.deviceName(db)
        return try {
            val response = httpClient().post(url) {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                setBody(LoginRequest(username.trim(), password, deviceName))
            }
            when (response.status.value) {
                200 -> {
                    val body = response.body<LoginResponse>()
                    tokenStore.saveToken(body.token)
                    tokenStore.setServerUrl(serverUrl.trim())
                    null // Erfolg
                }
                401 -> "Benutzername oder Passwort ist falsch."
                429 -> "Zu viele Versuche. Bitte später erneut versuchen."
                else -> "Server antwortet mit ${response.status.value}: ${errorMessage(response)}"
            }
        } catch (e: Exception) {
            "Server nicht erreichbar: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    suspend fun logout() {
        tokenStore.clearToken()
    }

    /**
     * Ein Sync-Lauf: Outbox als Änderungen POST /api/v1/sync {since, changes},
     * Antwort {rev, changes} anwenden, lastRev speichern, Outbox leeren.
     */
    suspend fun syncOnce(): SyncResult = mutex.withLock {
        val serverUrl = tokenStore.serverUrl()
        if (serverUrl.isBlank()) return SyncResult.NotLoggedIn("Kein Server angegeben.")
        val token = tokenStore.token() ?: return SyncResult.NotLoggedIn("Bitte auf dem Handy anmelden.")

        // Outbox senden: pro (type,id) nur die neueste Änderung, Dedup gegen den Stand in der DB.
        val pending = store.outboxEntries()
        val since = store.lastRev()
        val changes = pending.map { entry ->
            val local = db.recordDao().get(entry.type, entry.id)
            SyncRecord(
                type = entry.type,
                id = entry.id,
                data = if (entry.deleted || entry.dataJson.isEmpty()) null
                       else runCatching { ZJson.parseToJsonElement(entry.dataJson) }.getOrNull(),
                updatedAt = entry.updatedAt,
                deleted = entry.deleted,
                device = tokenStore.deviceName(db),
                rev = local?.syncedRev ?: 0,
            )
        }

        return try {
            val response: HttpResponse = httpClient().post(serverUrl.trim().trimEnd('/') + "/api/v1/sync") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(SyncRequest(since = since, changes = changes))
            }
            when (response.status.value) {
                200 -> {
                    val sync = response.body<SyncResponse>()
                    applyIncoming(sync.changes)
                    store.setLastRev(sync.rev)
                    // Nur die gesendeten Einträge entfernen. Kamen während des
                    // POSTs neue lokale Änderungen herein, bleiben sie in der
                    // Outbox und gehen beim nächsten Lauf nicht verloren.
                    store.clearOutbox(pending.map { it.autoId })
                    store.setLastSyncSuccess(System.currentTimeMillis())
                    SyncResult.Ok(sync.rev, sync.changes.size)
                }
                401 -> {
                    store.setLastSyncError("Anmeldung abgelaufen – bitte neu anmelden.")
                    SyncResult.NotLoggedIn("Anmeldung abgelaufen – bitte neu anmelden.")
                }
                else -> {
                    val message = "Server antwortet mit ${response.status.value}: ${errorMessage(response)}"
                    store.setLastSyncError(message)
                    SyncResult.ServerError(message)
                }
            }
        } catch (e: Exception) {
            val message = "Server nicht erreichbar – es wird später erneut versucht."
            store.setLastSyncError(message)
            SyncResult.NetworkError(message)
        }
    }

    /**
     * Incoming-Änderungen anwenden: gelöschte Records entfernen (Grabstein bleibt als
     * Tombstone für weitere Syncs), neue/ neuere Datensätze ersetzen; ältere behält.
     */
    private suspend fun applyIncoming(changes: List<SyncRecord>) {
        val dao = db.recordDao()
        // Wichtig: ALLE Änderungen anwenden. Ein Cap würde Änderungen verwerfen,
        // obwohl lastRev danach auf den Server-Stand gesetzt wird – dann wären sie
        // auf diesem Gerät verloren.
        for (change in changes) {
            if (change.type !in RecordTypes.ALL || change.id.isEmpty()) continue
            val local = dao.get(change.type, change.id)
            if (change.deleted) {
                dao.upsert(
                    RecordEntity(
                        type = change.type,
                        id = change.id,
                        dataJson = local?.dataJson ?: "",
                        updatedAt = change.updatedAt,
                        deleted = true,
                        device = change.device,
                        syncedRev = change.rev,
                    )
                )
                continue
            }
            // Nur ersetzen, wenn die Incoming-Version nicht älter ist als die lokale.
            if (local != null && local.updatedAt > change.updatedAt && !local.deleted) continue
            dao.upsert(
                RecordEntity(
                    type = change.type,
                    id = change.id,
                    dataJson = change.data?.toString() ?: "",
                    updatedAt = change.updatedAt,
                    deleted = false,
                    device = change.device,
                    syncedRev = change.rev,
                )
            )
        }
    }

    private suspend fun errorMessage(response: HttpResponse): String =
        runCatching { response.body<ErrorResponse>().error }.getOrNull().orEmpty().ifEmpty { "Unbekannter Fehler." }
}

