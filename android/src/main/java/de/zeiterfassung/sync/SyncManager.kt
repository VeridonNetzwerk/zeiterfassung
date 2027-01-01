package de.zeiterfassung.sync

import de.zeiterfassung.shared.tr
import android.content.Context
import de.zeiterfassung.data.LocalStore
import de.zeiterfassung.db.AppDb
import de.zeiterfassung.db.RecordEntity
import de.zeiterfassung.db.ZJsonHolder
import de.zeiterfassung.security.TokenStore
import de.zeiterfassung.shared.RecordTypes
import de.zeiterfassung.shared.SyncMerge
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

    private companion object {
        /** The server accepts at most 5000 changes and 4 MB at once. */
        const val FULL_SYNC_CHUNK = 500
    }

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
                    connect(response.body<LoginResponse>().token, serverUrl)
                    null // Erfolg
                }
                401 -> tr("Username or password is incorrect.")
                429 -> tr("Too many attempts. Please try again later.")
                else -> tr("The server responded with {0}: {1}", response.status.value, errorMessage(response))
            }
        } catch (e: Exception) {
            tr("Server unreachable: {0}", e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Moves to [serverUrl] with the existing device token. Works when the server kept its data
     * and only the address is new; any other server does not know the token.
     */
    suspend fun changeAddress(serverUrl: String): String? {
        val token = tokenStore.token() ?: return tr("Please sign in on your phone.")
        return try {
            val response = postSync(serverUrl, token, SyncRequest(since = Long.MAX_VALUE))
            when (response.status.value) {
                200 -> {
                    response.body<SyncResponse>() // fails if something else answers at this address
                    connect(token, serverUrl)
                    null
                }
                401 -> tr("This server does not know your sign-in yet. Please enter username and password.")
                else -> tr("The server responded with {0}: {1}", response.status.value, errorMessage(response))
            }
        } catch (e: Exception) {
            tr("Server unreachable: {0}", e.message ?: e.javaClass.simpleName)
        }
    }

    /** Not during a running sync. The flag comes first: the server may be a new one. */
    private suspend fun connect(token: String, serverUrl: String) = mutex.withLock {
        store.setFullSyncPending(true)
        tokenStore.saveLogin(token, serverUrl)
        store.setLastSyncError("")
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
        if (serverUrl.isBlank()) return SyncResult.NotLoggedIn(tr("No server specified."))
        val token = tokenStore.token() ?: return SyncResult.NotLoggedIn(tr("Please sign in on your phone."))

        // Outbox senden: pro (type,id) nur die neueste Änderung, Dedup gegen den Stand in der DB.
        val pending = store.outboxEntries()
        val full = store.fullSyncPending()
        val since = if (full) 0L else store.lastRev()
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
            val response = postSync(serverUrl, token, SyncRequest(since = since, changes = changes))
            when (response.status.value) {
                200 -> {
                    var sync = response.body<SyncResponse>()
                    if (full) {
                        // Compare before applying: entries that are newer here must survive.
                        val push = SyncMerge.toPush(db.recordDao().getAll().map { it.toSyncRecord() }, sync.changes)
                        val newerHere = push.mapTo(HashSet()) { it.type to it.id }
                        applyIncoming(sync.changes.filter { (it.type to it.id) !in newerHere })
                        for (part in push.chunked(FULL_SYNC_CHUNK)) {
                            val next = postSync(serverUrl, token, SyncRequest(since = sync.rev, changes = part))
                            if (next.status.value != 200) {
                                // The flag stays set, so the next run compares everything again.
                                val message = tr("The server responded with {0}: {1}", next.status.value, errorMessage(next))
                                store.setLastSyncError(message)
                                return SyncResult.ServerError(message)
                            }
                            sync = next.body<SyncResponse>()
                            applyIncoming(sync.changes)
                        }
                    } else {
                        applyIncoming(sync.changes)
                    }
                    store.setLastRev(sync.rev)
                    if (full) store.setFullSyncPending(false)
                    // Nur die gesendeten Einträge entfernen. Kamen während des
                    // POSTs neue lokale Änderungen herein, bleiben sie in der
                    // Outbox und gehen beim nächsten Lauf nicht verloren.
                    store.clearOutbox(pending.map { it.autoId })
                    store.setLastSyncSuccess(System.currentTimeMillis())
                    SyncResult.Ok(sync.rev, sync.changes.size)
                }
                401 -> {
                    store.setLastSyncError(tr("Session expired – please sign in again."))
                    SyncResult.NotLoggedIn(tr("Session expired – please sign in again."))
                }
                else -> {
                    val message = tr("The server responded with {0}: {1}", response.status.value, errorMessage(response))
                    store.setLastSyncError(message)
                    SyncResult.ServerError(message)
                }
            }
        } catch (e: Exception) {
            val message = tr("Server unreachable – will try again later.")
            store.setLastSyncError(message)
            SyncResult.NetworkError(message)
        }
    }

    private suspend fun postSync(serverUrl: String, token: String, request: SyncRequest): HttpResponse =
        httpClient().post(serverUrl.trim().trimEnd('/') + "/api/v1/sync") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(request)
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
        runCatching { response.body<ErrorResponse>().error }.getOrNull().orEmpty().ifEmpty { tr("Unknown error.") }
}

