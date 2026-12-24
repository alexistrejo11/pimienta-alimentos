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

- **Android (`:app`):** Version `1.0.4` (`versionCode` 5). Signed release APKs
  are published to S3 by GitHub Actions after merges to `main`.
- **Desktop (`:desktopApp`):** Version `1.0.0`. Feature- and UI-complete port
  of Mobile; pending manual QA and real-hardware validation (Linux/Windows,
  POS-5890A, DPAPI/libsecret).

## Features

- Offline-first cafeteria sales (cash, external card, courtesy, open amount,
  pending catalog items, manager PIN discounts)
- Shift opening, blind cash count, Z-close, cash withdrawals, cash sale
  cancellation, waste/restock, and ticket reprint
- Isolated training mode (`SANDBOX`) with one-click reset and demo catalog
- Device enrollment, token refresh, background outbox sync, and cursor recovery
- ESC/POS thermal printing (POS-5890A) and cash drawer kick
- Android: manual in-app APK update from Manager → Estado
- Desktop: single-instance lock, orderly shutdown, and native installers (`Deb`,
  `Msi`, `Exe`)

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
./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon

# Desktop gate
./gradlew :desktop-data:test :desktopApp:test :pos-sync-protocol:jvmTest --no-daemon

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
merging a POS change that should ship to devices. CI refuses to overwrite an
already-published `versionCode` object in S3.

On a successful push to `main`, the POS workflow:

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

## Documentation

POS product, architecture, workflow, integration, and implementation
navigation is organized under [docs/](docs/README.md). Desktop architecture,
roadmap, and handoff docs live in the repo root (`DESKTOP_*.md`).

## License

Apache License 2.0.
