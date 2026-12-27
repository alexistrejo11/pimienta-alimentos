package io.github.alexistrejo.pimienta.pos.desktop.update

import java.nio.file.Files
import java.nio.file.Path

/** Result of a privileged host command used to install a downloaded .deb. */
data class PrivilegedCommandResult(
    val exitCode: Int,
    val output: String,
)

fun interface PrivilegedCommandRunner {
    fun run(command: List<String>): PrivilegedCommandResult
}

/** Runs the host command and captures combined stdout/stderr. */
class ProcessPrivilegedCommandRunner : PrivilegedCommandRunner {
    override fun run(command: List<String>): PrivilegedCommandResult {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        return PrivilegedCommandResult(process.waitFor(), output)
    }
}

/**
 * Installs a downloaded .deb on a packaged Linux register.
 * pkexec asks for the local admin password; apt then upgrades the package in place.
 */
class DebInstaller(
    private val runner: PrivilegedCommandRunner = ProcessPrivilegedCommandRunner(),
    private val osName: String = System.getProperty("os.name").orEmpty(),
    private val packagedAppPath: String? = System.getProperty("jpackage.app-path"),
    private val pkexecAvailable: () -> Boolean = { commandExists("pkexec") },
) {
    fun canInstallPackagedLinux(): Boolean =
        osName.lowercase().contains("linux") && !packagedAppPath.isNullOrBlank()

    fun startInstall(debFile: Path): DebInstallOutcome {
        if (!osName.lowercase().contains("linux")) {
            return DebInstallOutcome.Failed(
                "Las actualizaciones de este instalador son para Linux. En Windows usa el instalador MSI.",
            )
        }
        if (!canInstallPackagedLinux()) {
            return DebInstallOutcome.Failed(
                "Esta ejecución no es el paquete instalado. En la caja usa Manager → Estado para actualizar.",
            )
        }
        if (!Files.isRegularFile(debFile)) {
            return DebInstallOutcome.Failed("No se encontró el paquete descargado.")
        }
        val absoluteDeb = debFile.toAbsolutePath().toString()
        if (!pkexecAvailable()) {
            return DebInstallOutcome.Failed(
                "No está pkexec en esta caja. Cierra Pimienta POS y ejecuta: sudo apt-get install -y $absoluteDeb",
            )
        }
        return try {
            val result =
                runner.run(
                    listOf(
                        "pkexec",
                        "env",
                        "DEBIAN_FRONTEND=noninteractive",
                        "apt-get",
                        "install",
                        "-y",
                        absoluteDeb,
                    ),
                )
            if (result.exitCode == 0) {
                DebInstallOutcome.Installed
            } else {
                val detail = result.output.trim().lineSequence().lastOrNull().orEmpty()
                DebInstallOutcome.Failed(
                    if (detail.isBlank()) {
                        "No se pudo instalar la actualización (código ${result.exitCode})."
                    } else {
                        "No se pudo instalar la actualización: $detail"
                    },
                )
            }
        } catch (e: Exception) {
            DebInstallOutcome.Failed(
                e.message?.takeIf { it.isNotBlank() } ?: "No se pudo abrir el instalador del sistema.",
            )
        }
    }

    companion object {
        fun commandExists(name: String): Boolean {
            val path = System.getenv("PATH").orEmpty()
            return path.split(':').any { dir ->
                dir.isNotBlank() && Files.isExecutable(Path.of(dir, name))
            }
        }
    }
}
