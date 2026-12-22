package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.sync.BootstrapResponse
import io.github.alexistrejo.pimienta.pos.data.sync.ChangesResponse
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory

// Device API bodies with anonymized demo data, shared by the Desktop sync tests.
internal object SyncTestPayloads {
    fun bootstrapJson(
        snapshotId: String = "snap-1",
        cursor: String = "cur-1",
        deviceName: String = "Caja servidor",
        lastDeviceSequence: Long? = 7,
    ) = """
        {"schemaVersion":1,"kind":"FULL","snapshotId":"$snapshotId","generatedAt":"2026-12-21T10:00:00Z",
         "site":{"id":"site-1","name":"Sede Centro","address":"Calle 1","currency":"MXN"},
         "device":{"id":"dev-1","name":"$deviceName","visibleCode":"T1","status":"ACTIVE","lastDeviceSequence":${lastDeviceSequence ?: "null"}},
         "operators":[
           {"id":"op-1","displayName":"Cajera Demo","role":"cashier","pinHash":"h1","active":true},
           {"id":"op-2","displayName":"Admin Demo","role":"SUPERADMIN","pinHash":"h2","active":true}],
         "products":[
           {"id":"p-1","sku":"AGUA600","barcode":"750100","name":"Agua 600 ml","saleCategory":"Bebidas","unit":"PIECE",
            "priceCentavos":1500,"costCentavos":800,"available":true,"stockQuantity":24,"stockMinQuantity":6,"stockPolicy":"CONTROLLED"},
           {"id":"p-2","sku":"SAND01","name":"Sándwich","saleCategory":"Comida","unit":"PIECE",
            "priceCentavos":3500,"costCentavos":2000,"available":true,"stockQuantity":0,"stockMinQuantity":0}],
         "openAmountCategories":["Varios","Bebidas",""],
         "policies":{"allowOpenProducts":true,"staleCatalogWarnHours":12,"staleCatalogBlockHours":48,
                     "openAmountCategories":["Varios"],"stockless":false,"highSaleWarningCentavos":50000},
         "cursors":{"changes":"$cursor"}}
    """.trimIndent()

    fun bootstrap(snapshotId: String = "snap-1", cursor: String = "cur-1", deviceName: String = "Caja servidor", lastDeviceSequence: Long? = 7): BootstrapResponse =
        DeviceApiFactory.json().decodeFromString(BootstrapResponse.serializer(), bootstrapJson(snapshotId, cursor, deviceName, lastDeviceSequence))

    fun changes(body: String): ChangesResponse = DeviceApiFactory.json().decodeFromString(ChangesResponse.serializer(), body)
}
