package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import kotlinx.coroutines.runBlocking
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64

class DesktopAuthenticateUserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // SHA-256 training hash for PIN "1234" (only accepted in SANDBOX, same as Mobile).
    private val sandboxPin1234Hash = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"
    private val argonPin2580Hash = encodeSpringStyleArgon2id("2580")

    // One provider with both databases seeded: training users only in SANDBOX, production users only in PRODUCTION.
    private suspend fun seededProvider(current: RuntimeMode = RuntimeMode.SANDBOX): DesktopDatabaseProvider {
        val provider = DesktopDatabaseProvider(FixedRuntimeModeStore(current), dataDir = tempFolder.newFolder().toPath())
        provider.transactionRunner(RuntimeMode.SANDBOX).write {
            userAndDeviceDao().upsertUsers(
                listOf(
                    LocalUserEntity("t-1", "Gerente capacitación", "MANAGER", sandboxPin1234Hash, active = true),
                    LocalUserEntity("t-off", "Inactivo", "MANAGER", sandboxPin1234Hash, active = false),
                    LocalUserEntity("t-argon", "Cajero capacitación", "CASHIER", argonPin2580Hash, active = true),
                ),
            )
        }
        provider.transactionRunner(RuntimeMode.PRODUCTION).write {
            userAndDeviceDao().upsertUsers(
                listOf(
                    LocalUserEntity("p-1", "Gerente", "MANAGER", argonPin2580Hash, active = true),
                    LocalUserEntity("p-off", "Inactivo", "MANAGER", argonPin2580Hash, active = false),
                    LocalUserEntity("p-sha", "Gerente con hash de capacitación", "MANAGER", sandboxPin1234Hash, active = true),
                ),
            )
        }
        return provider
    }

    @Test
    fun sandboxAcceptsTrainingPinOnTrainingDatabase() = runBlocking {
        val provider = seededProvider()
        try {
            val sandboxAuth = DesktopAuthenticateUser(provider, RuntimeMode.SANDBOX)
            assertTrue(sandboxAuth("t-1", "1234"))
            assertFalse(sandboxAuth("t-1", "9999"))
            assertFalse(sandboxAuth("t-off", "1234"))
            assertFalse(sandboxAuth("missing", "1234"))
            // Without an explicit mode the use case resolves the provider's current mode, like Mobile's store.
            assertTrue(DesktopAuthenticateUser(provider)("t-1", "1234"))
        } finally {
            provider.close()
        }
    }

    @Test
    fun productionRejectsTrainingShortcutOnProductionDatabase() = runBlocking {
        val provider = seededProvider(current = RuntimeMode.PRODUCTION)
        try {
            val productionAuth = DesktopAuthenticateUser(provider, RuntimeMode.PRODUCTION)
            assertFalse(productionAuth("p-sha", "1234"))
            assertFalse(DesktopAuthenticateUser(provider)("p-sha", "1234"))
        } finally {
            provider.close()
        }
    }

    @Test
    fun sandboxNeverReadsProductionUsersAndProductionNeverReadsTrainingUsers() = runBlocking {
        val provider = seededProvider()
        try {
            val sandboxAuth = DesktopAuthenticateUser(provider, RuntimeMode.SANDBOX)
            val productionAuth = DesktopAuthenticateUser(provider, RuntimeMode.PRODUCTION)
            assertFalse(sandboxAuth("p-1", "2580"))
            assertFalse(sandboxAuth("p-sha", "1234"))
            assertFalse(productionAuth("t-1", "1234"))
            assertFalse(productionAuth("t-argon", "2580"))
        } finally {
            provider.close()
        }
    }

    @Test
    fun argon2UsersVerifyNormallyInBothModes() = runBlocking {
        val provider = seededProvider()
        try {
            val productionAuth = DesktopAuthenticateUser(provider, RuntimeMode.PRODUCTION)
            assertTrue(productionAuth("p-1", "2580"))
            assertFalse(productionAuth("p-1", "0000"))
            assertFalse(productionAuth("p-1", "1234"))
            assertFalse(productionAuth("p-off", "2580"))

            val sandboxAuth = DesktopAuthenticateUser(provider, RuntimeMode.SANDBOX)
            assertTrue(sandboxAuth("t-argon", "2580"))
            assertFalse(sandboxAuth("t-argon", "0000"))
            assertFalse(sandboxAuth("t-argon", "1234"))
        } finally {
            provider.close()
        }
    }

    // Mirrors Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8() + Argon2EncodingUtils.encode (as in PinVerifierTest).
    private fun encodeSpringStyleArgon2id(pin: String): String {
        val salt = ByteArray(16) { it.toByte() }
        val hash = ByteArray(32)
        val params =
            Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withParallelism(1)
                .withMemoryAsKB(1 shl 14)
                .withIterations(2)
                .build()
        Argon2BytesGenerator().apply {
            init(params)
            generateBytes(pin.toCharArray(), hash)
        }
        val b64 = Base64.getEncoder().withoutPadding()
        return "\$argon2id\$v=${params.version}\$m=${params.memory},t=${params.iterations},p=${params.lanes}\$" +
            "${b64.encodeToString(salt)}\$${b64.encodeToString(hash)}"
    }
}
