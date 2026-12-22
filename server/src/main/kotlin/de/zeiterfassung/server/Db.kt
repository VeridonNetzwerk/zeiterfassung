package de.zeiterfassung.server

import de.zeiterfassung.shared.SyncRecord
import de.zeiterfassung.shared.ZJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

@Serializable
data class HistoryEntry(
    val seq: Long,
    val type: String,
    val id: String,
    val data: JsonElement?,
    val updatedAt: Long,
    val deleted: Boolean,
    val device: String?,
    val receivedAt: Long,
)

data class SessionRow(
    val tokenHash: String,
    val kind: String,
    val name: String,
    val created: Long,
    val lastUsed: Long,
    val csrf: String?,
)

/**
 * SQLite-Zugriff. Eine Instanz gehört einer Person, deshalb reicht eine einzige,
 * synchronisierte Verbindung.
 */
class Db(file: File) {
    private val conn: Connection

    init {
        file.absoluteFile.parentFile?.mkdirs()
        conn = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
        conn.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL")
            st.execute("PRAGMA foreign_keys=ON")
            st.execute("PRAGMA busy_timeout=5000")
            st.execute(
                """CREATE TABLE IF NOT EXISTS users(
                    id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE, pw_hash TEXT NOT NULL, created INTEGER NOT NULL)"""
            )
            st.execute(
                """CREATE TABLE IF NOT EXISTS sessions(
                    token_hash TEXT PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL,
                    created INTEGER NOT NULL, last_used INTEGER NOT NULL, csrf TEXT)"""
            )
            st.execute(
                """CREATE TABLE IF NOT EXISTS records(
                    type TEXT NOT NULL, id TEXT NOT NULL, data TEXT, updated_at INTEGER NOT NULL,
                    deleted INTEGER NOT NULL DEFAULT 0, device TEXT, rev INTEGER NOT NULL,
                    PRIMARY KEY(type, id))"""
            )
            st.execute("CREATE INDEX IF NOT EXISTS records_rev ON records(rev)")
            // Verlauf: wird nur angehängt, nie geändert oder gelöscht.
            st.execute(
                """CREATE TABLE IF NOT EXISTS history(
                    seq INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, id TEXT NOT NULL, data TEXT,
                    updated_at INTEGER NOT NULL, deleted INTEGER NOT NULL, device TEXT, received_at INTEGER NOT NULL)"""
            )
            st.execute("CREATE INDEX IF NOT EXISTS history_obj ON history(type, id)")
            st.execute(
                """CREATE TRIGGER IF NOT EXISTS history_no_update BEFORE UPDATE ON history
                   BEGIN SELECT RAISE(ABORT, 'history is append-only'); END"""
            )
            st.execute(
                """CREATE TRIGGER IF NOT EXISTS history_no_delete BEFORE DELETE ON history
                   BEGIN SELECT RAISE(ABORT, 'history is append-only'); END"""
            )
            st.execute("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        }
    }

    @Synchronized
    fun <T> tx(block: Connection.() -> T): T {
        conn.autoCommit = false
        try {
            val r = conn.block()
            conn.commit()
            return r
        } catch (e: Throwable) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = true
        }
    }

    // ---- Benutzer ----

    fun hasUser(): Boolean = tx { prepareStatement("SELECT 1 FROM users LIMIT 1").use { it.executeQuery().next() } }

    fun createUser(username: String, pwHash: String): Boolean = tx {
        if (prepareStatement("SELECT 1 FROM users LIMIT 1").use { it.executeQuery().next() }) return@tx false
        prepareStatement("INSERT INTO users(username, pw_hash, created) VALUES(?,?,?)").use {
            it.setString(1, username); it.setString(2, pwHash); it.setLong(3, System.currentTimeMillis()); it.executeUpdate()
        }
        true
    }

    fun user(): Pair<String, String>? = tx {
        prepareStatement("SELECT username, pw_hash FROM users LIMIT 1").use {
            val rs = it.executeQuery(); if (rs.next()) rs.getString(1) to rs.getString(2) else null
        }
    }

    fun setPassword(pwHash: String) = tx {
        prepareStatement("UPDATE users SET pw_hash = ?").use { it.setString(1, pwHash); it.executeUpdate() }
    }

