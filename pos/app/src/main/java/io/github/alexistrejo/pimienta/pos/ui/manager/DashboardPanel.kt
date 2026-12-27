package io.github.alexistrejo.pimienta.pos.ui.manager

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
// Shows daily local metrics as flat operational tiles.
@Composable
internal fun DashboardPanel(summary: DashboardSummary?, pendingEvents: Int, modifier: Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Resumen del día", style = MaterialTheme.typography.headlineSmall)
            Text("Métricas acumuladas de toda la jornada (suma de todos los turnos del día en esta tablet).", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (summary == null) Text("Cargando resumen local…", color = MaterialTheme.colorScheme.onSurfaceVariant) else {
                MetricGrid(summary, pendingEvents)
                Text("Productos más vendidos hoy", style = MaterialTheme.typography.titleMedium)
                if (summary.topProducts.isEmpty()) EmptySurface("Aún no hay ventas registradas hoy.") else summary.topProducts.forEachIndexed { index, product ->
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}", modifier = Modifier.width(32.dp))
                            Text(product.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${product.quantity} · ${privacyMoney(product.amountCentavos)}", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

// Renders the dashboard metric grid responsively.
@Composable
private fun MetricGrid(summary: DashboardSummary, pendingEvents: Int) {
    MetricTiles(
        listOf(
            "Ventas netas" to privacyMoney(summary.netCentavos),
            "Ventas brutas" to privacyMoney(summary.grossCentavos),
            "Descuentos / cortesías" to privacyMoney(summary.discountsCentavos),
            "Tickets" to summary.ticketCount.toString(),
            "Ticket promedio" to privacyMoney(summary.averageTicketCentavos),
            "Efectivo cobrado" to privacyMoney(summary.cashCollectedCentavos),
            "Sangrías" to "${summary.withdrawalCount} · ${privacyMoney(summary.withdrawalsCentavos)}",
            "Mermas" to summary.wasteCount.toString(),
            "Ventas canceladas" to summary.cancelledCount.toString(),
            "Pendientes sync" to pendingEvents.toString(),
        )
    )
}

