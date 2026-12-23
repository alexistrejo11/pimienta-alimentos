package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.BootstrapResponse
import io.github.alexistrejo.pimienta.pos.data.sync.ChangesResponse
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApi
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceConfigStore
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSequenceClock
import io.github.alexistrejo.pimienta.pos.data.sync.EventResult
import io.github.alexistrejo.pimienta.pos.data.sync.OperatorDto
import io.github.alexistrejo.pimienta.pos.data.sync.PoliciesDto
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.RenameDeviceRequest
import io.github.alexistrejo.pimienta.pos.data.sync.SiteDto
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.BootstrapEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString

// Applies server catalog snapshots and deltas to the production database, mirroring the
// sync half of Mobile ProvisioningRepository (applyBootstrap, applyChanges, pending device name).
// Training never syncs, so every write targets RuntimeMode.PRODUCTION.
class DesktopCatalogSync(
    private val provider: DesktopDatabaseProvider,
    private val deviceConfig: DeviceConfigStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = DeviceApiFactory.json()
    private val runner get() = provider.transactionRunner(RuntimeMode.PRODUCTION)

    // Replaces site, catalog, operators, categories and policy with the snapshot in one transaction.
    // Outbox rows and shifts are operational data and are never touched here.
    suspend fun applyBootstrap(snapshot: BootstrapResponse, syncedEvents: List<EventResult> = emptyList()) {
        runner.write {
            catalogDao().clearSites()
            catalogDao().clearProducts()
            userAndDeviceDao().clearUsers()
            catalogDao().clearCategories()
            catalogDao().clearPolicy()
            catalogDao().upsertSite(SiteEntity(snapshot.site.id, snapshot.site.name, snapshot.site.address, snapshot.site.currency))
            // Reconciles the causal clock with the server without wiping operational outbox rows.
            userAndDeviceDao().currentDevice()?.let { existing ->
                val nextSequence = DeviceSequenceClock.next(existing.nextEventSequence, snapshot.device.lastDeviceSequence)
                userAndDeviceDao().upsertDevice(
                    existing.copy(
                        id = snapshot.device.id,
                        name = snapshot.device.name,
                        visibleCode = snapshot.device.visibleCode,
                        nextEventSequence = nextSequence,
                        siteId = snapshot.site.id,
                        status = snapshot.device.status,
                    ),
                )
            }
            catalogDao().upsertProducts(snapshot.products.map { it.toProductEntity() })
            userAndDeviceDao().upsertUsers(snapshot.operators.map { it.toUser() })
            val categories = (snapshot.products.map { it.saleCategory } + snapshot.openAmountCategories)
                .filter(String::isNotBlank)
                .distinct()
                .map { CatalogCategoryEntity(snapshot.site.id, it) }
            catalogDao().upsertCategories(categories)
            catalogDao().upsertPolicy(
                snapshot.policies.toEntity(snapshot.site.id).copy(
                    openAmountCategoriesJson = json.encodeToString(
                        snapshot.openAmountCategories.filter(String::isNotBlank).distinct(),
                    ),
                ),
            )
            val appliedAt = now()
            catalogDao().insertBootstrap(BootstrapEntity(snapshot.snapshotId, snapshot.schemaVersion, appliedAt))
            saveSyncState {
                it.copy(
                    changesCursor = snapshot.cursors.changes,
                    bootstrapSnapshotId = snapshot.snapshotId,
                    lastSuccessfulAtEpochMillis = appliedAt,
                    lastError = null,
                    status = "ONLINE",
                )
            }
            syncedEvents.forEach { syncAndPrintDao().markSynced(it.eventId, it.status, it.incidentId, it.message) }
        }
    }

    // Applies catalog/operator/policy/site delta operations atomically and advances the cursor in the same commit.
    // An unknown entity or operation throws and rolls back everything, exactly like Mobile.
    suspend fun applyChanges(changes: ChangesResponse, syncedEvents: List<EventResult> = emptyList()) {
        runner.write {
            val siteId = catalogDao().currentSite()?.id
                ?: throw IllegalStateException("Cannot apply POS changes without a local site")
            changes.operations.forEach { op ->
                when (op.entity.lowercase()) {
                    "product" -> when (op.op.lowercase()) {
                        "deactivate" -> catalogDao().deleteProductById(op.id)
                        "upsert" -> {
                            val product = op.data?.let { json.decodeFromJsonElement(ProductDto.serializer(), it).toProductEntity() }
                                ?: throw IllegalArgumentException("Product upsert has no payload")
                            catalogDao().upsertProducts(listOf(product))
                            catalogDao().upsertCategories(listOf(CatalogCategoryEntity(siteId, product.saleCategory)))
                        }
                        else -> throw IllegalArgumentException("Unsupported product operation: ${op.op}")
                    }
                    "operator", "user" -> when (op.op.lowercase()) {
                        "deactivate" -> userAndDeviceDao().deleteUserById(op.id)
                        "upsert" -> {
                            val operator = op.data?.let { json.decodeFromJsonElement(OperatorDto.serializer(), it).toUser() }
                                ?: throw IllegalArgumentException("Operator upsert has no payload")
                            userAndDeviceDao().upsertUsers(listOf(operator))
                        }
                        else -> throw IllegalArgumentException("Unsupported operator operation: ${op.op}")
                    }
                    "policies", "policy" -> when (op.op.lowercase()) {
                        "upsert" -> {
                            val policy = op.data?.let { json.decodeFromJsonElement(PoliciesDto.serializer(), it) }
                                ?: throw IllegalArgumentException("Policy upsert has no payload")
                            catalogDao().upsertPolicy(policy.toEntity(siteId))
                            catalogDao().upsertCategories(
                                policy.openAmountCategories.filter(String::isNotBlank).distinct()
                                    .map { CatalogCategoryEntity(siteId, it) },
                            )
                        }
                        "deactivate" -> {
                            catalogDao().clearPolicy()
                            catalogDao().clearCategories()
                        }
                        else -> throw IllegalArgumentException("Unsupported policy operation: ${op.op}")
                    }
                    "site" -> when (op.op.lowercase()) {
                        "deactivate" -> catalogDao().deleteSiteById(op.id)
                        "upsert" -> {
                            val site = op.data?.let { json.decodeFromJsonElement(SiteDto.serializer(), it).toSite() }
                                ?: throw IllegalArgumentException("Site upsert has no payload")
                            writeSite(site)
                        }
                        else -> throw IllegalArgumentException("Unsupported site operation: ${op.op}")
                    }
                    else -> throw IllegalArgumentException("Unsupported POS change entity: ${op.entity}")
                }
            }
            // Live site snapshot rides beside the cursor. Older servers omit it.
            changes.site?.let { writeSite(it.toSite()) }
            saveSyncState {
                it.copy(changesCursor = changes.nextCursor, lastSuccessfulAtEpochMillis = now(), lastError = null, status = "ONLINE")
            }
            syncedEvents.forEach { syncAndPrintDao().markSynced(it.eventId, it.status, it.incidentId, it.message) }
        }
    }

    // Name currently waiting for PATCH /devices/me. Null when the server already has it.
    fun pendingDeviceName(): String? = normalizePendingDeviceName(deviceConfig.pendingDeviceName())

    // Sync entry point. True when nothing is pending or the server accepted the name.
    suspend fun pushPendingDeviceName(api: DeviceApi): Boolean {
        val pending = pendingDeviceName() ?: return true
        return try {
            confirmDeviceName(api.renameDevice(RenameDeviceRequest(pending)).deviceName)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    // Puts the unsynced name back after a bootstrap snapshot overwrote the device row.
    suspend fun reapplyPendingDeviceName() {
        val pending = pendingDeviceName() ?: return
        runner.write {
            val device = userAndDeviceDao().currentDevice() ?: return@write
            userAndDeviceDao().upsertDevice(deviceAfterBootstrap(device, device.name, pending))
        }
    }

    internal suspend fun confirmDeviceName(canonical: String) {
        deviceConfig.clearPendingDeviceName()
        runner.write {
            val device = userAndDeviceDao().currentDevice() ?: return@write
            userAndDeviceDao().upsertDevice(deviceAfterConfirmedRename(device, canonical))
        }
    }

    // Writes one site row. A different id clears the previous row; the same id uses REPLACE.
    private suspend fun DesktopPosDatabase.writeSite(site: SiteEntity) {
        if (siteNeedsClear(catalogDao().currentSite()?.id, site.id)) catalogDao().clearSites()
        catalogDao().upsertSite(site)
    }

    private suspend fun DesktopPosDatabase.saveSyncState(change: (SyncStateEntity) -> SyncStateEntity) {
        syncAndPrintDao().upsertSyncState(change(syncAndPrintDao().currentSyncState() ?: SyncStateEntity()))
    }

    private fun PoliciesDto.toEntity(siteId: String) = PosPolicyEntity(
        siteId = siteId,
        allowNegativeStock = true,
        allowOpenProducts = allowOpenProducts,
        defaultNegativeStockLimit = null,
        staleCatalogWarnHours = staleCatalogWarnHours,
        staleCatalogBlockHours = staleCatalogBlockHours,
        openAmountCategoriesJson = json.encodeToString(openAmountCategories.filter(String::isNotBlank).distinct()),
        stockless = stockless,
        highSaleWarningCentavos = highSaleWarningCentavos,
        highChangeWarningCentavos = highChangeWarningCentavos,
    )
}
