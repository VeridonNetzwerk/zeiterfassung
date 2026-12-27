package de.zeiterfassung.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonPrimitive

class SyncMergeTest {
    private val type = RecordTypes.ALL.first()
    private fun rec(id: String, at: Long, deleted: Boolean = false) =
        SyncRecord(type = type, id = id, data = JsonPrimitive(id), updatedAt = at, deleted = deleted)

    private fun ids(local: List<SyncRecord>, remote: List<SyncRecord>) = SyncMerge.toPush(local, remote).map { it.id }

    @Test
    fun `an empty server gets everything except deleted entries`() =
        assertEquals(listOf("a", "b"), ids(listOf(rec("a", 1), rec("b", 2), rec("c", 3, deleted = true)), emptyList()))

    @Test
    fun `only missing and newer entries are sent`() = assertEquals(
        listOf("newer", "missing"),
        ids(
            listOf(rec("same", 5), rec("older", 5), rec("newer", 5), rec("missing", 5)),
            listOf(rec("same", 5), rec("older", 9), rec("newer", 1), rec("other", 1)),
        ),
    )

    @Test
    fun `a later deletion is sent without content`() {
        val push = SyncMerge.toPush(listOf(rec("a", 5, deleted = true)), listOf(rec("a", 1)))
        assertEquals(listOf("a"), push.map { it.id })
        assertNull(push.single().data)
    }
}
