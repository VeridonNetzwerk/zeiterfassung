package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import de.zeiterfassung.shared.AppSettings
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.MonthPayment
import de.zeiterfassung.shared.MonthSummary
import de.zeiterfassung.shared.OvertimeAdjustment
import de.zeiterfassung.shared.RecordTypes
import de.zeiterfassung.shared.Region
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.shared.SyncRecord
import de.zeiterfassung.shared.WageRule
import de.zeiterfassung.shared.ZJson
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

class ApiError(val status: HttpStatusCode, override val message: String) : RuntimeException(message)

fun badRequest(msg: String): Nothing = throw ApiError(HttpStatusCode.BadRequest, msg)

/** Contract-Form für /month/{ym}: Summary, echte Schichten, Änderungs-Zählung je Schicht. */
@Serializable
data class MonthResponse(
    val summary: MonthSummary,
    val shifts: List<Shift>,
    val changed: Map<String, Int>,
    val absences: List<de.zeiterfassung.shared.Absence> = emptyList(),
)

/** Hält Datenbank, Rechner und Backups zusammen. Wird von den Routen und den Tests genutzt. */
class App(val config: Config, val clock: () -> Long = System::currentTimeMillis) {
    private val log = LoggerFactory.getLogger("App")
    val db = Db(config.dbFile)

    @Volatile private var cached: Pair<Long, Dataset>? = null

    /** The stored records, read again only when something has changed. */
    private fun stored(): Dataset {
        val rev = db.currentRev()
        cached?.let { if (it.first == rev) return it.second }
        return Dataset.fromRecords(db.recordsSince(0)).also { cached = rev to it }
    }

    /** Time zone from the settings, otherwise the one of the server. */
    val zone: ZoneId
        get() = stored().settings.timeZone.takeIf { it.isNotBlank() }
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: config.zone
    val calc: Calculator get() = Calculator(zone)
    val export: Export get() = Export(zone)
    val backups = Backups(db, config)
    val limiter = LoginLimiter()

    /** Legt den Benutzer aus ZE_ADMIN_USER/ZE_ADMIN_PASSWORD an, falls noch keiner existiert. */
    fun bootstrapAdmin() {
        val u = config.adminUser ?: return
        val p = config.adminPassword ?: return
        if (db.hasUser()) return
        PasswordRules.check(p)?.let { log.error("ZE_ADMIN_PASSWORD ungültig: {}", it); return }
        db.createUser(u, Crypto.hashPassword(p))
        log.info("Benutzer '{}' aus Umgebungsvariablen angelegt.", u)
    }

    /**
     * Switches language and formats to the settings. As long as no language is chosen,
     * the one of the caller applies ([locale] from Accept-Language).
     */
    fun localize(locale: Locale) { Region.apply(stored(), locale) }

    /** All data for calculations: with country and currency filled in and paid holidays added. */
    fun dataset(): Dataset {
        val ds = stored()
        return ds.copy(settings = Region.resolve(ds, Locale.ENGLISH)).withPaidHolidays(calc, clock())
    }

    /**
     * Brings the records back to the state of [file]. Nothing is overwritten: the restored state
     * is stored as new changes, so it stays in the history and reaches all devices with the
     * next sync. A backup of the current state is made first. Returns the number of changes.
     */
    @Synchronized
    fun restore(file: java.io.File): Int {
        val wanted = runCatching { Db.readRecords(file) }
            .getOrElse { badRequest(tr("This file is not a valid backup.")) }
        wanted.chunked(5000).forEach { validateIncoming(it) }
        backups.create()
        val current = db.recordsSince(0).associateBy { it.type to it.id }
        val now = clock()
        fun stamp(old: SyncRecord?) = maxOf(now, (old?.updatedAt ?: 0) + 1)
        val changed = wanted.mapNotNull { w ->
            val c = current[w.type to w.id]
            if (c != null && c.deleted == w.deleted && c.data == w.data) null
            else if (c == null && w.deleted) null
            else w.copy(updatedAt = stamp(c))
        }
        val keys = wanted.mapTo(HashSet()) { it.type to it.id }
        val removed = current.values.filter { !it.deleted && (it.type to it.id) !in keys }
            .map { it.copy(data = null, deleted = true, updatedAt = stamp(it)) }
        db.applyChanges(changed + removed, "Backup", now)
        return changed.size + removed.size
    }

    /** Monatsdetail in Contract-Form: Summary, Schichten und Historien-Zählung je Schicht. */
    fun monthDetail(ym: YearMonth): MonthResponse {
        val ds = dataset()
        val now = clock()
        val counts = db.historyCounts(RecordTypes.SHIFT)
        val shifts = ds.shifts.filter { calc.monthOf(it) == ym }.sortedBy { it.start }
        val changed = shifts.associate { it.id to (counts[it.id] ?: 0) }
        val absences = ds.absences.filter { it.date.startsWith(ym.toString()) }.sortedBy { it.date }
        return MonthResponse(calc.month(ds, ym, now), shifts, changed, absences)
    }

    private val idPattern = Regex("^[A-Za-z0-9_:.-]{1,100}$")

    private fun serializerFor(type: String): KSerializer<*> = when (type) {
        RecordTypes.SHIFT -> Shift.serializer()
        RecordTypes.WAGE -> WageRule.serializer()
        RecordTypes.ADJUSTMENT -> OvertimeAdjustment.serializer()
        RecordTypes.PAYMENT -> MonthPayment.serializer()
        RecordTypes.SETTINGS -> AppSettings.serializer()
        RecordTypes.ABSENCE -> de.zeiterfassung.shared.Absence.serializer()
        else -> badRequest(tr("Unknown type: {0}", type))
    }

    /** Prüft eingehende Datensätze auf Form und Größe, bevor sie gespeichert werden. */
    fun validateIncoming(changes: List<SyncRecord>) {
        if (changes.size > 5000) badRequest(tr("Too many changes at once."))
        for (c in changes) {
            if (c.type !in RecordTypes.ALL) badRequest(tr("Unknown type: {0}", c.type))
            if (!idPattern.matches(c.id)) badRequest(tr("Invalid ID."))
            if (c.updatedAt <= 0) badRequest(tr("Invalid timestamp."))
            if (!c.deleted) {
                val data = c.data ?: badRequest(tr("Missing data."))
                if (data.toString().length > 20_000) badRequest(tr("Record too large."))
                val decoded = runCatching { ZJson.decodeFromJsonElement(serializerFor(c.type), data) }
                    .getOrElse { badRequest(tr("Invalid data for {0}.", c.type)) }
                val innerId = when (decoded) {
                    is Shift -> decoded.id
                    is WageRule -> decoded.id
                    is OvertimeAdjustment -> decoded.id
                    is MonthPayment -> decoded.id
                    is AppSettings -> decoded.id
                    is de.zeiterfassung.shared.Absence -> decoded.id
                    else -> null
                }
                if (innerId != c.id) badRequest(tr("ID does not match the content."))
            }
        }
    }

}

/** Obergrenze für die Größe eines HTTP-Bodies (Ktor 3.0.1 hat kein ContentLimit-Plugin). */
const val MAX_BODY_BYTES = 4L * 1024 * 1024

/** Lehnt Anfragen ab, deren Content-Length die Obergrenze überschreitet. */
fun ApplicationCall.ensureBodyLimit() {
    val len = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    if (len != null && len > MAX_BODY_BYTES) {
        throw ApiError(HttpStatusCode.PayloadTooLarge, tr("Request is too large."))
    }
}
