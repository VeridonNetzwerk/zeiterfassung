package de.zeiterfassung.ui.screens

import de.zeiterfassung.shared.tr
import de.zeiterfassung.shared.trKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.zeiterfassung.R
import de.zeiterfassung.security.ServerUrlCheck
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Payout
import de.zeiterfassung.shared.WageRule
import de.zeiterfassung.shared.WageType
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.KartenAbstand
import de.zeiterfassung.ui.UiState
import de.zeiterfassung.ui.fehlbetragColor
import de.zeiterfassung.ui.isWide
import java.time.LocalDate
import java.time.ZoneId

/** Die Unterseiten von „Mehr". */
private enum class Seite(val titel: String) {
    KONTO(trKey("Overtime account")),
    LOHN(trKey("Wage & payout limit")),
    PLAN(trKey("Working times & break")),
    SERVER(trKey("Server & sign-in")),
    ALLGEMEIN(trKey("Employer & reminder")),
    DARSTELLUNG(trKey("Appearance")),
    REGION(trKey("Language & country")),
}

/**
 * Mehr: eine kurze Liste mit je einer Zeile Zusammenfassung. Ein Tipp öffnet
 * die Unterseite. Quer stehen Liste und Unterseite nebeneinander.
 */
@Composable
fun MoreScreen(vm: AppViewModel, state: UiState, modifier: Modifier = Modifier) {
    val breit = isWide()
    var seite by rememberSaveable { mutableStateOf<Seite?>(null) }
    val angezeigt = seite ?: if (breit) Seite.KONTO else null

    if (!breit) BackHandler(enabled = seite != null) { seite = null }

    if (breit) {
        Row(
            modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
            ) {
                Liste(state, ausgewaehlt = angezeigt) { seite = it }
            }
            Column(
                Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
            ) {
                angezeigt?.let { Unterseite(it, vm, state, zurueck = null) }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(KartenAbstand),
        ) {
            if (angezeigt == null) Liste(state, ausgewaehlt = null) { seite = it }
            else Unterseite(angezeigt, vm, state, zurueck = { seite = null })
        }
    }
}

// ---------------------------------------------------------------- Liste

@Composable
private fun ColumnScope.Liste(state: UiState, ausgewaehlt: Seite?, waehle: (Seite) -> Unit) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val now = System.currentTimeMillis()
    val dataset = state.dataset
    val regel = aktuelleRegel(dataset.wages)

    SyncHinweis(state)
    Gruppe {
        Eintrag(
            Seite.KONTO,
            tr("{0} h including the current month", Format.signedHm(calc.overtimePreview(dataset, now))),
            ausgewaehlt, waehle,
        )
        Trenner()
        Eintrag(
            Seite.LOHN,
            regel?.let { regelText(it) } ?: tr("Not set up yet"),
            ausgewaehlt, waehle, warnung = regel == null,
        )
        Trenner()
        Eintrag(Seite.PLAN, planText(dataset.settings), ausgewaehlt, waehle)
    }
    Text(
        tr("Settings"),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
    )
    Gruppe {
        Eintrag(
            Seite.DARSTELLUNG,
            when (state.themeMode) { "hell" -> tr("Light"); "dunkel" -> tr("Dark"); else -> tr("Same as phone") } + " · " +
                (de.zeiterfassung.ui.AKZENTE.firstOrNull { it.id == state.accent }?.name?.let { tr(it) } ?: tr("Colors from the wallpaper")),
            ausgewaehlt, waehle,
        )
        Trenner()
        Eintrag(
            Seite.REGION,
            de.zeiterfassung.shared.I18n.LANGUAGES[de.zeiterfassung.shared.I18n.language].orEmpty() + " · " +
                de.zeiterfassung.shared.Countries.name(dataset.settings.country),
            ausgewaehlt, waehle,
        )
        Trenner()
        Eintrag(
            Seite.SERVER,
            if (state.loggedIn) tr("Signed in · last sync: {0}", state.lastSyncAt?.let { Format.dateTime(it, zone) } ?: tr("never"))
            else tr("Not signed in"),
            ausgewaehlt, waehle, warnung = !state.loggedIn,
        )
        Trenner()
        Eintrag(
            Seite.ALLGEMEIN,
            dataset.settings.employerName.ifBlank { tr("Employer") } +
                " · " + tr("Reminder after {0} h", dataset.settings.reminderHours),
            ausgewaehlt, waehle,
        )
    }
}

