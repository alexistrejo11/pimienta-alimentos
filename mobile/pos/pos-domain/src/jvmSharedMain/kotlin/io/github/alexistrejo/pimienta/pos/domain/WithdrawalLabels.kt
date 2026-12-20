package io.github.alexistrejo.pimienta.pos.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Spanish labels for withdrawal history and tickets. Stored codes and statuses are never rewritten.
object WithdrawalLabels {
    private val timestampFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    fun reason(code: String): String = when (code) {
        "RESGUARDO_EFECTIVO" -> "Resguardo de efectivo"
        else -> code
    }

    // Falls back to the stored id when the user was removed from this terminal.
    fun operator(userId: String, displayName: String?): String =
        displayName?.takeIf { it.isNotBlank() } ?: "Operador #$userId"

    fun operator(userId: String, user: LocalUser?): String =
        operator(userId, user?.displayName)

    // Uses the role captured when the withdrawal was signed, not the user's current role.
    fun role(rawRole: String): String = LocalUser.spanishRoleLabel(rawRole)

    fun timestamp(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(timestampFormatter)

    // Maps print_job.status values written by PosRepository and PrintJobProcessor.
    fun printStatus(status: String?): String = when (status) {
        "PRINTED" -> "Impreso"
        "PENDING", "PRINTING" -> "Pendiente"
        "FAILED" -> "Error"
        "EXPIRED" -> "Expirado"
        null -> "Sin registro"
        else -> status
    }

    // Maps outbox_event.status values written by PosRepository and SyncDao.
    fun syncStatus(status: String?): String = when (status) {
        "SYNCED" -> "Sincronizado"
        "PENDING", "IN_FLIGHT", "FAILED_RETRYABLE", "RETRY" -> "En cola"
        "REJECTED" -> "Rechazado"
        null -> "Sin registro"
        else -> status
    }
}
