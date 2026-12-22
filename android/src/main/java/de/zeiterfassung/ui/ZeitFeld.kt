package de.zeiterfassung.ui

import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import de.zeiterfassung.R
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZoneOffset

/** "8:5" / "0805" / "08:05" → (8, 5); null bei ungültiger Eingabe. */
fun parseUhrzeit(text: String): Pair<Int, Int>? {
    val t = text.trim()
    val (h, m) = when {
        ":" in t -> t.split(":").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "0") }
        t.length in 3..4 -> t.dropLast(2) to t.takeLast(2)
        t.length in 1..2 -> t to "0"
        else -> return null
    }
    val hh = h.toIntOrNull() ?: return null
    val mm = m.ifEmpty { "0" }.toIntOrNull() ?: return null
    return if (hh in 0..23 && mm in 0..59) hh to mm else null
}

fun uhrzeitText(h: Int, m: Int) = "%02d:%02d".format(h, m)

/**
 * Eingabefeld für eine Uhrzeit: tippen geht ("0815" wird zu "08:15"), rechts
 * öffnet der Uhr-Knopf die Uhr von Android zum Einstellen.
 */
@Composable
fun ZeitFeld(
    label: String,
    wert: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "08:00",
) {
    var uhr by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = wert,
        onValueChange = { neu ->
            val sauber = neu.filter { it.isDigit() || it == ':' }.take(5)
            // Vier Ziffern ohne Doppelpunkt: automatisch "HH:MM" daraus machen.
            onChange(if (sauber.length == 4 && ':' !in sauber) sauber.take(2) + ":" + sauber.drop(2) else sauber)
        },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        // The field itself is always 24 hours; where that is unusual, the local form is shown below.
        supportingText = if (is24Hour()) null else parseUhrzeit(wert)?.let { (h, m) -> { Text(Format.time(LocalTime.of(h, m))) } },
        isError = wert.isNotBlank() && parseUhrzeit(wert) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        trailingIcon = {
            IconButton(onClick = { uhr = true }) {
                Icon(painterResource(R.drawable.ic_tab_today), contentDescription = tr("Choose the time on the clock"))
            }
        },
        modifier = modifier,
    )
    if (uhr) {
        val start = parseUhrzeit(wert) ?: LocalTime.now().let { it.hour to it.minute }
        UhrDialog(label, start.first, start.second, onDismiss = { uhr = false }) { h, m ->
            onChange(uhrzeitText(h, m))
            uhr = false
        }
    }
}

@Composable
private fun is24Hour(): Boolean =
    android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)

/** Die Uhr von Material/Android zum Einstellen einer Uhrzeit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UhrDialog(titel: String, stunde: Int, minute: Int, onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = stunde, initialMinute = minute, is24Hour = is24Hour())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titel) },
        text = { if (isWide()) TimeInput(state = state) else TimePicker(state = state) },
        confirmButton = { Button(onClick = { onOk(state.hour, state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** "Mo, 21.12.2026" für ein ISO-Datum; leer bei ungültigem Datum. */
fun datumText(iso: String): String = runCatching {
    Format.dayDate(LocalDate.parse(iso))
}.getOrDefault("")

/**
 * Datumsfeld: zeigt das Datum lesbar an, ein Tipp öffnet den Kalender von Android.
 * [iso] ist "JJJJ-MM-TT".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatumFeld(label: String, iso: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var offen by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier) {
        OutlinedTextField(
            value = datumText(iso),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            singleLine = true,
            trailingIcon = { Icon(painterResource(R.drawable.ic_tab_calendar), contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
        // Durchsichtige Fläche über dem Feld: der ganze Bereich öffnet den Kalender.
        androidx.compose.foundation.layout.Box(
            Modifier.matchParentSize().clickable { offen = true },
        )
    }
    if (offen) {
        val start = runCatching { LocalDate.parse(iso) }.getOrDefault(LocalDate.now())
        val state = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { offen = false },
            confirmButton = {
                Button(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    offen = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { offen = false }) { Text(tr("Cancel")) } },
        ) {
            androidx.compose.material3.DatePicker(state = state, showModeToggle = false)
        }
    }
}
