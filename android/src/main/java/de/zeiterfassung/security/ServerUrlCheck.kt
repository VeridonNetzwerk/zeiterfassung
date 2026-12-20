package de.zeiterfassung.security

import java.net.URI

/**
 * Prüft die Server-Adresse. https ist immer in Ordnung; http nur, wenn die Adresse
 * privat ist (LAN 192.168.*, 10.*, 172.16–31.*, Tailscale 100.64.0.0/10, *.ts.net,
 * localhost). Alles andere bekommt eine deutliche Warnung.
 */
object ServerUrlCheck {

    fun isLocalhost(host: String): Boolean =
        host.equals("localhost", ignoreCase = true) || host == "127.0.0.1" || host == "::1"

    fun isPrivateHost(host: String): Boolean {
        val h = host.lowercase()
        if (isLocalhost(h)) return true
        if (h.endsWith(".ts.net")) return true
        val parts = h.split(".")
        return when {
            parts.size != 4 || parts.any { it.toIntOrNull() == null } -> false
            parts[0] == "10" -> true
            parts[0] == "192" && parts[1] == "168" -> true
            parts[0] == "172" -> (parts[1].toIntOrNull() ?: -1) in 16..31
            // Tailscale-Bereich 100.64.0.0/10
            parts[0] == "100" -> (parts[1].toIntOrNull() ?: -1) in 64..127
            else -> false
        }
    }

    /** true, wenn die Adresse unsicher ist (http ohne privates Netz) → Warnung anzeigen. */
    fun needsWarning(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return url.isNotBlank()
        val scheme = uri.scheme?.lowercase()
        val host = uri.host ?: return true
        return !(scheme == "https" || (scheme == "http" && isPrivateHost(host)))
    }
}