package io.github.alexistrejo.pimienta.pos.desktop.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DebInstallerTest {
    @Test
    fun packagedLinuxInstallRunsPkexecAptGet() {
        val deb = Files.createTempFile("pimienta-pos-desktop", ".deb")
        Files.writeString(deb, "deb")
        val commands = mutableListOf<List<String>>()
        val installer =
            DebInstaller(
                runner = { command ->
                    commands += command
                    PrivilegedCommandResult(0, "")
                },
                osName = "Linux",
                packagedAppPath = "/opt/pimienta-pos-desktop/bin/PimientaPOS",
                pkexecAvailable = { true },
            )

        val outcome = installer.startInstall(deb)

        assertEquals(DebInstallOutcome.Installed, outcome)
        assertEquals(
            listOf("pkexec", "env", "DEBIAN_FRONTEND=noninteractive", "apt-get", "install", "-y", deb.toAbsolutePath().toString()),
            commands.single(),
        )
    }

    @Test
    fun unpackagedRunRefusesToInstall() {
        val deb = Files.createTempFile("pimienta-pos-desktop", ".deb")
        Files.writeString(deb, "deb")
        val installer =
            DebInstaller(
                runner = { PrivilegedCommandResult(0, "") },
                osName = "Linux",
                packagedAppPath = null,
                pkexecAvailable = { true },
            )

        val outcome = installer.startInstall(deb)

        assertTrue(outcome is DebInstallOutcome.Failed)
        assertTrue((outcome as DebInstallOutcome.Failed).message.contains("paquete instalado"))
    }

    @Test
    fun missingPkexecShowsTheManualAptCommand() {
        val deb = Files.createTempFile("pimienta-pos-desktop", ".deb")
        Files.writeString(deb, "deb")
        val installer =
            DebInstaller(
                runner = { PrivilegedCommandResult(0, "") },
                osName = "Linux",
                packagedAppPath = "/opt/pimienta-pos-desktop/bin/PimientaPOS",
                pkexecAvailable = { false },
            )

        val outcome = installer.startInstall(deb)

        assertTrue(outcome is DebInstallOutcome.Failed)
        assertTrue((outcome as DebInstallOutcome.Failed).message.contains("sudo apt-get install -y"))
    }
}
