package io.github.alexistrejo.pimienta.pos.data.local

// Device-local operational toggles that stay on the terminal and are not synced from the server.
interface LocalSettings {
    fun kitchenTicketPrintFilterEnabled(): Boolean
    fun setKitchenTicketPrintFilterEnabled(enabled: Boolean)
    fun salesCardNamesUppercase(): Boolean
    fun setSalesCardNamesUppercase(enabled: Boolean)
    fun salesCardShowSku(): Boolean
    fun setSalesCardShowSku(enabled: Boolean)
    fun managerMoneyHidden(): Boolean
    fun setManagerMoneyHidden(hidden: Boolean)
}
