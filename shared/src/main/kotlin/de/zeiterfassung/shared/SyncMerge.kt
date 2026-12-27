package de.zeiterfassung.shared

/** Compares everything on the phone with everything on a server, for example after a server move. */
object SyncMerge {

    /**
     * Records the server lacks or only has in an older version. The newest version wins, as in every sync.
     * Records deleted here that the server never had are left out.
     */
    fun toPush(local: List<SyncRecord>, remote: List<SyncRecord>): List<SyncRecord> {
        val known = remote.associateBy { it.type to it.id }
        return local.filter { l ->
            val r = known[l.type to l.id]
            when {
                l.type !in RecordTypes.ALL || (!l.deleted && l.data == null) -> false
                r == null -> !l.deleted
                else -> l.updatedAt > r.updatedAt
            }
        }.map { if (it.deleted) it.copy(data = null) else it }
    }
}
