# Plan X6b — UI Compose Desktop (port de la UI de Mobile)

> Etapa X6b de [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md). Estado general en [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md).

## Objetivo

Portar a `:desktopApp` la UI de POS Mobile (`pos/app/.../ui/`, `presentation/`, `app/SessionCoordinator.kt` y `MainActivity.kt`) con el **mismo comportamiento**: mismas pantallas, mismos textos, mismas transiciones de sesión y los mismos disparadores de sync e impresión. Solo cambia lo que depende de Android (ventana, fuentes, teclado en pantalla, USB/Bluetooth, updater de APK).

## Cómo se porta

- **Copia adaptada, no módulo compartido.** Los holders y las pantallas se copian a `:desktopApp` con el paquete `io.github.alexistrejo.pimienta.pos.desktop.*`. Compartirlos (`:pos-ui-shared`) es el punto de decisión posterior a X6 y obligaría a tocar Mobile, que está en producción.
- **Holders casi literales.** En Mobile los holders llaman a los puertos dentro de `withContext(io)`. En Desktop los métodos de puerto que leen o escriben la base son `suspend` (los DAOs de Desktop son `suspend`), así que el cuerpo de los holders no cambia.
- **Puertos con los mismos nombres.** `SaleOperations`, `ShiftOpeningOperations`, `ShiftCloseOperations`, `ManagerOperations`, `DevicesOperations`, `SetupOperations`, `RemoteOperations` y `ScreenPorts` se replican. La implementación es `DesktopPosRepository` (equivalente a `PosRepository`) sobre `DesktopOperations` (casos de uso X2–X3) y `DesktopPosQueries` (equivalente a `PosQueries`).
- **Consultas con el mismo SQL.** Las lecturas que faltan en `:desktop-data` se agregan a los DAOs con el SQL de Mobile (catálogo con stock calculado, búsqueda por código, historial, resumen del día, cola de impresión). No cambia el schema v1 ni su hash.
- **Sesión.** `SessionCoordinator`, `SessionState` y `SessionEnvironment` se copian; `DesktopSessionEnvironment` los conecta a `DesktopAppContainer`.

## Diferencias de plataforma aceptadas

| Mobile | Desktop |
|---|---|
| `MainActivity`, `enableEdgeToEdge`, barras del sistema | `Window` de Compose Desktop; el tema pinta el fondo de la ventana |
| Fuentes en `res/font` | Mismos `.ttf`, copiados por Gradle desde `app/src/main/res/font` |
| `rememberForceSoftKeyboardInteractionSource` (teclado en pantalla con lector HID) | No aplica: teclado físico. Se mantiene la firma y no hace nada |
| Lector HID por `dispatchKeyEvent` | Lector HID por `onPreviewKeyEvent` de la ventana, misma regla de ráfaga |
| USB/Bluetooth, permisos Android | Cola del sistema o puerto (`DesktopPrinterDiscovery`, X5) |
| Updater de APK y aviso de versión | Sin updater (se actualiza con el instalador MSI/DEB); el aviso no aparece |
| `rememberSaveable` sobrevive a rotación y muerte de proceso | En Desktop solo dura lo que la ventana (no hay muerte de proceso por el SO) |

## Fases

Cada fase deja `./gradlew :desktop-data:test :desktopApp:test :pos-sync-protocol:jvmTest` en verde y la compuerta de Mobile sin cambios.

### X6b.1 — Cimientos y raíz de sesión
- Tema (`Color`, `Type`, `PosTheme`), fuentes, logo y componentes comunes (`PosButton`, `StatusChip`, `Numpad`, colores de campos).
- Puertos de pantalla, `DesktopPosQueries`, `DesktopPosRepository` y DAOs faltantes para esta fase.
- `SessionCoordinator`, `SessionState`, `DesktopSessionEnvironment` (enrolar, reenrolar, sync en primer plano con `formatForegroundSyncOutcome`, cambio de modo con PIN de producción o del modo activo, reinicio de capacitación).
- `Main.kt` arranca `DesktopAppContainer` y muestra la raíz: carga, enrolamiento, espera de catálogo, **Abrir turno** (`AccessHolder`) y el banner de modo. La venta muestra un marcador hasta X6b.2.
- Pruebas: `SessionCoordinatorTest` y `AccessHolderTest` portadas; consultas nuevas contra la base real.
- Adelantado porque `ScreenPorts` lo exige completo: `DesktopRemoteCalls` (alta y edición de producto, renombrar dispositivo), productos de capacitación y la prueba de impresión (`DesktopDeviceDiagnostics`). Las pantallas que los usan llegan en X6b.2–X6b.4.
- Un keyring bloqueado cuenta como "token presente" en la sesión: la sync queda en RETRYING y la UI nunca borra el enrolamiento por eso.

### X6b.2 — Venta
- `SaleHolder` y la pantalla de venta (catálogo, carrito, cobro, monto abierto, producto pendiente de catálogo, alta de producto, avisos de venta alta y cambio inusual, barra de estado).
- Descuento y sangría con PIN (`DiscountAuthorization`, `CashWithdrawalAuthorization`, `ManagerPinDialog`).
- Lector de códigos de barras por teclado (HID) en la ventana.
- `RemoteOperations.createProduct` en producción con `ProductEditCalls` de `:pos-sync-protocol`.
- Pruebas: `SaleHolderTest` portada.

### X6b.3 — Panel Manager y Corte Z
- `ManagerAccess`, `ManagerPanel`, `ManagerHolder`, `ShiftCloseHolder`: resumen del día, historial (cancelación y reimpresión), retiros, productos (editar), conteo ciego y Corte Z.
- Pruebas: `ShiftCloseHolderTest` portada; resumen del día e historial contra la base real.

### X6b.4 — Dispositivos, configuración y estado
- `DevicesHolder`, `SetupHolder`, `ConfigPanel` (renombrar dispositivo, ajustes locales), `StatusPanel` sin updater.
- Panel de impresora para Desktop: elegir cola del sistema o puerto, guardar (`enqueuePrint`), imprimir prueba.

### X6b.5 — Cierre de X6
- Prueba manual en Linux (capacitación completa; producción contra backend local si está disponible).
- Actualizar roadmap y handoff; punto de decisión sobre compartir holders y UI con Mobile.

## Estado

| Fase | Estado |
|---|---|
| X6b.1 | Hecha (tests Desktop y compuerta Mobile en verde; arranque real en capacitación sin errores) |
| X6b.2 | Hecha (Venta completa, diálogos de descuento/sangría, lector HID, `SaleHolderTest` y compuerta Mobile en verde) |
| X6b.3 | Pendiente |
| X6b.4 | Pendiente |
| X6b.5 | Pendiente |
