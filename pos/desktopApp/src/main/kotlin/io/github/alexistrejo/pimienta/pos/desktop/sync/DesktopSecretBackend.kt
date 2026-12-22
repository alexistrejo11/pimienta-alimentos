package io.github.alexistrejo.pimienta.pos.desktop.sync

import com.sun.jna.platform.win32.Crypt32Util
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties
import java.util.concurrent.TimeUnit

// Platform secret storage used by the Desktop device token store. Values are never written in clear text.
interface DesktopSecretBackend {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun delete(key: String)
}

// Windows: DPAPI (CryptProtectData, current-user scope) through JNA Crypt32Util.
// Encrypted blobs are kept in a properties file inside the Desktop data directory.
class DpapiSecretBackend(private val file: Path) : DesktopSecretBackend {
    override fun read(key: String): String? {
        val encoded = synchronized(propertiesFileLock) { loadProperties(file).getProperty(key) } ?: return null
        val plain = Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(encoded))
        return String(plain, Charsets.UTF_8)
    }

    override fun write(key: String, value: String) {
        val encrypted = Crypt32Util.cryptProtectData(value.toByteArray(Charsets.UTF_8))
        updateProperties(file) { setProperty(key, Base64.getEncoder().encodeToString(encrypted)) }
    }

    override fun delete(key: String) = updateProperties(file) { remove(key) }
}

// Executes an external command. Injected so the secret-tool contract is testable without a keyring.
interface SecretToolRunner {
    fun run(args: List<String>, stdin: String?): SecretToolResult
}

data class SecretToolResult(val exitCode: Int, val stdout: String, val stderr: String = "")

// Linux: libsecret through the `secret-tool` CLI (package libsecret-tools). The secret travels on stdin only.
class SecretToolBackend(private val runner: SecretToolRunner = ProcessSecretToolRunner()) : DesktopSecretBackend {
    override fun read(key: String): String? {
        val result = runner.run(listOf("lookup") + attributes(key), stdin = null)
        return when {
            result.exitCode == 0 -> result.stdout.trimEnd('\n')
            // `secret-tool lookup` exits 1 silently when no item matches. A locked keyring or a missing
            // D-Bus session also exits 1 but prints to stderr; reporting that as "no token" would make
            // the sync pipeline wipe the session and force a re-enrollment.
            result.exitCode == 1 && result.stderr.isBlank() -> null
            else -> throw IllegalStateException("secret-tool lookup failed with exit ${result.exitCode}: ${result.stderr.trim()}")
        }
    }

    override fun write(key: String, value: String) {
        val result = runner.run(listOf("store", "--label=$LABEL") + attributes(key), stdin = value)
        check(result.exitCode == 0) { "secret-tool store failed with exit ${result.exitCode}: ${result.stderr.trim()}" }
    }

    override fun delete(key: String) {
        val result = runner.run(listOf("clear") + attributes(key), stdin = null)
        check(result.exitCode == 0) { "secret-tool clear failed with exit ${result.exitCode}: ${result.stderr.trim()}" }
    }

    private fun attributes(key: String): List<String> = listOf("service", SERVICE, "key", key)

    companion object {
        const val SERVICE = "pimienta-pos-desktop"
        private const val LABEL = "Pimienta POS Desktop"
    }
}

class ProcessSecretToolRunner(
    private val timeoutSeconds: Long = 15,
    private val command: List<String> = listOf("secret-tool"),
) : SecretToolRunner {
    override fun run(args: List<String>, stdin: String?): SecretToolResult {
        val process = try {
            ProcessBuilder(command + args).start()
        } catch (error: IOException) {
            throw IllegalStateException("secret-tool is not available; install libsecret-tools", error)
        }
        process.outputStream.use { output -> if (stdin != null) output.write(stdin.toByteArray(Charsets.UTF_8)) }
        // Waits before reading: reading first would block past the timeout on a keyring unlock prompt.
        // Output is a single token or a one-line error, far below the pipe buffer, so the child never stalls.
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw IllegalStateException("secret-tool timed out")
        }
        val stdout = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val stderr = process.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return SecretToolResult(process.exitValue(), stdout, stderr)
    }
}

object DesktopSecretBackends {
    // Picks the platform backend. Only Windows and Linux are supported by the Desktop POS.
    fun forCurrentOs(dataDir: Path, osName: String = System.getProperty("os.name")): DesktopSecretBackend =
        when {
            osName.startsWith("Windows", ignoreCase = true) -> DpapiSecretBackend(dataDir.resolve(SECRET_FILE_NAME))
            osName.startsWith("Linux", ignoreCase = true) -> SecretToolBackend()
            else -> throw UnsupportedOperationException("Desktop device tokens are not supported on $osName")
        }

    const val SECRET_FILE_NAME = "device-secrets.properties"
}

// Serializes read-modify-write cycles on the Desktop properties files (sync and UI may run at once).
internal val propertiesFileLock = Any()

internal fun updateProperties(file: Path, change: Properties.() -> Unit) = synchronized(propertiesFileLock) {
    val properties = loadProperties(file)
    properties.change()
    storeProperties(file, properties)
}

internal fun loadProperties(file: Path): Properties {
    val properties = Properties()
    if (Files.exists(file)) Files.newInputStream(file).use { properties.load(it) }
    return properties
}

// Writes through a temporary file so a crash never leaves a half-written properties file behind.
internal fun storeProperties(file: Path, properties: Properties) {
    Files.createDirectories(file.parent)
    val temporary = file.resolveSibling("${file.fileName}.tmp")
    Files.newOutputStream(temporary).use { properties.store(it, null) }
    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
