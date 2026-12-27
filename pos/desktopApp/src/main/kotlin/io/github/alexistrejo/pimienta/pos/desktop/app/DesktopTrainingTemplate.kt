package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.BootstrapEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Seeds the training database from the demo template shared with Mobile (TrainingBootstrapImporter).
class DesktopTrainingTemplate(
    private val readTemplate: () -> String = { readResource(RESOURCE_NAME) },
    private val now: () -> Long = System::currentTimeMillis,
) {
    // Replaces all master data in the training database from the immutable template.
    suspend fun resetFromTemplate(runner: DesktopTransactionRunner) {
        val root = template()
        val siteJson = root.obj("site")
        val site = SiteEntity(
            id = siteJson.string("id"),
            name = siteJson.string("name"),
            address = siteJson.optString("address"),
            currency = siteJson.string("currency"),
        )
        val products = root.array("products").map { it.jsonObject.toProductEntity() }
        val users = root.array("users").map { it.jsonObject.toUserEntity() }
        val deviceJson = root.obj("device")
        val device = DeviceEntity(
            id = deviceJson.string("id"),
            name = deviceJson.string("name"),
            visibleCode = "T1",
            nextEventSequence = 1,
            siteId = site.id,
            status = deviceJson.optString("status", "SANDBOX"),
        )
        val openAmountCategories = (root["openAmountCategories"] as? JsonArray)?.map { it.jsonPrimitive.content }
            ?: listOf("Apoyo escolar", "Comida", "Bebida", "Snack", "Otro")
        val policy = PosPolicyEntity(
            id = 1,
            siteId = site.id,
            allowNegativeStock = true,
            allowOpenProducts = true,
            defaultNegativeStockLimit = 10,
            staleCatalogWarnHours = 24,
            staleCatalogBlockHours = 72,
            openAmountCategoriesJson = JsonArray(openAmountCategories.map(::JsonPrimitive)).toString(),
            stockless = false,
        )
        val bootstrap = BootstrapEntity(root.string("snapshotId"), root.getValue("schemaVersion").jsonPrimitive.int, now())

        runner.write {
            catalogDao().clearSites()
            catalogDao().clearProducts()
            userAndDeviceDao().clearUsers()
            catalogDao().clearPolicy()
            catalogDao().upsertSite(site)
            catalogDao().upsertProducts(products)
            userAndDeviceDao().upsertUsers(users)
            userAndDeviceDao().upsertDevice(device)
            catalogDao().upsertPolicy(policy)
            catalogDao().upsertBootstrap(bootstrap)
        }
    }

    // Inserts template users missing from an existing training database, such as a newly added demo admin.
    suspend fun ensureTemplateUsers(runner: DesktopTransactionRunner) {
        val users = template().array("users").map { it.jsonObject.toUserEntity() }
        runner.write {
            val missing = users.filter { userAndDeviceDao().findUserById(it.id) == null }
            if (missing.isNotEmpty()) userAndDeviceDao().upsertUsers(missing)
        }
    }

    private fun template(): JsonObject = Json.parseToJsonElement(readTemplate()).jsonObject

    private fun JsonObject.toProductEntity() = ProductEntity(
        id = string("id"),
        sku = string("sku"),
        barcode = string("barcode"),
        name = string("name"),
        saleCategory = string("saleCategory"),
        unit = string("unit"),
        price = string("price"),
        cost = string("cost"),
        available = getValue("available").jsonPrimitive.boolean,
        stock = string("stock"),
        stockMin = string("stockMin"),
        stockPolicy = string("stockPolicy"),
        negativeStockLimit = null,
    )

    private fun JsonObject.toUserEntity() = LocalUserEntity(
        id = string("id"),
        displayName = string("displayName"),
        role = LocalUser.normalizeRole(string("role")),
        pinHash = string("pinHash"),
        active = getValue("active").jsonPrimitive.boolean,
    )

    companion object {
        const val RESOURCE_NAME = "pos-training-bootstrap.json"

        private fun readResource(name: String): String =
            DesktopTrainingTemplate::class.java.classLoader.getResourceAsStream(name)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException("Training bootstrap resource missing: $name")
    }
}

private fun JsonObject.obj(key: String) = getValue(key).jsonObject
private fun JsonObject.array(key: String) = getValue(key).jsonArray
private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
private fun JsonObject.optString(key: String, fallback: String = "") = (this[key] as? JsonPrimitive)?.content ?: fallback
