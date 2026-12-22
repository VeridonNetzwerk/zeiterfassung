package de.zeiterfassung.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.zeiterfassung.R
import de.zeiterfassung.shared.Countries
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.I18n
import de.zeiterfassung.shared.tr
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.KartenAbstand
import de.zeiterfassung.ui.UiState
import java.text.Collator
import java.util.Currency

/** Read-only field that opens a list to choose from; long lists can be searched. */
@Composable
fun AuswahlFeld(label: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == value }?.second ?: value,
            onValueChange = {}, readOnly = true, label = { Text(label) }, singleLine = true,
            trailingIcon = { Icon(painterResource(R.drawable.ic_chevron), contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(onClickLabel = label) { open = true })
    }
    if (open) {
        var query by remember { mutableStateOf("") }
        val shown = options.filter { query.isBlank() || it.second.contains(query.trim(), true) || it.first.equals(query.trim(), true) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column {
                    if (options.size > 12) {
                        OutlinedTextField(query, { query = it }, label = { Text(tr("Search")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                    }
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(shown, key = { it.first }) { (key, name) ->
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (key == value) FontWeight.Bold else FontWeight.Normal,
                                color = if (key == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth().clickable { onChange(key); open = false }.padding(vertical = 14.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Cancel")) } },
        )
    }
}

/** Language, country, region, currency and paid holidays: in the first setup and in the settings. */
@Composable
fun RegionFormular(vm: AppViewModel, state: UiState, buttonText: String, onLanguage: (String) -> Unit = {}, onSaved: () -> Unit) {
    val s = state.dataset.settings
    var language by rememberSaveable(s.language) { mutableStateOf(s.language.ifBlank { I18n.language }) }
    var country by rememberSaveable(s.country) { mutableStateOf(s.country) }
    var region by rememberSaveable(s.region) { mutableStateOf(s.region) }
    var currency by rememberSaveable(s.currency) { mutableStateOf(s.currency) }
    var paid by rememberSaveable(s.holidaysPaidFrom) { mutableStateOf(s.holidaysPaidFrom.isNotBlank()) }

    val collator = remember(language) { Collator.getInstance(Format.locale) }
    val countries = remember(language) { Countries.all.keys.map { it to Countries.name(it) }.sortedWith(compareBy(collator) { it.second }) }
    val currencies = remember(language) {
        Countries.all.values.map { it.currency }.distinct().sorted().map { code ->
            code to runCatching { code + " · " + Currency.getInstance(code).getDisplayName(Format.locale) }.getOrDefault(code)
        }
    }
    val regions = Countries[country]?.regions.orEmpty()

    Abschnitt {
        AuswahlFeld(tr("Language"), language, I18n.LANGUAGES.toList()) {
            onLanguage(it) // first: the texts must be there when the new state is drawn
            language = it
        }
        AuswahlFeld(tr("Country"), country, countries) {
            if (it != country) { country = it; region = ""; currency = Countries[it]?.currency ?: currency }
        }
        if (regions.isNotEmpty()) {
            AuswahlFeld(
                tr("State or region"), region,
                listOf("" to tr("Whole country")) + regions.toList().sortedWith(compareBy(collator) { it.second }),
            ) { region = it }
        }
        AuswahlFeld(tr("Currency"), currency, currencies) { currency = it }
        Hinweis(tr("The country sets public holidays, date format and the first day of the week."))
    }
    androidx.compose.runtime.key(language) {
    Abschnitt {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(tr("Public holidays are paid"), style = MaterialTheme.typography.bodyLarge)
                Hinweis(tr("A holiday on one of your scheduled days then counts like a worked day, from this month on."))
            }
            Spacer(Modifier.size(12.dp))
            Switch(checked = paid, onCheckedChange = { paid = it })
        }
    }
    Button(
        onClick = { vm.saveRegion(language, country, region, currency, paid, onSaved) },
        enabled = country.isNotBlank(),
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = CircleShape,
    ) { Text(buttonText) }
    }
}

/** First start: country and language, then working hours and wage; everything but the first step can be skipped. */
@Composable
fun Einrichtung(vm: AppViewModel, state: UiState, step: Int, goTo: (Int) -> Unit, modifier: Modifier = Modifier) {
    var signIn by rememberSaveable { mutableStateOf(false) }
    // The texts switch as soon as a language is chosen; reading this state redraws the page.
    var shownIn by rememberSaveable { mutableStateOf(I18n.language) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(KartenAbstand),
        ) {
            Text(
                when {
                    step == 0 && signIn -> tr("Sign in")
                    step == 0 -> tr("Welcome", shownIn)
                    step == 1 -> tr("When do you usually work?")
                    else -> tr("What do you earn?")
                },
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 16.dp),
            )
            when (step) {
                0 -> if (signIn) {
                    ServerSeite(vm, state)
                    TextButton(onClick = { signIn = false }) { Text(tr("Back")) }
                } else {
                    Text(tr("Where do you work? You can change everything later."), style = MaterialTheme.typography.bodyLarge)
                    RegionFormular(
                        vm, state, tr("Next"),
                        onLanguage = {
                            I18n.use(it)
                            Format.use(it, state.dataset.settings.country, state.dataset.settings.currency)
                            shownIn = it
                        },
                    ) { goTo(1) }
                    val already = tr("I already use Zeiterfassung on a server")
                    TextButton(onClick = { signIn = true }, modifier = Modifier.fillMaxWidth()) { Text(already) }
                }
                1 -> {
                    PlanSeite(vm, state) { goTo(2) }
                    TextButton(onClick = { goTo(2) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Skip")) }
                }
                else -> {
                    LohnSeite(vm, state)
                    Button(onClick = { goTo(3) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
                        Text(if (state.dataset.wages.isEmpty()) tr("Skip") else tr("Done"))
                    }
                }
            }
        }
    }
}
