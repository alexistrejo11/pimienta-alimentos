# Handoff — POS Desktop

> **Documento principal de continuación.** Estado verificado contra el repositorio el **2026-12-23**.
> Complementos: [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md) · [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md) · [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md) · [DESKTOP_X6B_PLAN.md](DESKTOP_X6B_PLAN.md).

## 1. Resumen ejecutivo

- **Proyecto:** POS Desktop (Windows y Linux), port de POS Mobile Android (`pos/`) a Desktop. Es una **réplica funcional y de UI de Mobile**: el comportamiento, las pantallas, los flujos y los textos se replican tal cual en Desktop, adaptando únicamente lo que depende del entorno (ventana, teclado físico/HID, impresión por cola o puerto del SO, keyring del SO, sin updater de APK). No se introducen nuevas reglas de negocio ni cambios de comportamiento exclusivos de Desktop.
- **Regla máxima:** POS Mobile está en producción cobrando ventas reales. **No se modifican** Room Android v21, sus DAOs, transacciones, migraciones ni el pipeline de sincronización.
- **Arquitectura aprobada (híbrida B+C):** se comparten dominio (`:pos-domain`), contratos de hardware (`:pos-hardware-api`) y, cuando toque sync, el protocolo (`:pos-sync-protocol`). La persistencia, orquestación y UI van por plataforma (`:app` en Android; `:desktop-data` y `:desktopApp` en JVM Desktop).
- **Dirección actual:** la paridad funcional y de UI con Mobile está **implementada** (turnos, ventas, retiros, cancelaciones, inventario, Corte Z, sync, impresión, dispositivos, configuración y modo capacitación). Lo que queda es **verificación**, no desarrollo: la prueba manual de X6b.5, la validación en hardware y SO reales (sección 4) y la decisión sobre compartir holders/UI.
- **Rama de trabajo:** `version2`. Convenciones de commits en `.agents/skills/pimienta-git-commits/SKILL.md`.

## 2. Estado real del repositorio

| Elemento | Estado | Evidencia |
|---|---|---|
| `:pos-domain` y `:pos-hardware-api` (KMP Android + JVM) | **Completado** | `pos/pos-domain/`, `pos/pos-hardware-api/` |
| Etapa A (`AccessHolder`) y Etapa B (guardas schema v21) | **Completado** (instrumentados pendientes de dispositivo) | `2a7da4f`, `07eea5a`, `985cf82`, `4fe5b57` |
| Spike Room KMP (referencia técnica para X1) | **Archivado** | Rama `spike/room-kmp` (`7a94c54`), no se mergea |
| M0 (documentación) y M1 (17 fixtures golden del protocolo) | **Completado** | `1cf1e51`, `b587d50` |
| X0 (bootstrap `:desktopApp` Compose Desktop) | **Completado** (Linux verificado; Windows sin probar) | `d85b730`, `56841f0` |
| Movimiento de `mobile/pos` → `pos` | **Completado** | `baba2ef` |
| **X1 (`:desktop-data` — persistencia JVM)** | **Completado** (solo probado en JVM Linux) | `pos/desktop-data/` (Room JVM 2.7.2 + `BundledSQLiteDriver`, schema v1 con hash fijado, 17/17 tests JVM). Patrón para casos de uso: sección 6 de `DESKTOP_ARCHITECTURE.md` |
| **X2 (casos de uso Desktop: turno y venta)** | **Completado** (solo probado en JVM Linux; sin UI, auth, impresión ni sync) | `pos/desktopApp/.../usecase/` (`DesktopOpenShift`, `DesktopConfirmSale`), 34 tests JVM; paridad revisada contra `OpenShift.kt` y `ConfirmSale.kt` de Mobile (ver X2 en `DESKTOP_ROADMAP.md`) |
| **X3 (resto de operaciones Desktop)** | **Completado** (solo probado en JVM Linux; sin UI, impresión física ni sync). X3a: cancelación, merma/reposición, conteo ciego, reimpresión. X3b: PIN (`DesktopAuthenticateUser`), sangría, Corte Z. Paridad revisada contra Mobile; 70 tests JVM en `:desktopApp` (14 golden de payload) | Ver `DESKTOP_ROADMAP.md` |
| M2a, M2b, M3 (`:pos-sync-protocol`) | **Parcial.** `PinVerifier` (X3b), **M2a** (`DeviceSequenceClock`, `ProductEdit`) y **M2b** (cliente HTTP `DeviceApi`/`DeviceSession`, políticas, `ProductEditCalls`) completadas. **M3 pospuesto** (DEC-014) | `pos/pos-sync-protocol/` (38 tests JVM), ver `DESKTOP_ROADMAP.md` |
| **X4 (sync Desktop)** | **Completado** (solo probado en JVM Linux con MockWebServer; sin UI). X4a enrolamiento + tokens en DPAPI/libsecret, X4b bootstrap y cambios, X4c outbox, refresh, reenrolamiento, telemetría y scheduler. Paridad revisada contra `ProvisioningRepository` y `PosSyncPipeline`; 115 tests JVM en `:desktopApp` | `8d7b288`, `1ab2bed`, `1905c2b`; ver X4 en `DESKTOP_ROADMAP.md` |
| **X5 (impresión Desktop)** | **Completado** (solo probado en JVM Linux, sin impresora física ni UI). Procesador de print jobs portado de `PrintJobProcessor`, transportes cola del sistema (`javax.print`) y puerto directo (`/dev/...` o `COMn`), cajón, preferencias fuera de Room y scheduler que sustituye a `PrintWorker`; 139 tests JVM en `:desktopApp` | Ver X5 en `DESKTOP_ROADMAP.md` |
| **X6 (demo headless y UI Desktop)** | **En cierre.** X6a: `DesktopAppContainer` (equivalente a `PosApplication`) y flujo end-to-end headless. X6b.1–X6b.4: UI completa portada de Mobile (sesión, venta, Panel Manager y Corte Z, dispositivos, configuración y estado) con los disparadores de sync e impresión en los mismos puntos que Mobile. Instancia única y cierre ordenado (DEC-015). 218 tests JVM en `:desktopApp`, 20 en `:desktop-data`. **Falta X6b.5** (prueba manual y decisión sobre compartir holders/UI) | Ver X6 en `DESKTOP_ROADMAP.md` y `DESKTOP_X6B_PLAN.md` |

