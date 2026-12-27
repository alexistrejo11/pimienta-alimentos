package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import io.github.alexistrejo.pimienta.pos.desktop.sync.loadProperties
import io.github.alexistrejo.pimienta.pos.desktop.sync.propertiesFileLock
import io.github.alexistrejo.pimienta.pos.desktop.sync.updateProperties
import java.nio.file.Path

// Persists the active runtime mode (Mobile AndroidRuntimeModeStore): debug builds start in training.
class DesktopRuntimeModeStore(private val file: Path, private val isDebug: Boolean) : RuntimeModeStore {
    override fun mode(): RuntimeMode {
        val value = read(file, KEY) ?: return if (isDebug) RuntimeMode.SANDBOX else RuntimeMode.PRODUCTION
        return RuntimeMode.entries.firstOrNull { it.name == value } ?: RuntimeMode.PRODUCTION
    }

    override fun setMode(mode: RuntimeMode) = updateProperties(file) { setProperty(KEY, mode.name) }

    private companion object {
        const val KEY = "runtime.mode"
    }
}

// Device-local operational toggles that stay on this PC and are not synced (Mobile PosLocalPreferences).
class DesktopLocalSettings(private val file: Path) : LocalSettings {
    // When true, skip automatic tickets for carts that are only packaged products (distinct supplier barcode).
    override fun kitchenTicketPrintFilterEnabled() = flag(KEY_KITCHEN_TICKET_PRINT_FILTER, false)

    override fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) = setFlag(KEY_KITCHEN_TICKET_PRINT_FILTER, enabled)

    // When true, catalog tiles show names in uppercase; stored catalog names are never changed.
    override fun salesCardNamesUppercase() = flag(KEY_SALES_CARD_NAMES_UPPERCASE, false)

    override fun setSalesCardNamesUppercase(enabled: Boolean) = setFlag(KEY_SALES_CARD_NAMES_UPPERCASE, enabled)

    // When true, catalog tiles show product SKU / supplier code below the price.
    override fun salesCardShowSku() = flag(KEY_SALES_CARD_SHOW_SKU, true)

    override fun setSalesCardShowSku(enabled: Boolean) = setFlag(KEY_SALES_CARD_SHOW_SKU, enabled)

    // Admin-only Manager resumen privacy: false = show money (default), true = mask amounts.
    override fun managerMoneyHidden() = flag(KEY_MANAGER_MONEY_HIDDEN, false)

    override fun setManagerMoneyHidden(hidden: Boolean) = setFlag(KEY_MANAGER_MONEY_HIDDEN, hidden)

    private fun flag(key: String, default: Boolean) = read(file, key)?.toBooleanStrictOrNull() ?: default

    private fun setFlag(key: String, value: Boolean) = updateProperties(file) { setProperty(key, value.toString()) }

    private companion object {
        const val KEY_KITCHEN_TICKET_PRINT_FILTER = "kitchen_ticket_print_filter"
        const val KEY_SALES_CARD_NAMES_UPPERCASE = "sales_card_names_uppercase"
        const val KEY_SALES_CARD_SHOW_SKU = "sales_card_show_sku"
        const val KEY_MANAGER_MONEY_HIDDEN = "manager_money_hidden"
    }
}

private fun read(file: Path, key: String): String? = synchronized(propertiesFileLock) { loadProperties(file).getProperty(key) }