    // ---- Sitzungen und Gerätetokens ----

    fun addSession(s: SessionRow) = tx {
        prepareStatement("INSERT INTO sessions(token_hash, kind, name, created, last_used, csrf) VALUES(?,?,?,?,?,?)").use {
            it.setString(1, s.tokenHash); it.setString(2, s.kind); it.setString(3, s.name)
            it.setLong(4, s.created); it.setLong(5, s.lastUsed); it.setString(6, s.csrf); it.executeUpdate()
        }
    }

    fun session(tokenHash: String): SessionRow? = tx {
        prepareStatement("SELECT token_hash, kind, name, created, last_used, csrf FROM sessions WHERE token_hash = ?").use {
            it.setString(1, tokenHash)
            val rs = it.executeQuery(); if (rs.next()) rs.toSession() else null
        }
    }

    fun touchSession(tokenHash: String, now: Long) = tx {
        prepareStatement("UPDATE sessions SET last_used = ? WHERE token_hash = ?").use {
            it.setLong(1, now); it.setString(2, tokenHash); it.executeUpdate()
        }
    }

    fun sessions(): List<SessionRow> = tx {
        prepareStatement("SELECT token_hash, kind, name, created, last_used, csrf FROM sessions ORDER BY last_used DESC").use {
            val rs = it.executeQuery(); buildList { while (rs.next()) add(rs.toSession()) }
        }
    }

    /** Löscht alle Sitzungen, deren Hash mit [prefix] beginnt (Präfix wird im Web als Geräte-ID gezeigt). */
    fun deleteSessionByPrefix(prefix: String): Int = tx {
        prepareStatement("DELETE FROM sessions WHERE substr(token_hash, 1, ?) = ?").use {
            it.setInt(1, prefix.length); it.setString(2, prefix); it.executeUpdate()
        }
    }

    fun deleteSession(tokenHash: String) = tx {
        prepareStatement("DELETE FROM sessions WHERE token_hash = ?").use { it.setString(1, tokenHash); it.executeUpdate() }
    }

    fun deleteSessionsExcept(tokenHash: String?) = tx {
        prepareStatement("DELETE FROM sessions WHERE token_hash IS NOT ?").use { it.setString(1, tokenHash); it.executeUpdate() }
    }

    fun expireSessions(kind: String, olderThan: Long) = tx {
        prepareStatement("DELETE FROM sessions WHERE kind = ? AND last_used < ?").use {
            it.setString(1, kind); it.setLong(2, olderThan); it.executeUpdate()
        }
    }

    private fun ResultSet.toSession() =
        SessionRow(getString(1), getString(2), getString(3), getLong(4), getLong(5), getString(6))

    // ---- Datensätze ----

    private fun Connection.nextRev(): Long {
        val cur = prepareStatement("SELECT value FROM meta WHERE key = 'rev'").use {
            val rs = it.executeQuery(); if (rs.next()) rs.getString(1).toLong() else 0L
        }
        val next = cur + 1
        prepareStatement("INSERT INTO meta(key, value) VALUES('rev', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value").use {
            it.setString(1, next.toString()); it.executeUpdate()
        }
        return next
    }

    fun currentRev(): Long = tx {
        prepareStatement("SELECT value FROM meta WHERE key = 'rev'").use {
            val rs = it.executeQuery(); if (rs.next()) rs.getString(1).toLong() else 0L
        }
    }

