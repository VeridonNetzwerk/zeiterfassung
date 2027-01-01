package de.zeiterfassung.ui.screens

import de.zeiterfassung.shared.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.zeiterfassung.R
import de.zeiterfassung.shared.Absence
import de.zeiterfassung.shared.AbsenceKind
import de.zeiterfassung.shared.Format
import de.zeiterfassung.ui.DatumFeld
import de.zeiterfassung.ui.kontoText

fun abwesenheitName(kind: AbsenceKind) = when (kind) {
    AbsenceKind.SICK -> tr("Sick")
    AbsenceKind.VACATION -> tr("Vacation")
    AbsenceKind.HOLIDAY -> tr("Public holiday")
}

/**
 * Krank, Urlaub oder Feiertag eintragen, für einen Tag oder einen Zeitraum. Bei mehreren
 * Tagen zählen nur die Arbeitstage laut Plan. Stunden leer = laut Arbeitsplan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AbwesenheitDialog(
    startIso: String,
    startArt: AbsenceKind = AbsenceKind.VACATION,
    hatPlan: Boolean,
    onDismiss: () -> Unit,
    onSave: (vonIso: String, bisIso: String, art: AbsenceKind, stunden: String, notiz: String) -> Unit,
) {
    var art by remember { mutableStateOf(startArt) }
    var von by remember { mutableStateOf(startIso) }
    var bis by remember { mutableStateOf(startIso) }
    var stunden by remember { mutableStateOf("") }
    var notiz by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Sick, vacation or holiday")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AbsenceKind.entries.forEach { k ->
                        FilterChip(selected = art == k, onClick = { art = k }, label = { Text(abwesenheitName(k)) })
                    }
                }
                DatumFeld(tr("From"), von, { von = it; if (bis < it) bis = it }, Modifier.fillMaxWidth())
                DatumFeld(tr("To"), bis, { bis = it }, Modifier.fillMaxWidth())
                OutlinedTextField(
                    stunden, { stunden = it },
                    label = { Text(tr("Hours per day")) },
                    placeholder = { Text(if (hatPlan) tr("empty = per work schedule") else tr("e.g. 6 or 6:30")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(notiz, { notiz = it }, label = { Text(tr("Note (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    tr("Counts as worked time, since illness, vacation and public holidays are paid.") + " " +
                        if (von != bis) tr("Only your workdays are entered.") else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(von, bis, art, stunden, notiz) }) { Text(tr("Add")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** Eine Zeile „Urlaub · 6:00 h" mit Mülleimer. */
@Composable
fun AbwesenheitZeile(a: Absence, onDelete: () -> Unit) {
    var fragen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(abwesenheitName(a.kind) + "  ·  " + Format.hm(a.minutes) + " h", color = kontoText())
            if (a.note.isNotBlank() && !a.automatic) Text(a.note, style = MaterialTheme.typography.bodySmall)
        }
        // Automatic holidays are calculated, there is nothing to delete.
        if (!a.automatic) IconButton(onClick = { fragen = true }) {
            Icon(painterResource(R.drawable.ic_delete), contentDescription = tr("Delete {0}", abwesenheitName(a.kind)))
        }
    }
    if (fragen) {
        AlertDialog(
            onDismissRequest = { fragen = false },
            title = { Text(tr("Delete {0}?", abwesenheitName(a.kind))) },
            confirmButton = { Button(onClick = { fragen = false; onDelete() }) { Text(tr("Delete")) } },
            dismissButton = { TextButton(onClick = { fragen = false }) { Text(tr("Cancel")) } },
        )
    }
}