@Composable
private fun Gruppe(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(vertical = 6.dp), content = content)
    }
}

@Composable
private fun Trenner() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 20.dp),
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
)

@Composable
private fun Eintrag(
    seite: Seite,
    zusammenfassung: String,
    ausgewaehlt: Seite?,
    waehle: (Seite) -> Unit,
    warnung: Boolean = false,
) {
    val aktiv = ausgewaehlt == seite
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { waehle(seite) }
            .then(
                if (aktiv) Modifier.padding(horizontal = 6.dp) else Modifier,
            )
            .padding(horizontal = if (aktiv) 14.dp else 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tr(seite.titel),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (aktiv) FontWeight.Bold else FontWeight.Medium,
                color = if (aktiv) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                zusammenfassung,
                style = MaterialTheme.typography.bodyMedium,
                color = if (warnung) fehlbetragColor() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
        }
        Icon(
            painterResource(R.drawable.ic_chevron), contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
        )
    }
}

// ---------------------------------------------------------------- Unterseiten

@Composable
private fun ColumnScope.Unterseite(seite: Seite, vm: AppViewModel, state: UiState, zurueck: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (zurueck != null) {
            IconButton(onClick = zurueck) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = tr("Back"))
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(tr(seite.titel), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
    when (seite) {
        Seite.KONTO -> KontoSeite(vm, state)
        Seite.LOHN -> LohnSeite(vm, state)
        Seite.PLAN -> PlanSeite(vm, state)
        Seite.SERVER -> ServerSeite(vm, state)
        Seite.ALLGEMEIN -> AllgemeinSeite(vm, state)
        Seite.DARSTELLUNG -> DarstellungSeite(vm, state)
        Seite.REGION -> RegionFormular(vm, state, tr("Save")) {}
    }
}

@Composable
internal fun Abschnitt(titel: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (titel != null) {
                Text(titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
internal fun Hinweis(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
)

// ---------- Überstundenkonto

@Composable
private fun KontoSeite(vm: AppViewModel, state: UiState) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val now = System.currentTimeMillis()
    val dataset = state.dataset
    var dialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(tr("Balance"), style = MaterialTheme.typography.labelLarge)
            val stand = calc.overtimeBalance(dataset, now)
            Text(
                Format.signedHm(stand) + " h",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (stand < 0) fehlbetragColor() else MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                tr("Including the current month: {0} h", Format.signedHm(calc.overtimePreview(dataset, now))),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    FilledTonalButton(onClick = { dialog = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
        Text(tr("Add entry"))
    }

    Abschnitt(tr("Account activity")) {
        val bewegungen = calc.accountMovements(dataset, now)
        if (bewegungen.isEmpty()) {
            Hinweis(tr("Nothing booked yet. Overtime is added automatically once a month above the limit is completed."))
        }
        bewegungen.reversed().forEachIndexed { i, b ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(b.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        b.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                Text(
                    Format.signedHm(b.minutes) + " h",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (b.minutes < 0) fehlbetragColor() else MaterialTheme.colorScheme.primary,
                )
                if (b.adjustmentId != null) {
                    TextButton(onClick = { vm.deleteAdjustment(b.adjustmentId!!) }) {
                        Text(tr("Delete"), color = fehlbetragColor())
                    }
                }
            }
        }
    }

    if (dialog) {
        var datum by remember { mutableStateOf(LocalDate.now().toString()) }
        var stunden by remember { mutableStateOf("") }
        var notiz by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(tr("Add entry")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hinweis(tr("For example −7:00 if hours were paid out separately or taken as time off."))
                    OutlinedTextField(stunden, { stunden = it }, label = { Text(tr("Hours (e.g. −7 or 2:30)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    de.zeiterfassung.ui.DatumFeld(tr("Date"), datum, { datum = it }, Modifier.fillMaxWidth())
                    OutlinedTextField(notiz, { notiz = it }, label = { Text(tr("Note")) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { vm.saveAdjustment(datum, stunden, notiz); dialog = false }) { Text(tr("Add")) }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text(tr("Cancel")) } },
        )
    }
}

// ---------- Lohn

private fun aktuelleRegel(regeln: List<WageRule>): WageRule? {
    val heute = LocalDate.now().toString()
    return regeln.filter { it.validFrom <= heute }.maxByOrNull { it.validFrom }
        ?: regeln.minByOrNull { it.validFrom }
}

private fun regelText(r: WageRule): String =
    (if (r.type == WageType.HOURLY) tr("{0} per hour", Format.money(r.amountCents)) else tr("{0} per month", Format.money(r.amountCents))) +
        " · " + when (r.payout) {
            Payout.LIMIT -> tr("Limit {0} h", Format.hm(r.capMinutes))
            Payout.FIXED -> tr("always {0} h", Format.hm(r.capMinutes))
            Payout.ALL -> tr("All worked hours")
        }

private fun auszahlungText(p: Payout) = when (p) {
    Payout.LIMIT -> tr("You are paid the hours you worked, up to the limit. More hours go to the overtime account, fewer hours mean less pay.")
    Payout.FIXED -> tr("You are paid the same hours every month. More hours go to the overtime account, missing hours become minus hours.")
    Payout.ALL -> tr("Every hour you worked is paid. Nothing goes to the overtime account.")
}

@Composable
internal fun LohnSeite(vm: AppViewModel, state: UiState) {
    var dialog by remember { mutableStateOf(false) }
    var bearbeitet by remember { mutableStateOf<WageRule?>(null) }
    val regeln = state.dataset.wages.sortedByDescending { it.validFrom }
    val aktuell = aktuelleRegel(regeln)

    if (aktuell != null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(tr("Currently active"), style = MaterialTheme.typography.labelLarge)
                Text(
                    if (aktuell.type == WageType.HOURLY) tr("{0} per hour", Format.money(aktuell.amountCents))
                    else tr("{0} per month", Format.money(aktuell.amountCents)),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when (aktuell.payout) {
                        Payout.LIMIT -> tr("Up to {0} h per month are paid out, the rest goes to overtime.", Format.hm(aktuell.capMinutes))
                        Payout.FIXED -> tr("{0} h are paid out every month, more or fewer hours go to the overtime account.", Format.hm(aktuell.capMinutes))
                        Payout.ALL -> auszahlungText(Payout.ALL)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    } else {
        Abschnitt {
            Hinweis(tr("Enter your hourly wage or salary and the app works out what you should be paid each month."))
        }
    }

    FilledTonalButton(onClick = { bearbeitet = null; dialog = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
        Text(if (aktuell == null) tr("Enter wage") else tr("Enter a new wage from a date"))
    }

    if (regeln.isNotEmpty()) {
        Abschnitt(tr("History")) {
            regeln.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("valid from {0}", Format.isoDate(r.validFrom)), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            regelText(r),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        )
                    }
                    TextButton(onClick = { bearbeitet = r; dialog = true }) { Text(tr("Change")) }
                    TextButton(onClick = { vm.deleteWageRule(r.id) }) { Text(tr("Delete"), color = fehlbetragColor()) }
                }
            }
        }
    }

    if (dialog) {
        var datum by remember { mutableStateOf(bearbeitet?.validFrom ?: LocalDate.now().withDayOfMonth(1).toString()) }
        val vorlage = bearbeitet ?: aktuell
        var stundenlohn by remember { mutableStateOf(vorlage?.type != WageType.SALARY) }
        var betrag by remember { mutableStateOf(bearbeitet?.let { Format.moneyInput(it.amountCents) } ?: "") }
        var auszahlung by remember { mutableStateOf(vorlage?.payout ?: Payout.LIMIT) }
        var grenze by remember { mutableStateOf(vorlage?.let { (it.capMinutes / 60).toString() } ?: "160") }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(tr("Enter wage")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = stundenlohn, onClick = { stundenlohn = true }, label = { Text(tr("Hourly wage")) })
                        FilterChip(selected = !stundenlohn, onClick = { stundenlohn = false }, label = { Text(tr("Monthly salary")) })
                    }
                    OutlinedTextField(
                        betrag, { betrag = it },
                        label = { Text(if (stundenlohn) tr("Amount per hour ({0})", Format.currencySymbol) else tr("Amount per month ({0})", Format.currencySymbol)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    AuswahlFeld(
                        tr("What is paid out?"), auszahlung.name,
                        listOf(
                            Payout.LIMIT.name to tr("Worked hours up to a limit"),
                            Payout.FIXED.name to tr("Always the same hours"),
                            Payout.ALL.name to tr("All worked hours"),
                        ),
                    ) { auszahlung = Payout.valueOf(it) }
                    Hinweis(auszahlungText(auszahlung))
                    if (auszahlung != Payout.ALL) OutlinedTextField(
                        grenze, { grenze = it },
                        label = { Text(tr("Paid hours per month")) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    de.zeiterfassung.ui.DatumFeld(tr("Valid from"), datum, { datum = it }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveWageRule(bearbeitet?.id, datum, if (stundenlohn) WageType.HOURLY else WageType.SALARY, betrag, grenze, auszahlung)
                    dialog = false
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text(tr("Cancel")) } },
        )
    }
}

// ---------- Server

@Composable
internal fun ServerSeite(vm: AppViewModel, state: UiState) {
    val zone = ZoneId.systemDefault()
    var adresse by remember { mutableStateOf(state.serverUrl) }
    LaunchedEffect(state.serverUrl) { if (state.serverUrl.isNotBlank()) adresse = state.serverUrl }

    // Moving to another server: the old one stays connected until the new sign-in worked.
    var wechseln by remember { mutableStateOf(false) }

    if (state.loggedIn && !wechseln) {
        Abschnitt {
            Text(tr("Connected to"), style = MaterialTheme.typography.labelLarge)
            Text(state.serverUrl, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Hinweis(
                tr("Last sync: {0}", state.lastSyncAt?.let { Format.dateTime(it, zone) } ?: tr("never")) +
                    if (state.outboxCount > 0) " · " + tr("Pending changes: {0}", state.outboxCount) else "",
            )
            state.lastSyncError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = fehlbetragColor()) }
            Button(onClick = vm::syncNow, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
                Text(tr("Sync now"))
            }
            OutlinedButton(onClick = { wechseln = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
                Text(tr("Change server"))
            }
        }
    } else {
        var benutzer by remember { mutableStateOf("") }
        var passwort by remember { mutableStateOf("") }
        var sichtbar by remember { mutableStateOf(false) }
        Abschnitt {
            Hinweis(
                if (wechseln) tr("Enter the new address. Same server, only the address is new: leave username and password empty. Different server: sign in with the account there. All entries on this phone are then transferred to it.")
                else tr("Sign in with the account you created in the web interface. After that, the app syncs everything automatically whenever the server is reachable."),
            )
            OutlinedTextField(
                adresse, { adresse = it },
                label = { Text(tr("Server address")) },
                placeholder = { Text("http://100.x.y.z:15648") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            if (adresse.isNotBlank() && ServerUrlCheck.needsWarning(adresse)) {
                Text(
                    tr("This address is neither HTTPS nor on your home network or Tailscale. Others could read your data."),
                    style = MaterialTheme.typography.bodySmall,
                    color = fehlbetragColor(),
                )
            }
            OutlinedTextField(benutzer, { benutzer = it }, label = { Text(tr("Username")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                passwort, { passwort = it },
                label = { Text(tr("Password")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (sichtbar) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { sichtbar = !sichtbar }) {
                        Icon(
                            painterResource(if (sichtbar) R.drawable.ic_eye_off else R.drawable.ic_eye),
                            contentDescription = if (sichtbar) tr("Hide password") else tr("Show password"),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Button(
                onClick = { vm.login(adresse.trim(), benutzer.trim(), passwort) { wechseln = false } },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = CircleShape,
            ) { Text(tr("Sign in")) }
            if (wechseln) TextButton(
                onClick = { wechseln = false; adresse = state.serverUrl },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Cancel")) }
        }
    }
}

// ---------- Arbeitgeber & Erinnerung

@Composable
private fun AllgemeinSeite(vm: AppViewModel, state: UiState) {
    val settings = state.dataset.settings
    var arbeitgeber by remember(settings.employerName) { mutableStateOf(settings.employerName) }
    var erinnerung by remember(settings.reminderHours) { mutableStateOf(settings.reminderHours.toString()) }
    Abschnitt {
        OutlinedTextField(arbeitgeber, { arbeitgeber = it }, label = { Text(tr("Employer")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Hinweis(tr("Shown in the PDF monthly report."))
        OutlinedTextField(
            erinnerung, { erinnerung = it },
            label = { Text(tr("Remind after … hours")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Hinweis(tr("If a shift runs this long, the app asks whether you forgot to clock out."))
        Button(
            onClick = { vm.saveSettings(arbeitgeber, erinnerung) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = CircleShape,
        ) { Text(tr("Save")) }
    }
}

// ---------- Darstellung

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DarstellungSeite(vm: AppViewModel, state: UiState) {
    Abschnitt(tr("Brightness")) {
        val optionen = listOf("system" to tr("System"), "hell" to tr("Light"), "dunkel" to tr("Dark"))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            optionen.forEachIndexed { i, (wert, text) ->
                SegmentedButton(
                    selected = state.themeMode == wert,
                    onClick = { vm.setThemeMode(wert) },
                    shape = SegmentedButtonDefaults.itemShape(i, optionen.size),
                ) { Text(text, maxLines = 1) }
            }
        }
        Hinweis(tr("“System” follows the light and dark mode of your phone."))
    }
    Abschnitt(tr("Color")) {
        val dunkel = de.zeiterfassung.ui.LocalIstDunkel.current
        val optionen = de.zeiterfassung.ui.AKZENTE.map { Triple(it.id, tr(it.name), if (dunkel) it.dunkel else it.hell) } +
            if (android.os.Build.VERSION.SDK_INT >= 31) listOf(
                Triple(de.zeiterfassung.ui.AKZENT_DYNAMISCH, tr("Wallpaper"), MaterialTheme.colorScheme.primary)
            ) else emptyList()
        optionen.chunked(4).forEach { reihe ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                reihe.forEach { (id, name, farbe) ->
                    val gewaehlt = state.accent == id
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable { vm.setAccent(id) }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(farbe)
                                .then(if (gewaehlt) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (gewaehlt) Icon(
                                painterResource(R.drawable.ic_check), contentDescription = tr("Selected"),
                                tint = if (dunkel) Color.Black else Color.White,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                repeat(4 - reihe.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) Hinweis(tr("“Wallpaper” takes the colors of your phone’s wallpaper."))
    }
}

// ---------- Arbeitszeiten & Pause

private fun planText(s: de.zeiterfassung.shared.AppSettings): String {
    val plan = if (s.schedule.isEmpty()) tr("No work schedule") else s.schedule.sortedBy { it.day }.joinToString(", ") { Format.weekdayShort(it.day) }
    val pause = if (s.autoBreakMinutes > 0) " · " + tr("{0} min break", s.autoBreakMinutes) else ""
    return plan + pause
}

@Composable
internal fun PlanSeite(vm: AppViewModel, state: UiState, onSaved: () -> Unit = {}) {
    val settings = state.dataset.settings
    // Je Wochentag: aktiv, von, bis. Neu geladen, wenn sich der gespeicherte Plan ändert.
    val aktiv = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>().apply { (1..7).forEach { d -> put(d, settings.schedule.any { it.day == d }) } } }
    val von = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, String>().apply { (1..7).forEach { d -> put(d, settings.schedule.firstOrNull { it.day == d }?.start ?: "") } } }
    val bis = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, String>().apply { (1..7).forEach { d -> put(d, settings.schedule.firstOrNull { it.day == d }?.end ?: "") } } }
    var pause by remember(settings.autoBreakMinutes) { mutableStateOf(if (settings.autoBreakMinutes > 0) settings.autoBreakMinutes.toString() else "") }
    var ab by remember(settings.autoBreakAfterMinutes) { mutableStateOf(if (settings.autoBreakAfterMinutes > 0) Format.hm(settings.autoBreakAfterMinutes.toLong()) else "") }
    var nachfragen by remember(settings.missedShiftReminder) { mutableStateOf(settings.missedShiftReminder) }

    Abschnitt(tr("Usual working hours")) {
        Hinweis(tr("Enter when you usually work. If you have not clocked in 15 minutes after the start, the app asks."))
        val firstDay = de.zeiterfassung.shared.Countries[settings.country]?.firstDay ?: 1
        val order = (0..6).map { (firstDay - 1 + it) % 7 + 1 }
        order.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(Format.weekdayName(d), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = aktiv[d] == true, onCheckedChange = { an ->
                    aktiv[d] = an
                    if (an && von[d].isNullOrBlank()) {
                        // Vom letzten aktiven Tag übernehmen, damit man nicht alles neu tippt.
                        val vorlage = order.take(order.indexOf(d)).reversed().firstOrNull { aktiv[it] == true }
                        von[d] = vorlage?.let { von[it] } ?: "08:00"
                        bis[d] = vorlage?.let { bis[it] } ?: "16:30"
                    }
                })
            }
            if (aktiv[d] == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    de.zeiterfassung.ui.ZeitFeld(tr("from"), von[d] ?: "", { von[d] = it }, Modifier.weight(1f))
                    de.zeiterfassung.ui.ZeitFeld(tr("to"), bis[d] ?: "", { bis[d] = it }, Modifier.weight(1f))
                }
            }
            if (d != order.last()) Trenner()
        }
    }
    Abschnitt(tr("Deduct break automatically")) {
        Hinweis(tr("If you do not clock a break, the app deducts this break when you clock out. It is marked as “automatic” in the record."))
        OutlinedTextField(
            pause, { pause = it.filter(Char::isDigit).take(3) },
            label = { Text(tr("Break in minutes")) }, placeholder = { Text(tr("e.g. 30, empty = off")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            ab, { ab = it },
            label = { Text(tr("Only from shift length (hours)")) }, placeholder = { Text(tr("empty = always, e.g. 6")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        de.zeiterfassung.shared.Countries.breakRuleText(settings.country)?.let { Hinweis(it) }
    }
    Abschnitt {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(tr("Ask if I have not clocked in"), style = MaterialTheme.typography.bodyLarge)
                Hinweis(tr("With buttons for usual hours, sick and vacation."))
            }
            Spacer(Modifier.size(12.dp))
            Switch(checked = nachfragen, onCheckedChange = { nachfragen = it })
        }
    }
    Button(
        onClick = {
            vm.saveSchedule(
                (1..7).filter { aktiv[it] == true }.associateWith { (von[it] ?: "") to (bis[it] ?: "") },
                pause, ab, nachfragen, onSaved,
            )
        },
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = CircleShape,
    ) { Text(tr("Save")) }
}
