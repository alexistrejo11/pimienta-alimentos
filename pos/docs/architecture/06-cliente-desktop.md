# Cliente Desktop (Windows y Linux)

POS Desktop (`:desktopApp` + `:desktop-data`) es un **port funcional y de UI** del cliente Android (`:app`) a JVM Desktop con Compose Multiplatform. Reproducir el comportamiento de Mobile sin degradar ni acoplar la app Android en producción es el principio rector de esta arquitectura (**híbrida B+C**).

## Módulos y dependencias

```text
  :app (Android)                   :desktopApp (JVM Desktop)
     │   │   │                        │   │   │   │
     │   │   └────────┐      ┌────────┘   │   │   └──► :desktop-data (Room JVM)
     │   │            ▼      ▼            │   │            │
     │   │       :pos-sync-protocol       │   │            │
     │   │            │                   │   │            │
     │   └────────────┼────────┐  ┌───────┘   │            │
     │                ▼        ▼  ▼           │            │
     │           :pos-domain  :pos-hardware-api ◄──────────┘
     │                ▲            │
     └────────────────┴────────────┘
```

- **Compartido (KMP Android + JVM, sin Android/Room/Compose):**
  - `:pos-domain` — modelos, `Money`, cálculos, reglas de negocio, políticas, folios y puertos.
  - `:pos-hardware-api` — contratos de lector/impresora/cajón, `EscPosEncoder` y perfiles (POS-5890A).
  - `:pos-sync-protocol` — `PinVerifier`, `DeviceSequenceClock`, `ProductEdit`, `DeviceApi`/`DeviceSession` (Retrofit/OkHttp) y políticas de error/sesión.
- **Exclusivo de Desktop (solo JVM):**
  - `:desktop-data` — Room JVM 2.7.2 + `androidx.sqlite:sqlite-bundled`, DAOs `suspend`, schema v1 propio y exportado (`desktop-data/schemas/`), independiente del schema v21 de Android.
  - `:desktopApp` — `Main.kt`, `DesktopAppContainer`, casos de uso (`usecase/`), sync (`sync/`), impresión (`printing/`), hardware (`hardware/`), sesión (`session/`), holders (`presentation/`) y UI Compose Desktop (`ui/`).

## Persistencia y transacciones (`:desktop-data`)

- **Bases aisladas por modo:** `pimienta-pos-production.db` y `pimienta-pos-training.db` en `%APPDATA%\PimientaPOS` (Windows) o `$XDG_DATA_HOME/pimienta-pos` / `~/.local/share/pimienta-pos` (Linux).
- **Transacciones atómicas:** `DesktopTransactionRunner.write` corre bajo `NonCancellable`, usa `immediateTransaction` (bloqueo de escritura desde el `BEGIN`), rechaza transacciones anidadas y entrega la base protegida como receptor del bloque.
- **Reset de capacitación:** `DesktopDatabaseProvider.resetTrainingDatabase()` borra todas las filas de `ALL_TABLES` en una sola `immediateTransaction` sobre la instancia viva, sin tocar producción.
- **Compuerta de cierre:** `DesktopWriteGate` cuenta escrituras en curso para que `closeGracefully(timeout)` las deje confirmar y rechace nuevas (`DesktopDatabaseClosingException`) antes de cerrar las bases.

## Sincronización, secretos e impresión

- **Enrolamiento y sync (`sync/`):** el backend acepta cajas Desktop como dispositivos independientes (`visible_code` `T{n}` por sede). `DesktopSyncPipeline` y `DesktopSyncScheduler` replican `PosSyncPipeline` y `SyncWorker` (lotes de 50, aislamiento ante 400/422, refresh ante 401, reenrolamiento ante 403, backoff exponencial de 30 s a 5 h y periodo de 15 min). Los payloads del outbox (`DesktopOutboxPayloads`) se validan byte por byte contra los golden de Mobile.
- **Secretos:** `DesktopDeviceTokenStore` guarda access y refresh en una sola entrada secreta usando **DPAPI** en Windows (`DpapiSecretBackend`) y **libsecret / `secret-tool`** en Linux (`SecretToolBackend`).
- **Impresión (`printing/`):** `DesktopPrintJobProcessor` y `DesktopPrintScheduler` replican `PrintJobProcessor` y `PrintWorker` con `EscPosEncoder` (CP850, POS-5890A). Soporta dos transportes:
  - **Cola del sistema** (`SpoolerPrintTransport`, `javax.print` / CUPS raw en Linux o driver en Windows).
  - **Puerto directo** (`DevicePortPrintTransport`, `/dev/usb/lp*`, `/dev/ttyUSB*`, `/dev/ttyACM*`, `/dev/rfcomm*` en Linux y `COMn` en Windows) con timeout de escritura de 10 s.
- **Lector HID:** `DesktopHidBarcodeScanner` captura ráfagas de teclado en `onPreviewKeyEvent` de la ventana.
- **Teclado en numpads:** `NumpadKeyboardRouter` recibe en ese mismo `onPreviewKeyEvent` las teclas que el lector no consume y las envía al numpad superior (un diálogo gana sobre la pantalla de fondo). Los diálogos sin numpad que pueden cubrir uno llaman a `BlockNumpadKeyboard()`; los campos de texto reservan el teclado mediante `rememberForceSoftKeyboardInteractionSource()`.

## Ciclo de vida del proceso y empaquetado

- **Instancia única:** `DesktopInstanceLock` toma un `FileLock` sobre `instance.lock` en la carpeta de datos al inicio de `main()`. Una segunda instancia muestra un aviso y sale sin abrir las bases.
- **Cierre ordenado:** al cerrar la ventana, se oculta y ejecuta `DesktopAppContainer.shutdown()` (presupuesto de 15 s): detiene sync e impresión, espera su pasada actual y las escrituras en curso, y cierra las bases.
- **Distribución:** `jpackage` genera instaladores `Deb` (Linux) y `Msi`/`Exe` (Windows). El `.deb` incluye una JVM privada. `desktopVersionName` y `desktopVersionCode` viven en `desktopApp/build.gradle.kts`. En `main`, CI publica el `.deb` Linux, `install.sh` y el zip de primera instalación en `desktop/linux/`. La home pública descarga ese zip (`GET /api/v1/pos/releases/desktop/linux/installer`). En Linux, Manager → Estado consulta `GET /api/v1/pos/releases/desktop/linux/latest`, descarga el `.deb` y lo instala con `pkexec`. Windows sigue actualizándose con el instalador MSI.
- **Caja Linux de producción:** HP Compaq dc5850 SFF (AMD Athlon 4450B, 2 GB DDR2) con Q4OS Andromeda 5. La ficha completa y los pendientes de mesa están en [Hardware y validación](../technical/hardware/hardware-validation.md).
