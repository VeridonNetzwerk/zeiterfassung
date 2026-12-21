package de.zeiterfassung.server

import java.io.File
import java.time.ZoneId

/** Alle Einstellungen kommen aus Umgebungsvariablen. Nichts ist fest eingebaut. */
data class Config(
    val dataDir: File,
    val port: Int,
    val zone: ZoneId,
    val backupKeep: Int,
    val backupHour: Int,
    val adminUser: String?,
    val adminPassword: String?,
    /** "auto" = Secure-Cookie nur bei HTTPS, "true"/"false" erzwingt es. */
    val secureCookies: String,
    /** X-Forwarded-For/-Proto nur auswerten, wenn ein Reverse Proxy davor sitzt. */
    val trustProxy: Boolean,
) {
    val dbFile: File get() = File(dataDir, "zeiterfassung.db")
    val backupDir: File get() = File(dataDir, "backups")

    /** Ausdrücklich gesetzte APK (ZE_APK_FILE), sonst die im Image mitgelieferte. */
    var apkOverride: File? = null

    /**
     * Die Android-App zum Herunterladen, falls vorhanden. Gesucht wird in dieser Reihenfolge:
     * ZE_APK_FILE, <Datenordner>/zeiterfassung.apk, /opt/apk/zeiterfassung.apk (im Docker-Image).
     */
    fun apkFile(): File? =
        listOfNotNull(apkOverride, File(dataDir, "zeiterfassung.apk"), File("/opt/apk/zeiterfassung.apk"))
            .firstOrNull { it.isFile && it.length() > 0 }

    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): Config = create(env).also { c ->
            c.apkOverride = env["ZE_APK_FILE"]?.takeIf { it.isNotBlank() }?.let(::File)
        }

        private fun create(env: Map<String, String>): Config = Config(
            dataDir = File(env["ZE_DATA_DIR"] ?: "./data"),
            port = env["ZE_PORT"]?.toIntOrNull() ?: 15648,
            zone = ZoneId.of(env["ZE_TIMEZONE"] ?: env["TZ"] ?: "Europe/Berlin"),
            backupKeep = env["ZE_BACKUP_KEEP"]?.toIntOrNull()?.coerceAtLeast(1) ?: 30,
            backupHour = env["ZE_BACKUP_HOUR"]?.toIntOrNull()?.coerceIn(0, 23) ?: 3,
            adminUser = env["ZE_ADMIN_USER"]?.takeIf { it.isNotBlank() },
            adminPassword = env["ZE_ADMIN_PASSWORD"]?.takeIf { it.isNotBlank() },
            secureCookies = env["ZE_SECURE_COOKIES"] ?: "auto",
            trustProxy = env["ZE_TRUST_PROXY"]?.lowercase() == "true",
        )
    }
}
