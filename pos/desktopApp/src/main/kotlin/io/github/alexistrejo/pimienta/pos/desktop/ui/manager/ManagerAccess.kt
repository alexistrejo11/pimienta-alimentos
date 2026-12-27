package io.github.alexistrejo.pimienta.pos.desktop.ui.manager

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PinCheck
import io.github.alexistrejo.pimienta.pos.domain.LocalUser

// Requests Manager authorization without changing the cashier session.
// With no local manager or admin it opens directly, like Mobile.
@Composable
internal fun ManagerAccess(
    users: List<LocalUser>,
    verifyPin: PinCheck,
    training: Boolean,
    onDismiss: () -> Unit,
    onAuthorized: (LocalUser) -> Unit
) {
    val managers = remember(users) { users.filter { it.active && it.isManagerOrAdmin } }
    if (managers.isEmpty()) {
        val fallback = users.firstOrNull() ?: LocalUser(id = "manager", displayName = "Gerente", role = "MANAGER", pinHash = "", active = true)
        LaunchedEffect(Unit) { onAuthorized(fallback) }
    } else {
        ManagerPinDialog(
            users = users,
            title = "Autorizar acceso a Manager",
            verifyPin = verifyPin,
            training = training,
            onDismiss = onDismiss,
            onApproved = { manager, _ -> onAuthorized(manager) },
        )
    }
}
