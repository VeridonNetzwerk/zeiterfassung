package de.zeiterfassung.server

import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.io.File
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Serializable
data class BackupInfo(val name: String, val size: Long, val created: Long)

class Backups(private val db: Db, private val config: Config) {
    private val log = LoggerFactory.getLogger("Backups")
    private val fmt = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private val namePattern = Regex("""^zeiterfassung-\d{8}-\d{6}\.db$""")
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "backups").apply { isDaemon = true } }

    fun list(): List<BackupInfo> =
        (config.backupDir.listFiles() ?: emptyArray())
            .filter { it.isFile && namePattern.matches(it.name) }
            .sortedByDescending { it.name }
            .map { BackupInfo(it.name, it.length(), it.lastModified()) }

    /** Datei zu einem Namen, aber nur wenn der Name gültig ist (kein Pfad-Trick). */
    fun file(name: String): File? =
        if (namePattern.matches(name)) File(config.backupDir, name).takeIf { it.isFile } else null

    @Synchronized
    fun create(): BackupInfo {
        val name = "zeiterfassung-${LocalDateTime.now(config.zone).format(fmt)}.db"
        val target = File(config.backupDir, name)
        if (target.exists()) target.delete()
        db.backupTo(target)
        prune()
        log.info("Backup erstellt: {}", name)
        return BackupInfo(name, target.length(), target.lastModified())
    }

    private fun prune() {
        list().drop(config.backupKeep).forEach { File(config.backupDir, it.name).delete() }
    }

    /** Tägliches Backup zur eingestellten Stunde. Fehlt das heutige beim Start, wird es nachgeholt. */
    fun start() {
        val today = LocalDateTime.now(config.zone).format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        if (list().none { it.name.startsWith("zeiterfassung-$today") }) runSafely()
        val now = ZonedDateTime.now(config.zone)
        var next = now.withHour(config.backupHour).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = java.time.Duration.between(now, next).toMinutes()
        scheduler.scheduleAtFixedRate(::runSafely, delay, TimeUnit.DAYS.toMinutes(1), TimeUnit.MINUTES)
    }

    private fun runSafely() {
        try { create() } catch (e: Exception) { log.error("Backup fehlgeschlagen", e) }
    }

    fun stop() = scheduler.shutdownNow()
}
