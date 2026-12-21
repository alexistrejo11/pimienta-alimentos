package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.PinVerifier

// Checks an active local user's PIN. The training shortcut PIN only applies in SANDBOX.
internal class AuthenticateUser(private val store: PosLocalStore) {
    operator fun invoke(userId: String, pin: String): Boolean =
        store.database.userDao().find(userId)
            ?.let { it.active && PinVerifier.matches(pin, it.pinHash, store.mode == RuntimeMode.SANDBOX) }
            ?: false
}
