package io.github.alexistrejo.pimienta.pos.desktop.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.BootstrapEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import kotlinx.coroutines.flow.Flow

// Manages site, product catalog, categories, policies, and bootstrap snapshots.
@Dao
interface CatalogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSite(site: SiteEntity)

    // Mirrors Mobile SiteDao.clear(): enrollment replaces the single site row.
    @Query("DELETE FROM site")
    suspend fun clearSites()

    @Query("SELECT * FROM site LIMIT 1")
    suspend fun currentSite(): SiteEntity?

    @Query("SELECT * FROM site LIMIT 1")
    fun observeSite(): Flow<SiteEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(products: List<ProductEntity>)

    @Query("SELECT * FROM product WHERE id = :id LIMIT 1")
    suspend fun findProductById(id: String): ProductEntity?

    @Query("SELECT * FROM product ORDER BY name ASC")
    suspend fun listProducts(): List<ProductEntity>

    @Query("SELECT * FROM product ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("UPDATE product SET stock = :stock WHERE id = :productId")
    suspend fun updateProductStock(productId: String, stock: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<CatalogCategoryEntity>)

    @Query("SELECT * FROM catalog_category WHERE active = 1 ORDER BY name ASC")
    suspend fun listActiveCategories(): List<CatalogCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPolicy(policy: PosPolicyEntity)

    @Query("SELECT * FROM pos_policy WHERE id = 1 LIMIT 1")
    suspend fun currentPolicy(): PosPolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBootstrap(snapshot: BootstrapEntity)

    @Query("SELECT * FROM bootstrap_snapshot WHERE snapshotId = :snapshotId LIMIT 1")
    suspend fun findBootstrap(snapshotId: String): BootstrapEntity?
}
