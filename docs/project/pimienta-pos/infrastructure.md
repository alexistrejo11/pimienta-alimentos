## Build and Runtime

The POS has two clients. Android is a native application module (API 37, min API 26). Desktop is a Compose Desktop JVM app packaged with a bundled runtime for Linux (`Deb`) and Windows (`Msi`/`Exe`). Both use a production HTTPS endpoint. Debug builds additionally permit the Android emulator host and localhost for local development.

## Delivery Flow

```mermaid
flowchart LR
  Commit[Push to main] --> Paths{Changed paths}
  Paths -->|Android or shared| AndroidTest[Android unit tests]
  Paths -->|Desktop shared or packaged assets| DesktopTest[Desktop unit tests]
  AndroidTest --> Sign[Build signed release APK]
  Sign --> S3Android[Publish APK plus current.json]
  S3Android --> API[GET /pos/releases/android/latest]
  API --> Web[Web download CTA]
  DesktopTest --> Deb[Build Linux deb plus install.sh]
  Deb --> Zip[Pack first-install zip]
  Zip --> S3Desktop[Publish desktop/linux artifacts]
  S3Desktop --> APIDesktop[GET /pos/releases/desktop/linux/latest]
  S3Desktop --> APIInstaller[GET /pos/releases/desktop/linux/installer]
  APIDesktop --> Register[Linux register Manager Estado]
  APIInstaller --> Home[Web home installer CTA]
```

Pull requests that touch Android, Desktop, or shared POS code run the matching JVM unit tests. A successful push to `main` publishes only the client whose paths changed. Shared modules (`:pos-domain`, `:pos-hardware-api`, `:pos-sync-protocol`) and shared Gradle files trigger both workflows.

### Android

A successful Android publish decodes the release keystore from GitHub secrets, builds a signed APK, and publishes:

| S3 key | Role |
|--------|------|
| `mobile/releases/pos/android/{versionCode}/pimienta-pos-{versionName}.apk` | Immutable release binary |
| `mobile/releases/pos/android/latest.apk` | Overwritten alias for ops convenience |
| `mobile/releases/pos/android/current.json` | Pointer (`s3Key` = versioned object) + `versionName`, `versionCode`, `uploadedAt` |

`versionName` / `versionCode` live in `pos/app/build.gradle.kts`. Bump `versionCode` before merge; CI fails if that versioned key already exists. The backend does not hardcode the APK version — it serves whatever `current.json` says via `GET /api/v1/pos/releases/android/latest`.

### Desktop Linux

A successful Desktop Linux publish builds a `.deb` with an embedded JVM and publishes:

| S3 key | Role |
|--------|------|
| `desktop/linux/{versionCode}/pimienta-pos-desktop-{versionName}-amd64.deb` | Immutable release binary |
| `desktop/linux/{versionCode}/install.sh` | Immutable installer script for that release |
| `desktop/linux/{versionCode}/pimienta-pos-desktop-{versionName}-linux-amd64.zip` | Immutable first-install zip (`.deb` + `install.sh` + `README.md`) |
| `desktop/linux/latest.deb` | Overwritten alias for ops convenience |
| `desktop/linux/install.sh` | Overwritten installer alias |
| `desktop/linux/latest.zip` | Overwritten first-install zip alias |
| `desktop/linux/current.json` | Pointer (`s3Key` = versioned `.deb`, `installerS3Key` = versioned zip) + `versionName`, `versionCode`, `uploadedAt` |

`desktopVersionName` / `desktopVersionCode` live in `pos/desktopApp/build.gradle.kts` and are independent from Android. Bump `desktopVersionCode` before merge; CI fails if that versioned key already exists. The backend serves the `.deb` via `GET /api/v1/pos/releases/desktop/linux/latest` and the first-install zip via `GET /api/v1/pos/releases/desktop/linux/installer`. The public home page downloads that zip. After unzipping, first install is `sudo bash install.sh`. After that, Manager → Estado checks the published `desktopVersionCode`, downloads the `.deb`, and installs it with `pkexec apt-get`.

The Linux package is built on Ubuntu 24.04 so its Depends match that generation of Mint/Ubuntu. GitHub Actions IAM for the shared bucket must allow `s3:PutObject`, `s3:GetObject`, and `s3:HeadObject` on `desktop/linux/*` in addition to the Android prefix.

## Local Development

```sh
cd pos
./gradlew :app:assembleDebug
./gradlew :app:test
./gradlew :desktopApp:run
./gradlew :desktopApp:packageDeb
```

Android release signing is enabled only when `POS_STORE_FILE`, `POS_STORE_PASSWORD`, `POS_KEY_ALIAS`, and `POS_KEY_PASSWORD` are supplied. The apps require Internet for production synchronization.
