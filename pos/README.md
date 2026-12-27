# Pimienta POS

Offline-first point of sale for Pimienta Alimentos school cafeterias, with two
clients sharing domain rules, hardware contracts, and sync protocol:

- **POS Mobile (`:app`)** — native Android (Jetpack Compose + Room Android v21),
  running in production on cafeteria tablets.
- **POS Desktop (`:desktopApp`)** — Windows and Linux (Compose Multiplatform
  Desktop + Room JVM v1), functional and UI port of Mobile.

## Modules

| Module | Targets | Responsibility |
|---|---|---|
| `:app` | Android | Production Android POS (UI, holders, Room v21, WorkManager, USB/BT, APK updater) |
| `:desktopApp` | JVM Desktop | Windows/Linux POS (Compose Desktop UI, holders, use cases, sync/print schedulers, DPAPI/libsecret, spooler/serial printing, single-instance lock, orderly shutdown) |
| `:desktop-data` | JVM | Desktop Room JVM 2.7.2 + `sqlite-bundled` persistence (schema v1, `DesktopTransactionRunner`, `DesktopWriteGate`) |
| `:pos-domain` | KMP (Android + JVM) | Pure domain models, `Money`, calculators, business rules, policies, ports |
| `:pos-hardware-api` | KMP (Android + JVM) | Hardware contracts (`BarcodeScanner`, `TicketPrinter`, `CashDrawer`), `EscPosEncoder`, printer profiles |
| `:pos-sync-protocol` | KMP (Android + JVM) | `DeviceApi` (Retrofit/OkHttp), `DeviceSession`, `PinVerifier`, `DeviceSequenceClock`, `ProductEdit`, error/session policies |

## Status

- **Android (`:app`):** Version `1.2.2` (`versionCode` 17). Signed release APKs
  are published to S3 by GitHub Actions after merges to `main`.
- **Desktop (`:desktopApp`):** Version `1.0.0` (`desktopVersionCode` 1). Feature-
  and UI-complete port of Mobile; Linux `.deb` packages publish to S3 after
  merges to `main`. Pending manual QA and real-hardware validation
  (Linux/Windows, POS-5890A, DPAPI/libsecret).

## Features

- Offline-first cafeteria sales (cash, external card, courtesy, open amount,
  pending catalog items, manager PIN discounts)
- Shift opening, blind cash count, Z-close, cash withdrawals, cash sale
  cancellation, waste/restock, and ticket reprint
- Isolated training mode (`SANDBOX`) with one-click reset and demo catalog
- Device enrollment, token refresh, background outbox sync, and cursor recovery
- ESC/POS thermal printing (POS-5890A) and cash drawer kick
- Android: manual in-app APK update from Manager → Estado
- Desktop: single-instance lock, orderly shutdown, native installers (`Deb`,
  `Msi`, `Exe`), and Linux in-app `.deb` update from Manager → Estado

## Requirements

- **JDK 17+** (JDK 17 for CI-compatible builds; Desktop bytecode targets Java 17)
- **Android SDK** (API 37, minSdk 26) for `:app` builds and tests
- On Linux, Android Studio is optional — device testing uses CLI SDK tools,
  Waydroid, and nested Weston. See
  [docs/technical/android/entorno-desarrollo.md](docs/technical/android/entorno-desarrollo.md).

---

## Gradle Commands (`./gradlew`)

Run all commands from `pos/`. Add `--no-daemon` in CI or constrained terminals.

### Verification Gates

```bash
# Mobile gate (must pass without regressions after any change)
./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :pos-sync-protocol:jvmTest :app:test --no-daemon

# Desktop gate
./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :pos-sync-protocol:jvmTest :desktop-data:test :desktopApp:test --no-daemon

# All JVM unit tests across every module
./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :pos-sync-protocol:jvmTest :desktop-data:test :desktopApp:test :app:test --no-daemon
```

On low-RAM machines, append:

```bash
--max-workers=1 -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=768m" -Pkotlin.compiler.execution.strategy=in-process
```

### Shared Modules (`:pos-domain`, `:pos-hardware-api`, `:pos-sync-protocol`)

```bash
./gradlew :pos-domain:jvmTest
./gradlew :pos-hardware-api:jvmTest
./gradlew :pos-sync-protocol:jvmTest
```

### POS Mobile (`:app` — Android)

```bash
# Build APKs
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease

# Unit tests (JVM)
./gradlew :app:test
./gradlew :app:testDebugUnitTest

# Instrumented tests (requires Waydroid or physical tablet via ADB)
./gradlew :app:connectedDebugAndroidTest

# Android Lint
./gradlew :app:lint
```

The release build requires the signing environment variables used by CI:
`POS_STORE_FILE`, `POS_STORE_PASSWORD`, `POS_KEY_ALIAS`, and
`POS_KEY_PASSWORD`.

### POS Desktop (`:desktopApp` & `:desktop-data` — Windows / Linux)

