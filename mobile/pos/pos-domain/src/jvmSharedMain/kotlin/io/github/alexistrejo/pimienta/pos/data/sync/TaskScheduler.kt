package io.github.alexistrejo.pimienta.pos.data.sync

// Platform scheduler for background sync and print queue draining.
interface TaskScheduler {
    fun enqueueSync()
    fun cancelSync()
    fun enqueuePrint()
    fun enqueuePrintAfterLink()
    fun cancelPrint()
}
