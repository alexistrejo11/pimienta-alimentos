# Mobile POS (Android)

Production **Kotlin + Jetpack Compose** point-of-sale for school cafeterias. Tablets use it to open shifts, sell, and charge. Gradle modules, package `io.github.alexistrejo.pimienta.pos`:

- `:app` — Android app (production).
- `:pos-domain`, `:pos-hardware-api`, `:pos-sync-protocol` — KMP Android + JVM, shared by both apps (rules, ESC/POS, Device API client, `DeviceSession`, `PinVerifier`).
- `:desktop-data` — Desktop Room JVM persistence (own schema v1).
- `:desktopApp` — POS Desktop (Windows/Linux, Compose Desktop): a functional and UI port of `:app`, feature-complete; pending manual and real-hardware testing.

- `:app` is native Android; only the pure modules are KMP. Mobile's Room (Android, schema v21) stays in `:app`. Desktop has its own independent Room JVM database in `:desktop-data` (schema v1); no entities, DAOs or `RoomDatabase` are shared between them.
- Desktop POS plan (hybrid B+C architecture, roadmap, decisions): [DESKTOP_HANDOFF.md](../DESKTOP_HANDOFF.md), [DESKTOP_ROADMAP.md](../DESKTOP_ROADMAP.md). Desktop replicates Mobile behavior; only platform differences are allowed (DEC-012). Run Desktop with `./gradlew :desktopApp:run`; its gate is `./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :pos-sync-protocol:jvmTest :desktop-data:test :desktopApp:test`. Linux releases publish from `main` to `desktop/linux/` using `desktopVersionName` + `desktopVersionCode` in `desktopApp/build.gradle.kts`. The public API `GET /api/v1/pos/releases/desktop/linux/latest` serves the `.deb` for in-app updates; `GET /api/v1/pos/releases/desktop/linux/installer` serves the first-install zip. Linux Manager → Estado checks, downloads and installs the `.deb`.
- Persistence is Room; Device API clients already exist. Do not add DI or a new networking stack unless the task asks for them.
- Device API OkHttp clients (enroll, sync, telemetry, release check) send `X-Trace-Id`. APK downloads do not.
- Room `telemetry_event.traceId` is nullable TEXT added in migration 20→21.
- Product intent (Spanish) lives in [docs/product/](docs/product/README.md). Do not invent product rules that contradict those docs.
- On Linux, build and try the POS without Android Studio. Use the Waydroid + Weston + `Makefile` flow in [docs/technical/android/entorno-desarrollo.md](docs/technical/android/entorno-desarrollo.md): `make init`, `make play`, `make run`, `make stop`. Those start commands stay attached to the terminal; Ctrl+C stops Weston and the Waydroid session. Do not change Waydroid resolution (`persist.waydroid.width` / `height`, `wm size`).

## Comments (beginner-friendly)

When writing or substantially editing Kotlin, add **short English comments** on each meaningful block (class, function, composable, Gradle/config section) that explain **what it does**.

Skip noise: no essay comments, no restating a one-line function name. Prefer a sentence above a class or a non-obvious block.

## Skills

- [pimienta-pos-ui](.agents/skills/pimienta-pos-ui/SKILL.md) — brand tokens, fonts, dark surfaces, operational (non-card) layout. Tokens must stay aligned with [web pimienta-frontend-ui](../web/.agents/skills/pimienta-frontend-ui/SKILL.md).
