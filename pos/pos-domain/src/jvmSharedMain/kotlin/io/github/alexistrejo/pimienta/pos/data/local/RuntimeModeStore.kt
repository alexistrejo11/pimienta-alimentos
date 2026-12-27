package io.github.alexistrejo.pimienta.pos.data.local

// Persists the active runtime mode (production vs training sandbox) across restarts.
interface RuntimeModeStore {
    fun mode(): RuntimeMode
    fun setMode(mode: RuntimeMode)
}