## 3. Entorno, versiones y comandos clave

- **Ubicación Gradle:** `pos/` (wrapper 9.7.1, JDK local OpenJDK 25, AGP 9.3.2, Kotlin 2.2.10, KSP `2.2.10-2.0.2`, Room 2.7.2, Compose Multiplatform 1.9.3).
- **Compuerta base de Mobile** (desde `pos/`):
  ```bash
  ./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon
  ```
- **Compuerta de Desktop** (desde `pos/`):
  ```bash
  ./gradlew :desktop-data:test :desktopApp:test :pos-sync-protocol:jvmTest --no-daemon
  ```
- **Composición:** resuelta en `DesktopAppContainer` (X6a). La UI usa una sola instancia por proceso y obtiene los casos de uso con `operations()`, que los construye sobre la base de un solo modo (runner y PIN nunca leen bases distintas).
- **Ciclo de vida del proceso (DEC-015):** `main()` toma `DesktopInstanceLock` (`instance.lock` en la carpeta de datos) antes de crear el contenedor; si otro proceso lo tiene, muestra un aviso y sale. Al cerrar la ventana se llama `DesktopAppContainer.shutdown()`, nunca `close()` (que es el cierre inmediato para pruebas). Cualquier escritura nueva debe pasar por `DesktopTransactionRunner` (o el reset del provider) para que la compuerta de cierre la vea.
- **Carpeta de datos para pruebas manuales:** en Linux, `XDG_DATA_HOME=/tmp/alguna-carpeta` aísla bases, lock y ajustes de los de la caja real.
- **Ejecutar Desktop** (desde `pos/`):
  ```bash
  ./gradlew :desktopApp:run --no-daemon
  ```
- **Si hay poca RAM:** añadir `--max-workers=1 -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=768m" -Pkotlin.compiler.execution.strategy=in-process`.
- **No tocar:** cambios ajenos sin commit en `web/` ni `.agents/skills/pimienta-git-commits/SKILL.md`. No trabajar en `main` ni borrar la rama `spike/room-kmp`.

## 4. Bloqueos y pendientes externos

- **Enrolamiento Desktop en backend:** **resuelto en código (2026-12-21).** El backend no distingue plataforma: `DeviceAuthUseCasesImpl.enroll` acepta cualquier `devicePublicId`, guarda `last_device_sequence` por dispositivo y asigna `visible_code` (`T{n}`) por sede. Falta un enrolamiento real de prueba.
- **Almacén de tokens en hardware real:** sin verificar `secret-tool` (paquete `libsecret-tools`, keyring desbloqueado en la sesión del cajero) en la PC Linux de la sede ni DPAPI en Windows (`DpapiSecretBackendTest` solo corre en Windows). Un keyring bloqueado deja la sync en `RETRYING`, nunca fuerza reenrolamiento.
- **Disparadores de sync e impresión:** **resueltos en X6b.** Los de arranque están en `DesktopAppContainer.start()` y los de la UI en los mismos puntos que Mobile (`SessionCoordinator`, `AccessHolder`, `SaleHolder`, `ManagerHolder`, `ShiftCloseHolder`, `DevicesHolder`).
- **Prueba manual de X6b.5:** pendiente. Capacitación completa en Linux (turno, ventas en efectivo/tarjeta/cortesía, descuento y sangría con PIN, monto abierto, producto pendiente, cancelación, merma, reimpresión, conteo ciego, Corte Z, reset) y producción contra un backend local (enrolar, catálogo, venta, push, reenrolamiento). Incluir: abrir la app dos veces y cerrar la ventana justo al confirmar una venta.
- **Windows real:** sin probar nada en Windows (instalador MSI/EXE, `sqlite-bundled` nativo, DPAPI, cola de impresión y `COMn`, `FileLock` de instancia única).
- **Impresora en hardware real:** sin probar la POS-5890A. En Linux, el cajero necesita el grupo `lp` (`/dev/usb/lp0`) o `dialout` (`/dev/ttyUSB0`, `/dev/ttyACM0`), o una cola CUPS raw. En Windows, la impresora instalada con su driver (cola) o su puerto `COMn`.
- **Tests instrumentados de Mobile:** `ShiftOpeningComposeTest` y `PosV21FixtureInstrumentedTest` siguen pendientes de ejecutarse en Waydroid (`make play`) o tablet antes del próximo release de Mobile.
