package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.catalog.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.devices.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.setup.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ManagerHolder
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Shift

// Describes the local Manager workspace navigation.
private enum class ManagerSection(val label: String) {
    DASHBOARD("Resumen del día"),
    Z_CLOSE("Resumen y corte de turno"),
    HISTORY("Historial"),
    PRODUCTS("Productos"),
    CONFIG("Configuración"),
    STATUS("Estado"),
}

// Renders the Manager workspace with a visual dashboard and local database-backed sections.
// Without an open shift only the dashboard, products, configuration and status are available.
@Composable
internal fun ManagerPanel(
    shift: Shift? = null,
    manager: LocalUser,
    users: List<LocalUser> = emptyList(),
    products: List<Product>,
    pendingEvents: Int,
    ports: ScreenPorts,
    dark: Boolean = true,
    onTheme: (Boolean) -> Unit = {},
    onReturnToSale: () -> Unit,
    onShiftClosed: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val holder = remember(ports, manager.id) {
        ManagerHolder(manager, ports.manager, ports.remote, ports.scheduler, scope, ports.io)
    }
    val ui by holder.state.collectAsState()
    var activeShift by remember { mutableStateOf(shift) }
    LaunchedEffect(shift) {
        if (shift != null) activeShift = shift
    }
    val effectiveShift = activeShift ?: shift

    val availableSections = remember(effectiveShift) {
        if (effectiveShift != null) {
            ManagerSection.entries
        } else {
            listOf(ManagerSection.DASHBOARD, ManagerSection.PRODUCTS, ManagerSection.CONFIG, ManagerSection.STATUS)
        }
    }
    var section by rememberSaveable { mutableStateOf(ManagerSection.DASHBOARD) }

    var webCentralMessage by rememberSaveable { mutableStateOf<String?>(null) }
    // Register-wide setting: Admin and Gerente see the same thing; only the Admin can change it in Configuración.
    val moneyHidden = ui.moneyHidden
    LaunchedEffect(holder, effectiveShift?.id) { holder.loadSummary() }

    // Movable so the section keeps its state when the window switches between wide and narrow layouts.
    val sectionContent = remember(dark, onTheme) {
        movableContentOf { modifier: Modifier ->
            ManagerSectionContent(
                section = section,
                shift = effectiveShift,
                manager = manager,
                users = users,
                products = products,
                pendingEvents = pendingEvents,
                summary = ui.summary,
                ports = ports,
                holder = holder,
                dark = dark,
                onTheme = onTheme,
                moneyHidden = ui.moneyHidden,
                showMoneyPrivacy = manager.isAdmin,
                onToggleMoneyPrivacy = holder::toggleMoneyPrivacy,
                refresh = holder::refreshSummary,
                onShiftClosed = onShiftClosed,
                modifier = modifier,
            )
        }
    }

    CompositionLocalProvider(LocalManagerMoneyHidden provides moneyHidden) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val landscape = maxWidth > maxHeight
            Column(Modifier.fillMaxSize()) {
                ManagerHeader(
                    shift = effectiveShift,
                    manager = manager,
                    onReturn = onReturnToSale,
                    onOpenWebCentral = {
                        webCentralMessage =
                            "La URL de Web Central se configurará con el entorno de la sede; las operaciones locales siguen disponibles."
                    },
                )
                webCentralMessage?.let {
                    Text(
                        it,
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (landscape) Row(Modifier.weight(1f).fillMaxWidth()) {
                    ManagerSideNav(section, { section = it }, availableSections, Modifier.width(188.dp).fillMaxHeight())
                    HorizontalDivider(modifier = Modifier.fillMaxHeight().width(1.dp))
                    sectionContent(Modifier.weight(1f))
                } else {
                    ManagerCompactNav(section, { section = it }, availableSections)
                    sectionContent(Modifier.weight(1f))
                }
            }
        }
    }
}

// Keeps return and Web Central shortcuts visible in every section.
@Composable
private fun ManagerHeader(
    shift: Shift?,
    manager: LocalUser,
    onReturn: () -> Unit,
    onOpenWebCentral: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PosButton(
            label = if (shift != null) "Volver a caja" else "Volver",
            click = onReturn,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        )
        Column(Modifier.weight(1f)) {
            Text("Panel de control", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (shift != null) "Turno ${shift.id.take(4).uppercase()} · ${manager.displayName}"
                else "Sin turno activo · ${manager.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PosButton(
            label = "Web Central",
            click = onOpenWebCentral,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// Provides persistent navigation on wide windows.
@Composable
private fun ManagerSideNav(selected: ManagerSection, choose: (ManagerSection) -> Unit, sections: List<ManagerSection>, modifier: Modifier) {
    Column(modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sections.forEach { item ->
            PosButton(
                label = item.label,
                click = { choose(item) },
                selected = selected == item,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                maxLines = 3,
            )
        }
    }
}

// Uses a compact selector on narrow (portrait) windows.
@Composable
private fun ManagerCompactNav(selected: ManagerSection, choose: (ManagerSection) -> Unit, sections: List<ManagerSection>) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        PosButton("Sección: ${selected.label}", { expanded = true }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp))
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sections.forEach { item -> DropdownMenuItem(text = { Text(item.label) }, onClick = { choose(item); expanded = false }) }
        }
    }
}

// Routes each Manager area while preserving the local session.
@Composable
private fun ManagerSectionContent(
    section: ManagerSection,
    shift: Shift?,
    manager: LocalUser,
    users: List<LocalUser>,
    products: List<Product>,
    pendingEvents: Int,
    summary: DashboardSummary?,
    ports: ScreenPorts,
    holder: ManagerHolder,
    dark: Boolean,
    onTheme: (Boolean) -> Unit,
    moneyHidden: Boolean,
    showMoneyPrivacy: Boolean,
    onToggleMoneyPrivacy: () -> Unit,
    refresh: () -> Unit,
    onShiftClosed: () -> Unit,
    modifier: Modifier
) {
    when (section) {
        ManagerSection.DASHBOARD -> DashboardPanel(summary, pendingEvents, modifier)
        ManagerSection.Z_CLOSE -> if (shift != null) ZClosePanel(shift, manager, users, summary, ports, holder, refresh, onShiftClosed, modifier)
        ManagerSection.HISTORY -> if (shift != null) HistoryPanel(shift, manager, holder, modifier)
        ManagerSection.PRODUCTS -> ProductsPanel(products, holder, modifier)
        ManagerSection.CONFIG -> ConfigPanel(
            ports = ports,
            modifier = modifier,
            dark = dark,
            onTheme = onTheme,
            moneyHidden = moneyHidden,
            showMoneyPrivacy = showMoneyPrivacy,
            onToggleMoneyPrivacy = onToggleMoneyPrivacy,
        )
        ManagerSection.STATUS -> StatusPanel(pendingEvents, ports, modifier)
    }
}

// Lays out compact supervision tiles without exposing an accounting ledger.
@Composable
internal fun MetricTiles(metrics: List<Pair<String, String>>) {
    BoxWithConstraints {
        val columns = if (maxWidth >= 540.dp) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            metrics.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, value) -> MetricTile(label, value, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// Creates a flat metric tile with a clear numeric hierarchy.
@Composable
internal fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Keeps empty states explicit instead of rendering a blank surface.
@Composable
internal fun EmptySurface(message: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
        Text(message, Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
