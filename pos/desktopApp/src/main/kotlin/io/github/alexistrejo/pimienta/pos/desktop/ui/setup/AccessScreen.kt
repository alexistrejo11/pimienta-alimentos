package io.github.alexistrejo.pimienta.pos.desktop.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.presentation.AccessHolder
import io.github.alexistrejo.pimienta.pos.desktop.presentation.AccessStage
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.presentation.allowedShiftAssignees
import io.github.alexistrejo.pimienta.pos.desktop.presentation.shiftAuthorizers
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.PosButton
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.Numpad
import io.github.alexistrejo.pimienta.pos.desktop.ui.theme.PosLogoImage
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Shift

// Loading, waiting-for-catalog and Abrir turno screens, ported from Mobile MainActivity.

// Waits for the training template import without blocking the Compose UI thread.
@Composable
internal fun Loading(
    message: String?,
    reload: () -> Unit,
    onResetEnrollment: (() -> Unit)? = null,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PosLogoImage(Modifier.size(64.dp).padding(bottom = 16.dp))
            Text("Pimienta POS", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text(
                message ?: "Preparando datos locales…",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            PosButton("Sincronizar con el servidor", reload, primary = true)
            if (onResetEnrollment != null) {
                Spacer(Modifier.height(12.dp))
                PosButton("Volver a conectar dispositivo", onResetEnrollment, primary = false)
            }
        }
    }
}

// Displays a visual two-step progress indicator at the top of the shift opening workflow.
@Composable
private fun ShiftOpeningStepHeader(currentStage: AccessStage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val isStep1 = currentStage == AccessStage.AUTHENTICATE_AUTHORIZER

        // Step 1 Badge
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            color = if (isStep1) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = "PASO 1 DE 2",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isStep1) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "1. Autorización PIN",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isStep1) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Step 2 Badge
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            color = if (!isStep1) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = "PASO 2 DE 2",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!isStep1) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "2. Cajero y Fondo",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (!isStep1) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// Handles authorization and shift assignment workflow before opening a local shift.
@Composable
internal fun Access(
    users: List<LocalUser>,
    ports: ScreenPorts,
    notice: String?,
    mode: RuntimeMode,
    opened: (Shift) -> Unit,
    message: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    val authorizers = remember(users) { shiftAuthorizers(users) }
    // The holder owns the wizard draft; the snapshot saver keeps the same contract as Mobile.
    val createHolder = { saved: String? ->
        AccessHolder(ports.shiftOpening, ports.scheduler, scope, ports.io, saved, authorizers.firstOrNull()?.id)
    }
    val holder = rememberSaveable(ports, saver = Saver<AccessHolder, String>(save = { it.snapshot() }, restore = { createHolder(it) })) {
        createHolder(null)
    }
    val ui by holder.state.collectAsState()
    val stage = ui.stage
    val busy = ui.busy
    val selectedAuthorizer = remember(ui.selectedAuthorizerId, authorizers) { authorizers.firstOrNull { it.id == ui.selectedAuthorizerId } ?: authorizers.firstOrNull() }
    val authenticatedAuthorizer = remember(ui.authenticatedAuthorizerId, users) { users.firstOrNull { it.id == ui.authenticatedAuthorizerId } }
    val selectedAssignee = remember(ui.selectedAssigneeId, users) { users.firstOrNull { it.id == ui.selectedAssigneeId } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                // Header with step progress bar
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (stage == AccessStage.AUTHENTICATE_AUTHORIZER) {
                        Text("Abrir turno", style = MaterialTheme.typography.headlineSmall)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Abrir turno", style = MaterialTheme.typography.headlineSmall)
                            PosButton(
                                label = "← Cambiar autorizador",
                                click = holder::changeAuthorizer,
                                primary = false,
                            )
                        }
                    }
                    ShiftOpeningStepHeader(stage)
                }

                if (stage == AccessStage.AUTHENTICATE_AUTHORIZER) {
                    // Step 1: Authorizer election and PIN verification
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Paso 1: Identificación del autorizador",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Selecciona tu perfil (Gerente o Administrador) e ingresa tu PIN de seguridad para autorizar la apertura del turno.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (mode == RuntimeMode.SANDBOX) {
                                    "Modo capacitación: Una vez abierto el turno, el sistema permanecerá en modo de venta hasta completar el corte de caja."
                                } else {
                                    "Aviso importante: Al abrir turno, la caja queda en modo de venta exclusivo y no se podrá salir ni cambiar de modo hasta realizar el corte de caja."
                                },
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    if (authorizers.isEmpty()) {
                        Text(
                            "No hay usuarios Gerente o Administrador activos registrados en esta caja.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("1. Selecciona el perfil del autorizador:", style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(authorizers, key = { it.id }) { profile ->
                                    PosButton(
                                        profile.displayTitle(mode == RuntimeMode.SANDBOX),
                                        { holder.selectAuthorizer(profile.id) },
                                        selected = selectedAuthorizer?.id == profile.id,
                                    )
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("2. Ingresa tu PIN de autorización:", style = MaterialTheme.typography.titleSmall)
                        Numpad(ui.pin, holder::setPin, masked = true)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val activeErr1 = ui.error ?: notice?.takeIf { !it.startsWith("✓") }
                        activeErr1?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                        PosButton(
                            label = if (busy) "Verificando PIN…" else "Continuar a asignar cajero y fondo →",
                            click = { holder.verifyAuthorizer(selectedAuthorizer, users) },
                            enabled = !busy && selectedAuthorizer != null,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    // Step 2: Assignee election and initial cash float
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    "AUTORIZACIÓN CONFIRMADA",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    "Autorizado por: ${authenticatedAuthorizer?.displayName ?: ""} (${authenticatedAuthorizer?.spanishRoleLabel ?: ""})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        Text(
                            "Paso 2: Asignación de cajero y fondo inicial",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Elige la persona que operará la caja durante este turno e ingresa el efectivo inicial con el que iniciará el cajón de dinero.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    val auth = authenticatedAuthorizer
                    val allowedAssignees = remember(auth, users) {
                        if (auth != null) allowedShiftAssignees(auth, users) else emptyList()
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. ¿Quién operará la caja en este turno?", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (auth?.isAdmin == true) {
                                "Como Administrador, puedes asignar este turno a cualquier perfil registrado."
                            } else {
                                "Como Gerente, puedes asignar el turno a ti mismo o a un cajero. (No se permite asignar turno a otros gerentes)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(allowedAssignees, key = { it.id }) { profile ->
                                PosButton(
                                    profile.displayTitle(mode == RuntimeMode.SANDBOX),
                                    { holder.selectAssignee(profile.id) },
                                    selected = selectedAssignee?.id == profile.id,
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("2. Fondo inicial en efectivo (Cajón de dinero):", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Ingresa la cantidad exacta de efectivo entregada para iniciar caja.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Numpad(ui.opening, holder::setOpening, decimal = true)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val activeErr2 = ui.error ?: notice?.takeIf { !it.startsWith("✓") }
                        activeErr2?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                        PosButton(
                            label = if (busy) "Abriendo turno…" else "Confirmar y abrir turno",
                            click = { holder.openShift(selectedAssignee, opened, message) },
                            enabled = !busy && selectedAssignee != null,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
