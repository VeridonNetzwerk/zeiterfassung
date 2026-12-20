package de.zeiterfassung.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * Breit = Querformat oder Tablet. Dann gibt es eine seitliche Navigationsleiste
 * und die Inhalte stehen in zwei Spalten nebeneinander.
 */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Einheitlicher Abstand zwischen den Karten eines Bildschirms. */
val KartenAbstand = 12.dp

/**
 * Bildschirm mit zwei Bereichen. Hochkant stehen sie untereinander in einer
 * scrollbaren Spalte, quer nebeneinander, jede Spalte scrollt für sich.
 */
@Composable
fun ZweiSpalten(
    modifier: Modifier = Modifier,
    links: @Composable ColumnScope.() -> Unit,
    rechts: @Composable ColumnScope.() -> Unit,
) {
    if (isWide()) {
        Row(
            modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
                content = links,
            )
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
                content = rechts,
            )
        }
    } else {
        Column(
            modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(KartenAbstand),
        ) {
            links()
            rechts()
        }
    }
}
