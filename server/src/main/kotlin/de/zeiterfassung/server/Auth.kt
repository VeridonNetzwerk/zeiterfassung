package de.zeiterfassung.server

import de.zeiterfassung.shared.tr
import at.favre.lib.crypto.bcrypt.BCrypt
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

object Crypto {
    private val random = SecureRandom()

    fun newToken(): String {
        val b = ByteArray(32)
        random.nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun hashPassword(pw: String): String = BCrypt.withDefaults().hashToString(12, pw.toCharArray())

    fun checkPassword(pw: String, hash: String): Boolean =
        BCrypt.verifyer().verify(pw.toCharArray(), hash).verified

    /** Vergleich in konstanter Zeit. */
    fun safeEquals(a: String, b: String): Boolean = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** Läuft auch bei unbekanntem Benutzer, damit die Antwortzeit nichts verrät. */
    val dummyHash: String by lazy { hashPassword(newToken()) }
}

/** Bremst Login-Versuche: höchstens [maxFailures] Fehlversuche je Schlüssel in [windowMillis]. */
class LoginLimiter(private val maxFailures: Int = 10, private val windowMillis: Long = 15 * 60_000L) {
    private val failures = ConcurrentHashMap<String, MutableList<Long>>()

    fun blocked(key: String, now: Long = System.currentTimeMillis()): Boolean {
        val list = failures[key] ?: return false
        synchronized(list) {
            list.removeAll { it < now - windowMillis }
            return list.size >= maxFailures
        }
    }

    fun fail(key: String, now: Long = System.currentTimeMillis()) {
        val list = failures.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) { list += now }
    }

    fun reset(key: String) { failures.remove(key) }
}

object PasswordRules {
    const val MIN_LENGTH = 10

    fun check(pw: String): String? = when {
        pw.length < MIN_LENGTH -> tr("The password must have at least {0} characters.", MIN_LENGTH)
        pw.length > 200 -> tr("The password is too long.")
        else -> null
    }
}