```bash
# Run Desktop app in developer mode (debug defaults: training mode, theme toggle)
./gradlew :desktopApp:run

# Run Desktop app with an isolated data directory (Linux)
XDG_DATA_HOME=/tmp/pimienta-pos-dev ./gradlew :desktopApp:run

# Unit tests (JVM)
./gradlew :desktop-data:test
./gradlew :desktopApp:test

# Compile check without running tests
./gradlew :desktopApp:compileKotlin

# Build portable runnable image (output: desktopApp/build/compose/binaries/main/app/)
./gradlew :desktopApp:createDistributable

# Build native installer for the current OS
./gradlew :desktopApp:packageDistributionForCurrentOS

# OS-specific installer tasks (jpackage only builds formats for the host OS)
./gradlew :desktopApp:packageDeb   # Linux
./gradlew :desktopApp:packageMsi   # Windows
./gradlew :desktopApp:packageExe   # Windows

# After packageDeb, declare libsecret-tools, CUPS and gnome-keyring on the .deb
desktopApp/packaging/linux/add-deb-depends.sh desktopApp/build/compose/binaries/main/deb/*.deb

# Install on Debian/Ubuntu/Mint (amd64). The .deb already bundles a JVM.
sudo bash desktopApp/packaging/linux/install.sh desktopApp/build/compose/binaries/main/deb/*.deb
```

---

## Daily Waydroid Flow (Linux Mint, Mobile)

From `pos/`:

```bash
make init
make play
make run
make stop
make logs
make reverse PORT=8080
make status
```

`make init` starts nested Weston, the Waydroid session, ADB, and the full UI
from a normal Mint/X11 terminal, then stays attached to that terminal.
`make play` reuses that device when it is healthy, rebuilds the debug APK,
installs it, relaunches `io.github.alexistrejo.pimienta.pos`, and stays
attached. Ctrl+C shuts Weston and the session down. `make stop` does the same
from another terminal. The workflow does not change Waydroid resolution. If
AAPT2 or the configuration cache fails, run `make repair-build`. `make help`
lists every target.

## Release Delivery (Android)

Version source of truth is `app/build.gradle.kts` (`versionName` + `versionCode`).
Bump **`versionCode`** (required) and adjust **`versionName`** (semver) before
merging an Android or shared-module change that should ship to tablets. CI
refuses to overwrite an already-published `versionCode` object in S3.

On a successful push to `main` that touches Android, shared modules, or shared
Gradle files, the Android workflow:

1. Runs JVM unit tests and builds the signed release APK.
2. Uploads an immutable object:
   `mobile/releases/pos/android/{versionCode}/pimienta-pos-{versionName}.apk`
3. Overwrites the alias `mobile/releases/pos/android/latest.apk`.
4. Writes `mobile/releases/pos/android/current.json` with
   `versionName`, `versionCode`, `s3Key` (the versioned key), and `uploadedAt`.

The public API `GET /api/v1/pos/releases/android/latest` reads `current.json`
and returns a time-limited pre-signed download URL for that `s3Key`. The web
home CTA and in-app updates use this endpoint — do not hardcode Spring Boot or
web versions to match the APK; the match is
**Gradle → APK BuildConfig + current.json → API**.

The installed app shows the build version on the mode banner and in
Manager → Estado.

Desktop-only changes do not run this workflow.

## Release Delivery (Desktop Linux)

Version source of truth is `desktopApp/build.gradle.kts`
(`desktopVersionName` + `desktopVersionCode`). These numbers are independent
from Android. Bump **`desktopVersionCode`** (required) and adjust
**`desktopVersionName`** before merging a Desktop, shared-module, or packaged
Mobile-asset change that should ship to Linux registers. CI refuses to
overwrite an already-published `desktopVersionCode` object in S3.

On a successful push to `main` that touches Desktop, shared modules, shared
Gradle files, or the Mobile assets Desktop packages (training bootstrap,
fonts, logo), the Desktop Linux workflow:

1. Runs Desktop JVM unit tests and builds the `.deb` (bundled JVM).
2. Uploads immutable objects:
   `desktop/linux/{versionCode}/pimienta-pos-desktop-{versionName}-amd64.deb`,
   `desktop/linux/{versionCode}/install.sh`, and
   `desktop/linux/{versionCode}/pimienta-pos-desktop-{versionName}-linux-amd64.zip`
   (zip contains the `.deb`, `install.sh`, and `README.md`).
3. Overwrites the aliases `desktop/linux/latest.deb`,
   `desktop/linux/install.sh`, and `desktop/linux/latest.zip`.
4. Writes `desktop/linux/current.json` with `versionName`, `versionCode`,
   `s3Key` (the versioned `.deb`), `installerS3Key` (the versioned zip), and
   `uploadedAt`.

The public API `GET /api/v1/pos/releases/desktop/linux/latest` reads
`current.json` and returns a time-limited pre-signed download URL for that
`s3Key`. In-app Linux updates use this endpoint — do not hardcode API versions
to match the `.deb`; the match is
**Gradle → DesktopBuildInfo + current.json → API**.

First install uses `GET /api/v1/pos/releases/desktop/linux/installer`, which
returns a pre-signed URL for `installerS3Key`. The public home page downloads
that zip.

A shared-module change that should reach both clients needs both version
bumps. Android-only changes do not run this workflow.

First install on a register: download the zip from the home page, unzip it,
then:

```bash
chmod +x install.sh
sudo bash install.sh
```

The script installs `libsecret-tools`, CUPS, and the session keyring, then the
`.deb`. The caja does not install a system JDK. After that, Manager → Estado
can buscar actualización and install the newer package. Close and reopen
Pimienta POS after the install finishes.

## Documentation

POS product, architecture, workflow, integration, and implementation
navigation is organized under [docs/](docs/README.md). Desktop architecture
lives in [docs/architecture/06-cliente-desktop.md](docs/architecture/06-cliente-desktop.md).
Hardware inventory, including the production Desktop caja, lives in
[docs/technical/hardware/hardware-validation.md](docs/technical/hardware/hardware-validation.md).

## License

Apache License 2.0.
