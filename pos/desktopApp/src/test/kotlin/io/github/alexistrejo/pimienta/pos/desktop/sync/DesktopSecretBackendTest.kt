package io.github.alexistrejo.pimienta.pos.desktop.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class SecretToolBackendTest {
    // Simulates secret-tool's contract: attributes are the trailing key/value pairs, secrets come from stdin.
    private class FakeSecretTool : SecretToolRunner {
        val calls = mutableListOf<Pair<List<String>, String?>>()
        val items = mutableMapOf<String, String>()
        var storeExitCode = 0
        // Simulates a locked keyring or missing D-Bus session: exit 1 with a message on stderr.
        var keyringError: String? = null

        override fun run(args: List<String>, stdin: String?): SecretToolResult {
            calls += args to stdin
            keyringError?.let { return SecretToolResult(1, "", "secret-tool: $it\n") }
            val key = args.last()
            return when (args.first()) {
                "lookup" -> items[key]?.let { SecretToolResult(0, it) } ?: SecretToolResult(1, "")
                "store" -> if (storeExitCode == 0) {
                    items[key] = requireNotNull(stdin)
                    SecretToolResult(0, "")
                } else {
                    SecretToolResult(storeExitCode, "")
                }
                "clear" -> {
                    items.remove(key)
                    SecretToolResult(0, "")
                }
                else -> error("unexpected secret-tool verb ${args.first()}")
            }
        }
    }

    @Test
    fun writesSecretOnStdinAndNeverInArguments() {
        val tool = FakeSecretTool()
        SecretToolBackend(tool).write("device.access", "tok-secret-value")

        val (args, stdin) = tool.calls.single()
        assertEquals("tok-secret-value", stdin)
        assertFalse(args.any { it.contains("tok-secret-value") })
        assertEquals(listOf("store", "--label=Pimienta POS Desktop", "service", SecretToolBackend.SERVICE, "key", "device.access"), args)
    }

    @Test
    fun readsStoredValueAndReturnsNullWhenNoItemMatches() {
        val tool = FakeSecretTool()
        val backend = SecretToolBackend(tool)
        assertNull(backend.read("device.refresh"))

        backend.write("device.refresh", "ref-1")
        assertEquals("ref-1", backend.read("device.refresh"))
    }

    @Test
    fun deleteRemovesTheItem() {
        val tool = FakeSecretTool()
        val backend = SecretToolBackend(tool)
        backend.write("device.access", "acc-1")
        backend.delete("device.access")

        assertNull(backend.read("device.access"))
    }

    @Test
    fun keyringErrorOnLookupThrowsInsteadOfReportingMissingToken() {
        val tool = FakeSecretTool()
        val backend = SecretToolBackend(tool)
        backend.write("device.tokens", "secret")
        tool.keyringError = "Cannot autolaunch D-Bus without X11 \$DISPLAY"

        try {
            backend.read("device.tokens")
            fail("a keyring failure must not look like an empty keyring")
        } catch (error: IllegalStateException) {
            assertTrue(error.message!!.contains("D-Bus"))
        }
    }

    @Test
    fun storeFailureReportsExitCodeWithoutExposingTheSecret() {
        val tool = FakeSecretTool().apply { storeExitCode = 3 }
        try {
            SecretToolBackend(tool).write("device.access", "tok-secret-value")
            fail("expected store failure")
        } catch (error: IllegalStateException) {
            assertTrue(error.message!!.contains("exit 3"))
            assertFalse(error.message!!.contains("tok-secret-value"))
        }
    }
}

// Exercises the real process plumbing with POSIX stand-ins for secret-tool (Linux CI and dev machines).
class ProcessSecretToolRunnerTest {
    private fun assumePosix() = assumeTrue("needs /bin/sh", Files.isExecutable(Path.of("/bin/sh")))

    @Test
    fun hungProcessTimesOutInsteadOfBlocking() {
        assumePosix()
        val runner = ProcessSecretToolRunner(timeoutSeconds = 1, command = listOf("/bin/sh", "-c", "sleep 10"))
        val started = System.nanoTime()
        try {
            runner.run(emptyList(), stdin = null)
            fail("expected timeout")
        } catch (error: IllegalStateException) {
            assertEquals("secret-tool timed out", error.message)
        }
        assertTrue(System.nanoTime() - started < 5_000_000_000L)
    }

    @Test
    fun passesStdinAndCapturesStdoutAndStderr() {
        assumePosix()
        val runner = ProcessSecretToolRunner(command = listOf("/bin/sh", "-c", "cat; echo locked >&2; exit 1", "sh"))
        val result = runner.run(listOf("lookup"), stdin = "tok")

        assertEquals(1, result.exitCode)
        assertEquals("tok", result.stdout)
        assertEquals("locked\n", result.stderr)
    }
}

class DpapiSecretBackendTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun roundTripsSecretAndKeepsOnlyCiphertextOnDisk() {
        assumeTrue("DPAPI exists only on Windows", System.getProperty("os.name").startsWith("Windows"))
        val file = folder.root.toPath().resolve(DesktopSecretBackends.SECRET_FILE_NAME)
        val backend = DpapiSecretBackend(file)

        backend.write("device.access", "tok-secret-value")

        assertEquals("tok-secret-value", DpapiSecretBackend(file).read("device.access"))
        assertFalse(Files.readString(file).contains("tok-secret-value"))
        backend.delete("device.access")
        assertNull(backend.read("device.access"))
    }
}
