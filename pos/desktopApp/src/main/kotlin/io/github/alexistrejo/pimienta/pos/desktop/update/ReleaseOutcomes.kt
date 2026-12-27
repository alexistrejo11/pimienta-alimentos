package io.github.alexistrejo.pimienta.pos.desktop.update

/** Result of comparing the installed Desktop package to the published release. */
sealed class ReleaseCheckOutcome {
    data class UpToDate(val remote: PosDesktopReleaseDto) : ReleaseCheckOutcome()

    data class UpdateAvailable(val remote: PosDesktopReleaseDto) : ReleaseCheckOutcome()

    data class Failed(val message: String) : ReleaseCheckOutcome()
}

/** Result of downloading and installing the Linux .deb. */
sealed class DebInstallOutcome {
    data object Installed : DebInstallOutcome()

    data class Failed(val message: String) : DebInstallOutcome()
}
