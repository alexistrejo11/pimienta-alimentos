package io.github.alexistrejo.pimienta.pos.data.local

import android.content.Context

// Device-local operational toggles that stay on the tablet and are not synced from the server.
class PosLocalPreferences(context: Context) : LocalSettings {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // When true, skip automatic tickets for carts that are only packaged products (distinct supplier barcode).
    override fun kitchenTicketPrintFilterEnabled(): Boolean = prefs.getBoolean(KEY_KITCHEN_TICKET_PRINT_FILTER, false)

    override fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KITCHEN_TICKET_PRINT_FILTER, enabled).apply()
    }

    // When true, catalog tiles show names in uppercase; stored catalog names are never changed.
    override fun salesCardNamesUppercase(): Boolean = prefs.getBoolean(KEY_SALES_CARD_NAMES_UPPERCASE, false)

    override fun setSalesCardNamesUppercase(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SALES_CARD_NAMES_UPPERCASE, enabled).apply()
    }

    // When true, catalog tiles show product SKU / supplier code below the price.
    override fun salesCardShowSku(): Boolean = prefs.getBoolean(KEY_SALES_CARD_SHOW_SKU, true)

    override fun setSalesCardShowSku(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SALES_CARD_SHOW_SKU, enabled).apply()
    }

    // Admin-only Manager resumen privacy: false = show money (default), true = mask amounts.
    override fun managerMoneyHidden(): Boolean = prefs.getBoolean(KEY_MANAGER_MONEY_HIDDEN, false)

    override fun setManagerMoneyHidden(hidden: Boolean) {
        prefs.edit().putBoolean(KEY_MANAGER_MONEY_HIDDEN, hidden).apply()
    }

    private companion object {
        const val PREFS = "pos-local-prefs"
        const val KEY_KITCHEN_TICKET_PRINT_FILTER = "kitchen_ticket_print_filter"
        const val KEY_SALES_CARD_NAMES_UPPERCASE = "sales_card_names_uppercase"
        const val KEY_SALES_CARD_SHOW_SKU = "sales_card_show_sku"
        const val KEY_MANAGER_MONEY_HIDDEN = "manager_money_hidden"
    }
}
