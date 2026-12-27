package io.github.alexistrejo.pimienta.pos.desktop.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

// Stores the active site projection received from bootstrap.
@Entity(tableName = "site")
data class SiteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val address: String,
    val currency: String,
)

// Stores a catalog product with exact decimal quantities represented as text.
@Entity(tableName = "product")
data class ProductEntity(
    @PrimaryKey val id: String,
    val sku: String,
    val barcode: String?,
    val name: String,
    val saleCategory: String,
    val unit: String,
    val price: String,
    val cost: String,
    val available: Boolean,
    val stock: String,
    val stockMin: String,
    val stockPolicy: String,
    val negativeStockLimit: Int?,
    val centralStock: String = stock,
)

// Stores active POS categories used by catalog grouping and open-amount sales.
@Entity(tableName = "catalog_category", primaryKeys = ["siteId", "name"])
data class CatalogCategoryEntity(
    val siteId: String,
    val name: String,
    val active: Boolean = true,
)

// Stores the site operational policy projection independently from products.
@Entity(tableName = "pos_policy")
data class PosPolicyEntity(
    @PrimaryKey val id: Int = 1,
    val siteId: String,
    val allowNegativeStock: Boolean,
    val allowOpenProducts: Boolean,
    val defaultNegativeStockLimit: Int?,
    val staleCatalogWarnHours: Int,
    val staleCatalogBlockHours: Int,
    val openAmountCategoriesJson: String,
    val stockless: Boolean = false,
    val highSaleWarningCentavos: Long? = null,
    val highChangeWarningCentavos: Long? = null,
)

// Records applied bootstrap snapshots to prevent duplicate imports.
@Entity(tableName = "bootstrap_snapshot")
data class BootstrapEntity(
    @PrimaryKey val snapshotId: String,
    val schemaVersion: Int,
    val appliedAtEpochMillis: Long,
)