    /**
     * Übernimmt Änderungen: jede kommt in den Verlauf. Der aktuelle Stand wird nur ersetzt,
     * wenn die Änderung nicht älter ist als der gespeicherte Stand (jüngste gewinnt).
     */
    fun applyChanges(changes: List<SyncRecord>, device: String, receivedAt: Long) = tx {
        for (c in changes) {
            val dataText = c.data?.let { ZJson.encodeToString(JsonElement.serializer(), it) }
            prepareStatement("INSERT INTO history(type, id, data, updated_at, deleted, device, received_at) VALUES(?,?,?,?,?,?,?)").use {
                it.setString(1, c.type); it.setString(2, c.id); it.setString(3, dataText); it.setLong(4, c.updatedAt)
                it.setInt(5, if (c.deleted) 1 else 0); it.setString(6, device); it.setLong(7, receivedAt); it.executeUpdate()
            }
            val existing = prepareStatement("SELECT updated_at FROM records WHERE type = ? AND id = ?").use {
                it.setString(1, c.type); it.setString(2, c.id)
                val rs = it.executeQuery(); if (rs.next()) rs.getLong(1) else null
            }
            if (existing != null && existing > c.updatedAt) continue
            val rev = nextRev()
            prepareStatement(
                """INSERT INTO records(type, id, data, updated_at, deleted, device, rev) VALUES(?,?,?,?,?,?,?)
                   ON CONFLICT(type, id) DO UPDATE SET data = excluded.data, updated_at = excluded.updated_at,
                   deleted = excluded.deleted, device = excluded.device, rev = excluded.rev"""
            ).use {
                it.setString(1, c.type); it.setString(2, c.id); it.setString(3, dataText); it.setLong(4, c.updatedAt)
                it.setInt(5, if (c.deleted) 1 else 0); it.setString(6, device); it.setLong(7, rev); it.executeUpdate()
            }
        }
    }

    fun recordsSince(rev: Long): List<SyncRecord> = tx {
        prepareStatement("SELECT type, id, data, updated_at, deleted, device, rev FROM records WHERE rev > ? ORDER BY rev").use {
            it.setLong(1, rev)
            val rs = it.executeQuery(); buildList { while (rs.next()) add(rs.toRecord()) }
        }
    }

    fun record(type: String, id: String): SyncRecord? = tx {
        prepareStatement("SELECT type, id, data, updated_at, deleted, device, rev FROM records WHERE type = ? AND id = ?").use {
            it.setString(1, type); it.setString(2, id)
            val rs = it.executeQuery(); if (rs.next()) rs.toRecord() else null
        }
    }

    fun history(type: String, id: String): List<HistoryEntry> = tx {
        prepareStatement("SELECT seq, type, id, data, updated_at, deleted, device, received_at FROM history WHERE type = ? AND id = ? ORDER BY updated_at, seq").use {
            it.setString(1, type); it.setString(2, id)
            val rs = it.executeQuery()
            buildList {
                while (rs.next()) add(
                    HistoryEntry(
                        rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getString(4)?.let { d -> ZJson.parseToJsonElement(d) },
                        rs.getLong(5), rs.getInt(6) == 1, rs.getString(7), rs.getLong(8),
                    )
                )
            }
        }
    }

    /** Anzahl Verlaufseinträge je Objekt (für die Kennzeichnung „geändert“). */
    fun historyCounts(type: String): Map<String, Int> = tx {
        prepareStatement("SELECT id, count(*) FROM history WHERE type = ? GROUP BY id").use {
            it.setString(1, type)
            val rs = it.executeQuery(); buildMap { while (rs.next()) put(rs.getString(1), rs.getInt(2)) }
        }
    }

    /** Konsistente Kopie der Datenbank (für Backups). */
    @Synchronized
    fun backupTo(target: File) {
        target.absoluteFile.parentFile.mkdirs()
        // VACUUM darf nicht in einer Transaktion laufen.
        conn.createStatement().use { it.execute("VACUUM INTO '${target.absolutePath.replace("'", "''")}'") }
    }

    fun close() = conn.close()

    companion object {
        /** All records of another database file, opened read-only. Throws if it is not a backup. */
        fun readRecords(file: File): List<SyncRecord> {
            val cfg = org.sqlite.SQLiteConfig().apply { setReadOnly(true) }
            return DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}", cfg.toProperties()).use { c ->
                c.prepareStatement("SELECT type, id, data, updated_at, deleted, device, rev FROM records ORDER BY rev").use {
                    val rs = it.executeQuery(); buildList { while (rs.next()) add(rs.toRecord()) }
                }
            }
        }

        private fun ResultSet.toRecord() = SyncRecord(
            type = getString(1), id = getString(2),
            data = getString(3)?.let { ZJson.parseToJsonElement(it) },
            updatedAt = getLong(4), deleted = getInt(5) == 1, device = getString(6), rev = getLong(7),
        )
    }
}
