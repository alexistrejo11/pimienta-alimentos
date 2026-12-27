package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.PinVerifier
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider

// Checks an active local user's PIN using the shared PinVerifier (same flow as Mobile's AuthenticateUser).
// The user lookup always runs on the database of `mode`, so the SANDBOX training shortcut can only
// ever match training users, never production ones.
class DesktopAuthenticateUser(
    private val provider: DesktopDatabaseProvider,
    private val mode: RuntimeMode = provider.modes.mode(),
) {
    suspend operator fun invoke(userId: String, pin: String): Boolean =
        provider.transactionRunner(mode).database.userAndDeviceDao().findUserById(userId)
            ?.let { it.active && PinVerifier.matches(pin, it.pinHash, mode == RuntimeMode.SANDBOX) }
            ?: false
}
