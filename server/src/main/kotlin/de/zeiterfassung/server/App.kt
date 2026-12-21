package de.zeiterfassung.server

import de.zeiterfassung.shared.AppSettings
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.MonthPayment
import de.zeiterfassung.shared.MonthSummary
import de.zeiterfassung.shared.OvertimeAdjustment
import de.zeiterfassung.shared.RecordTypes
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
    val calc = Calculator(config.zone)
    val backups = Backups(db, config)
    val export = Export(config.zone)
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

    fun dataset(): Dataset = Dataset.fromRecords(db.recordsSince(0))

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
        else -> badRequest("Unbekannter Typ: $type")
    }

    /** Prüft eingehende Datensätze auf Form und Größe, bevor sie gespeichert werden. */
    fun validateIncoming(changes: List<SyncRecord>) {
        if (changes.size > 5000) badRequest("Zu viele Änderungen auf einmal.")
        for (c in changes) {
            if (c.type !in RecordTypes.ALL) badRequest("Unbekannter Typ: ${c.type}")
            if (!idPattern.matches(c.id)) badRequest("Ungültige ID.")
            if (c.updatedAt <= 0) badRequest("Ungültiger Zeitstempel.")
            if (!c.deleted) {
                val data = c.data ?: badRequest("Daten fehlen.")
                if (data.toString().length > 20_000) badRequest("Datensatz zu groß.")
                val decoded = runCatching { ZJson.decodeFromJsonElement(serializerFor(c.type), data) }
                    .getOrElse { badRequest("Ungültige Daten für ${c.type}.") }
                val innerId = when (decoded) {
                    is Shift -> decoded.id
                    is WageRule -> decoded.id
                    is OvertimeAdjustment -> decoded.id
                    is MonthPayment -> decoded.id
                    is AppSettings -> decoded.id
                    is de.zeiterfassung.shared.Absence -> decoded.id
                    else -> null
                }
                if (innerId != c.id) badRequest("ID passt nicht zum Inhalt.")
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
        throw ApiError(HttpStatusCode.PayloadTooLarge, "Anfrage ist zu groß.")
    }
}
