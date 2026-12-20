package io.github.alexistrejo.pimienta.pos.domain

// Centralizes when training mode switches require a production manager PIN.
object TrainingModePolicy {
    fun requiresPinForModeSwitch(
        isDebug: Boolean,
        isEnrolled: Boolean,
    ): Boolean = !isDebug && isEnrolled
}
