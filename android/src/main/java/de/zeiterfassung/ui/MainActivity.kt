package de.zeiterfassung.ui

import de.zeiterfassung.shared.tr
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.zeiterfassung.R
import de.zeiterfassung.ui.screens.CalendarScreen
import de.zeiterfassung.ui.screens.Einrichtung
import de.zeiterfassung.ui.screens.MoreScreen
import de.zeiterfassung.ui.screens.MonthsScreen
import de.zeiterfassung.ui.screens.TodayScreen

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val formats = (application as de.zeiterfassung.App).controller.formats()
        setContent {
            val vm: AppViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            ZeiterfassungTheme(themeMode = state.themeMode, akzent = state.accent) {
                // Statusleiste passend zum Design: helle Symbole im dunklen Design.
                val dunkel = LocalIstDunkel.current
                LaunchedEffect(dunkel) {
                    enableEdgeToEdge(
                        statusBarStyle = if (dunkel) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = if (dunkel) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    )
                }
                // Texts are read while drawing, so a new language needs a fresh activity.
                LaunchedEffect(state.formats) { if (state.loaded && state.formats != formats) recreate() }
                MainScaffold(vm)
            }
        }
    }
}

@Composable
private fun MainScaffold(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val tabs = listOf(
        Triple(tr("Today"), R.drawable.ic_tab_today, 0),
        Triple(tr("Calendar"), R.drawable.ic_tab_calendar, 1),
        Triple(tr("Months"), R.drawable.ic_tab_months, 2),
        Triple(tr("More"), R.drawable.ic_tab_more, 3),
    )
    val breit = isWide()

    // First start: -1 = not decided yet, 0 to 2 = setup step, 3 = done.
    var setup by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(state.loaded, state.needsSetup, state.loggedIn) {
        if (!state.loaded) return@LaunchedEffect
        if (setup == -1) setup = if (state.needsSetup) 0 else 3
        // Signed in to a server that already has data: nothing left to set up.
        else if (setup == 0 && !state.needsSetup && state.loggedIn) setup = 3
    }
    if (setup < 3) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding -> if (setup >= 0) Einrichtung(vm, state, setup, { setup = it }, Modifier.padding(padding)) }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!breit) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    tabs.forEach { (label, icon, index) ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(painterResource(icon), contentDescription = null) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(Modifier.padding(innerPadding)) {
            if (breit) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(Modifier.weight(1f))
                    tabs.forEach { (label, icon, index) ->
                        NavigationRailItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(painterResource(icon), contentDescription = null) },
                            label = { Text(label) },
                            colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            val inhalt = Modifier.weight(1f)
            when (selectedTab) {
                0 -> TodayScreen(vm, state, inhalt)
                1 -> CalendarScreen(vm, state, inhalt)
                2 -> MonthsScreen(vm, state, inhalt)
                3 -> MoreScreen(vm, state, inhalt)
            }
        }
    }
}
