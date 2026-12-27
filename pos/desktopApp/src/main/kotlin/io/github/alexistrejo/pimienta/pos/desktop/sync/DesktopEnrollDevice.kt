package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceConfigStore
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSequenceClock
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.EnrollRequest
import io.github.alexistrejo.pimienta.pos.data.sync.EnrollResponse
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import kotlinx.serialization.encodeToString
import java.util.UUID

// Enrolls this Desktop as a POS device and imports its catalog, mirroring Mobile ProvisioningRepository.enroll.
// Sync always uses the production database, never the training one (Mobile has no training sync).
class DesktopEnrollDevice(
    private val provider: DesktopDatabaseProvider,
    private val session: DeviceSession,
    private val deviceConfig: DeviceConfigStore,
    private val catalogSync: DesktopCatalogSync,
    private val appVersionName: String,
    private val isDebug: Boolean,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val json = DeviceApiFactory.json()

    suspend fun enroll(baseUrl: String, code: String, name: String): EnrollResponse {
        // Rejects cleartext URLs before any network call or local write.
        requireAcceptableApiUrl(baseUrl)
        val publicId = deviceConfig.publicId() ?: newId().also { deviceConfig.savePublicId(it) }
        val result = session.unauthenticatedApi(baseUrl).enroll(EnrollRequest(code, publicId, name, appVersionName))
        session.saveTokens(result.accessToken, result.refreshToken)
        val runner = provider.transactionRunner(RuntimeMode.PRODUCTION)
        runner.write {
            // Same device keeps its causal clock: never restart at 1 after revoke/re-enroll.
            val nextSequence = DeviceSequenceClock.next(
                localNext = userAndDeviceDao().currentDevice()?.nextEventSequence,
                serverLast = result.lastDeviceSequence,
            )
            catalogDao().clearSites()
            catalogDao().upsertSite(SiteEntity(result.site.id, result.site.name, result.site.address, result.site.currency))
            userAndDeviceDao().upsertDevice(
                DeviceEntity(
                    id = result.deviceId,
                    name = name,
                    visibleCode = result.visibleCode,
                    nextEventSequence = nextSequence,
                    siteId = result.site.id,
                    status = result.status,
                    minAppVersion = result.minAppVersion,
                    schemaVersionsJson = json.encodeToString(result.eventSchemaVersions),
                ),
            )
            val current = syncAndPrintDao().currentSyncState() ?: SyncStateEntity()
            syncAndPrintDao().upsertSyncState(current.copy(baseUrl = baseUrl, status = "ENROLLED", lastError = null))
        }
        deviceConfig.clearPendingDeviceName()
        // Catalog import can fail independently; tokens and device are already persisted for the sync retry.
        try {
            catalogSync.applyBootstrap(session.authenticatedApi(baseUrl).bootstrap())
        } catch (e: Exception) {
            runner.write {
                val current = syncAndPrintDao().currentSyncState() ?: SyncStateEntity()
                syncAndPrintDao().upsertSyncState(current.copy(baseUrl = baseUrl, status = "RETRYING", lastError = e.message))
            }
            throw e
        }
        return result
    }

    // Same rule as Mobile ProvisioningRepository: HTTPS in release, cleartext only for local debug hosts.
    private fun requireAcceptableApiUrl(url: String) {
        require(url.startsWith("https://") || (isDebug && (url.startsWith("http://10.0.2.2") || url.startsWith("http://localhost")))) {
            "La URL debe usar HTTPS en release"
        }
    }
}
