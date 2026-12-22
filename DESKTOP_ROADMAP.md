# Roadmap — POS Desktop (arquitectura híbrida B+C)

> Estado: [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md) · Arquitectura: [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md) · Decisiones: [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md).

## Estado general

| Etapa | Estado | Notas |
|---|---|---|
| **M0** — Documentación de arquitectura | **Completada** | `1cf1e51` |
| **M1** — Fixtures golden del protocolo (17 golden) | **Completada** | `b587d50` (`OutboxPayloadGoldenTest`) |
| **X0** — Bootstrap de `:desktopApp` (Hello World) | **Completada** | `d85b730`, `56841f0` (Linux verificado; MSI/EXE configurado) |
| **X1** — `:desktop-data` (persistencia JVM) | **Completada** | Room JVM 2.7.2 + `BundledSQLiteDriver`, schema v1 con hash fijado, 17/17 tests JVM (Linux) |
| **X2** — Casos de uso Desktop: turno y venta | **Completada** | `DesktopOpenShift` y `DesktopConfirmSale` con paridad revisada contra Mobile, 34 tests JVM (Linux) |
| **X3a** — Casos de uso Desktop sin PIN | **Completada** | Cancelación en efectivo, merma/reposición, conteo ciego (enviar/rechazar), reimpresión; paridad revisada contra Mobile; 54 tests JVM en `:desktopApp` (Linux) |
| **X3b** — Casos de uso Desktop con PIN | **Completada** | PIN, sangría y Corte Z; paridad revisada contra Mobile; 70 tests JVM en `:desktopApp`, 14 golden de payload (Linux) |
| **M2a** — Políticas puras a `:pos-sync-protocol` | **Completada** | `DeviceSequenceClock` y funciones puras de `ProductEdit`; sin cambios de comportamiento en Mobile |
| **M2b** — Cliente HTTP compartido (Retrofit, OkHttp, `DeviceSession`) | **Completada** | Movido a `:pos-sync-protocol`; 38 tests JVM; R8 verificado con minificación temporal (`release` sigue sin R8) |
| **M3** — Codificador de payloads compartido | Pospuesto (DEC-014) | X4 usa `DesktopOutboxPayloads` validado por los golden de M1 |
| **X4** — Sync de Desktop | **Completada** | X4a enrolamiento + tokens (DPAPI/libsecret), X4b bootstrap y cambios, X4c outbox y scheduler; 115 tests JVM en `:desktopApp` (Linux). Falta verificar `secret-tool` y DPAPI en hardware real |
| **X5** — Impresión de Desktop | **Completada** | Procesador de print jobs, transportes cola del sistema y puerto directo (USB/serie/COM/Bluetooth SPP), cajón y scheduler; 139 tests JVM en `:desktopApp` (Linux). Falta probar con la POS-5890A real en Linux y Windows |
| **X6** — Demo headless y UI Compose Desktop | **En curso** | X6a (composición y flujo headless) completada, 145 tests JVM en `:desktopApp`. Sigue X6b (UI). Después: punto de decisión sobre compartir holders/UI |

## Reglas para todas las etapas

- **Mobile intacto:** tras cada etapa, la compuerta base pasa sin cambios en Mobile:
  ```bash
  cd pos && ./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon
  ```
- El schema v21 de Mobile (`RoomSchemaBaselineTest`, `PosV21FixtureTest`) no cambia.
- Commits atómicos en `version2` según `.agents/skills/pimienta-git-commits/SKILL.md`, solo cuando se pidan.

---

## Etapas completadas

### M0 y M1 — Documentación y fixtures golden
- Arquitectura B+C documentada y 17 fixtures golden del outbox y envelope congeladas en `pos/app/src/test/resources/golden/outbox/` (`OutboxPayloadGoldenTest`).

### X0 — Bootstrap de `:desktopApp`
- Módulo `pos/desktopApp` (Kotlin JVM + Compose Multiplatform 1.9.3, Java 17) con ventana ejecutable en Linux y empaquetado configurado para `Deb`, `Msi` y `Exe`.
- Comandos (desde `pos/`): `./gradlew :desktopApp:run`, `:desktopApp:createDistributable`, `:desktopApp:packageDistributionForCurrentOS`.

---

## Etapas de implementación Desktop

### X1 — `:desktop-data`: persistencia de Desktop
- **Objetivo:** base local propia de Desktop con Room JVM 2.7.2 + `BundledSQLiteDriver`, sin tocar `:app`.
- **Alcance:**
  - módulo solo JVM `:desktop-data` con Room 2.7.2, `androidx.sqlite:sqlite-bundled`, KSP `2.2.10-2.0.2` y `exportSchema = true` con prueba de hash v1;
  - entidades y schema v1 propios que cubren el dominio operativo del POS (sede, usuarios, catálogo/productos, turnos, ventas/líneas/pagos/descuentos, movimientos de inventario, sangrías, conteos de caja, outbox, jobs de impresión, estado de sync/secuencia/folios);
  - DAOs `suspend` (y `Flow` donde aporte);
  - runner transaccional con `useWriterConnection { immediateTransaction { } }`, `NonCancellable`, rechazo de anidamiento (`inTransaction()`) y la base protegida como receptor del bloque (`runner.write { operationsDao()… }`);
  - separación entre base de producción (`pimienta-pos-production.db`) y capacitación (`pimienta-pos-training.db`) en la ruta de datos del SO (`%APPDATA%\PimientaPOS` en Windows; `$XDG_DATA_HOME/pimienta-pos` o `~/.local/share/pimienta-pos` en Linux);
  - reset transaccional de capacitación (`DELETE FROM` de todas las tablas en una `immediateTransaction`), accesible solo mediante `DesktopDatabaseProvider.resetTrainingDatabase()`.
- **Pruebas JVM (17):** reapertura en archivo; runner y DAOs ligados a la misma base aunque cambie el modo; reset que vacía las 21 tablas de capacitación y deja intactas las 21 de producción; venta atómica; rollback por excepción (misma instancia propagada) y por `RAISE(ABORT)` en la última tabla; rechazo de anidamiento; "comprobar e insertar" con 8 corrutinas; `NonCancellable`; colector `Flow` activo que recibe una escritura y un reset; hash de identidad v1 fijado en `1.json` y en `DesktopPosDatabase_Impl`; `ALL_TABLES` igual al schema; rutas (solo construcción, ejecutadas en Linux).
- **Sin verificar:** Windows real y la librería nativa de `sqlite-bundled` en la PC de la sede.

### X2 — Casos de uso de Desktop: turno y venta (completada)
- **Implementado** en `pos/desktopApp/.../usecase/`: `DesktopOpenShift` y `DesktopConfirmSale` replican `OpenShift.kt` y `ConfirmSale.kt` de Mobile con las reglas de `:pos-domain` (`SaleConfirmationRules`, `SaleCalculator`, `Folios`, `SaleTicketPolicy`) y siguen el patrón de la sección 6 de `DESKTOP_ARCHITECTURE.md`. Codificador local de `SHIFT_OPENED`/`SALE_CONFIRMED` (`DesktopOutboxPayloads`) idéntico byte por byte a los golden de M1.
- **Paridad con Mobile (revisada):** turno activo con `activeShift()` (cualquier turno `OPEN`, consulta añadida a `OperationsDao` sin cambiar schema v1); validaciones de carrito, descuento y pago antes de comprobar el turno; inventario solo con `inventory_movement` (sin editar `product.stock`, venta permitida bajo cero); folio, pago, outbox, secuencia y print job `SALE`/`DRAWER_KICK` en la misma transacción. El fondo de caja se valida en la UI, como en `AccessHolder`.
- **Diferencias técnicas de plataforma:** transacción `suspend` con `NonCancellable`; `operationId` (UUID canónico del llamador, usado como `sale.id`) y `findConfirmed()` para reintentar o recuperar una venta tras una cancelación sin duplicarla; mensaje "en esta caja" en lugar de "en esta tablet".
- **Pruebas JVM (34):** golden de payloads; apertura, recuperación del turno abierto (también con otro `deviceId` o sin dispositivo) y carrera de apertura; efectivo, tarjeta, cortesía, descuento, monto abierto, `stockless`, stock insuficiente; rechazos sin escrituras; rollback por `RAISE(ABORT)` en `inventory_movement`, `outbox_event` y `print_job`; ventas concurrentes; reintentos con el mismo `operationId`; recuperación tras cancelación.
- **Pendiente para etapas posteriores:** lectura del stock calculado en el catálogo (X6, Mobile ya lo tiene); verificación de PIN de manager (X3, Mobile ya la tiene); límite de stock negativo y override de manager al agregar al carrito (tampoco existen en Mobile; implementarlos en ambos si se aprueban).

### X3a — Casos de uso de Desktop sin PIN (completada)
- **Implementado** en `pos/desktopApp/.../usecase/`: `DesktopCancelCashSale`, `DesktopRecordInventoryMovement`, `DesktopSubmitCashCount`/`DesktopRejectCashCount` y `DesktopRequestTicketReprint`, réplicas de `CancelCashSale.kt`, `RecordInventoryMovement.kt`, `SubmitCashCount`/`RejectCashCount` (`ShiftCloseUseCases.kt`) y `RequestTicketReprint.kt`, con las reglas de `:pos-domain` (`SaleCancellationRules`, `InventoryMovementRules`/`InventoryMovementKind`, `ShiftCloseRules`).
- **Paridad con Mobile (revisada):** mismas condiciones, orden de validación, escrituras, identificadores y resultados (`Boolean`/`null`). Se replican también los comportamientos peculiares de Mobile: `SubmitCashCount` guarda el intento sin evento si no hay dispositivo; `RejectCashCount` no usa transacción, no revisa turno ni encola evento; la cancelación vuelve a leer la venta y rechaza si ya está `CANCELLED`, y devuelve stock controlado con `SALE_CANCELLATION` salvo `stockless`; el movimiento de merma/reposición usa su propio id como `saleId`.
- **DAO de Desktop:** consultas añadidas sin cambiar schema v1 ni hash: `updateCashCountStatus`, `listSaleLines ORDER BY id` (igual que `linesForSale`) y los 13 agregados del Corte Z con SQL idéntico al de Mobile (preparados para X3b).
- **Payloads:** `sale_cancelled`, `waste_recorded`, `restock_recorded` y `cash_count_submitted` idénticos byte por byte a los golden de M1 (12 golden validados en Desktop).
- **Diferencia técnica de plataforma:** la cancelación lee la política `stockless` dentro de la transacción (Mobile la lee justo antes); mismo resultado observable.

### X3b — Casos de uso de Desktop con PIN (completada)
- **Implementado** en `pos/desktopApp/.../usecase/`: `DesktopAuthenticateUser`, `DesktopRecordCashWithdrawal` y `DesktopApproveShiftClose`, réplicas de `AuthenticateUser.kt`, `RecordCashWithdrawal.kt` y `ApproveShiftClose` (`ShiftCloseUseCases.kt`), con `PinVerifier` desde `:pos-sync-protocol` y las reglas de `:pos-domain` (`CashWithdrawalRules`, `ShiftCloseRules`, `ShiftCloseCalculator`). `shiftCloseBreakdown` en `DesktopLocalStore` pasa los mismos 17 argumentos, de las mismas consultas, que `PosLocalStore`.
- **Paridad con Mobile (revisada):** usuario inexistente o inactivo rechazado; atajo de PIN de entrenamiento solo en SANDBOX y sobre la base de capacitación (el modo y la base salen del mismo `DesktopDatabaseProvider`, como `store.mode`/`store.database` en Mobile). Sangría: mismo orden de rechazo (`null`), doble toque contra la última sangría dentro de la transacción, folio con `nextEventSequence` previo, sin dispositivo no registra; sangría, `CASH_WITHDRAWAL_RECORDED` y print job `CASH_WITHDRAWAL` en la misma transacción. Corte Z: rol y PIN antes de escribir con los mismos mensajes, turno activo y mezclas consistentes o `SEAL_FAILED_MESSAGE`; cierre, conteo `APPROVED`, turno `CLOSED`, `SHIFT_CLOSED` (solo con dispositivo) y print job `SHIFT_CLOSE` (si `printTicket`) atómicos.
- **Payloads:** `cash_withdrawal_recorded` y `shift_closed` idénticos byte por byte a los golden de M1; Desktop cubre los 14 payloads de evento.
- **Diferencia técnica de plataforma:** `DesktopApproveShiftClose` es `suspend`; la cancelación del llamador se propaga como `CancellationException` y nunca se reporta como fallo de negocio (si el sello ya se confirmó, el resultado es `success(true)` aunque el llamador cancelado no lo reciba).
- **Pruebas JVM (16 en X3b):** PIN en ambos modos (entrenamiento, Argon2id, inactivo, inexistente) y aislamiento SANDBOX/producción; sangría con doble toque concurrente y rollback por `print_job`; Corte Z con efectivo esperado y diferencia, `printTicket = false`, rechazos sin escrituras, rollback por `print_job` y cancelación antes y después del commit.

### M2a / M2b / M3 — `:pos-sync-protocol` (prerrequisito de X4)
- **M2a (completada, sin Retrofit):** `DeviceSequenceClock` y las funciones puras de `ProductEdit` (`ProductEditPlan`, `planProductEdit`, `catalogBarcode`, `scanCode`) pasan a `:pos-sync-protocol` con el mismo paquete y el mismo código; solo cambian de `internal` a públicas para que `:app` las use. `applyPlannedProductEdit` depende de `ProductDto` y se queda en `:app` (`ProductEditCalls.kt`) hasta M2b. Pruebas trasladadas a `:pos-sync-protocol:jvmTest` (4 de `DeviceSequenceClock` y 5 de `ProductEdit`); `ProductEditCallsTest` (2) sigue en `:app`. Sin dependencias nuevas.
- **M2b (completada, cliente HTTP):** `ApiModels`, `DeviceApi`, `DeviceApiFactory`, `TraceIdInterceptor`, `DeviceSession`, `DeviceSessionPolicy`, `PosSyncErrorPolicy`, `PosApiUserMessages` y `ProductEditCalls` (`applyPlannedProductEdit`, que necesita `ProductDto`) pasan a `:pos-sync-protocol`. `TraceIdInterceptor`, `DeviceApiFactory` y `applyPlannedProductEdit` pasan de `internal` a públicos para que `:app` los use. Dependencias nuevas en `jvmSharedMain`: `:pos-domain`, Retrofit, el converter de kotlinx.serialization, OkHttp, kotlinx.serialization y kotlinx.coroutines; plugin de serialización. Pruebas trasladadas (25): `:pos-sync-protocol:jvmTest` 38/38, `:app:testDebugUnitTest` 181/181, `:desktopApp:test` 70/70, `:desktop-data:test` 17/17. R8 verificado activando la minificación temporalmente en `:app` (revertido); `release` sigue con `isMinifyEnabled = false`.
- **M3 (pospuesto, no bloquea X4):** codificador de payloads con tipos neutrales. Desktop ya tiene `DesktopOutboxPayloads` validado por los golden de M1, así que X4 puede avanzar sin M3 y no se toca el outbox de Mobile.

### X4 — Sync de Desktop (completada)
- **X4a, enrolamiento y tokens** (`desktop/sync/`): `DesktopEnrollDevice` replica `ProvisioningRepository.enroll` (publicId estable, reloj causal con `DeviceSequenceClock`, sitio, dispositivo y `ENROLLED` en una transacción, URL HTTPS salvo debug local). `DesktopDeviceTokenStore` guarda access y refresh en **una sola** entrada secreta, así que un guardado tras rotar el refresh es todo o nada, como el `commit()` de Mobile. Backends: `DpapiSecretBackend` (JNA `Crypt32Util`, blobs en `device-secrets.properties`) y `SecretToolBackend` (`secret-tool`, secreto solo por stdin). Un error del keyring (salida 1 con stderr) lanza excepción y no se confunde con "sin token"; el timeout del proceso sí se aplica. `DesktopDeviceConfigStore` guarda publicId y nombre pendiente en un properties.
- **X4b, bootstrap y cambios:** `DesktopCatalogSync` replica `applyBootstrap`, `applyChanges` (product, operator/user, policy, site y el `site` adjunto), `pushPendingDeviceName` y `reapplyPendingDeviceName`, con el mismo SQL y la misma regla de conflicto (`bootstrap_snapshot` con `ABORT`). Enrolar importa el catálogo de inmediato; si falla, el dispositivo queda enrolado en `RETRYING`.
- **X4c, outbox y scheduler:** `DesktopSyncPipeline` replica `PosSyncPipeline`: lote de 50, aislamiento uno a uno ante 400/422, backoff de 2 min por evento, pull aunque falle el push, 401 → refresh y reintento único, 403 o refresh inválido → `resetForReenrollment` (borra tokens, catálogo, usuarios y sitio; conserva outbox y dispositivo), 409 `POS_SYNC_CURSOR_INVALID` → bootstrap, telemetría con salud y `DesktopTelemetryLogger` (máximo 200). `DesktopSyncScheduler` sustituye a WorkManager: corre al encolar, backoff exponencial desde 30 s (tope 5 h) ante `RETRY` y periodo de 15 min.
- **Diferencias técnicas de plataforma:** `CancellationException` se relanza (los DAOs son `suspend`); los eventos que quedan `IN_FLIGHT` se recuperan en la siguiente corrida, igual que tras matar el worker en Mobile. Un fallo al leer el token del keyring es `RETRY`, nunca reenrolamiento. Sin restricción de red: sin conexión, la corrida devuelve `RETRY`.
- **Pruebas JVM (45 en X4):** almacén de tokens y backends (incluido el proceso real con `/bin/sh`), enrolamiento con bootstrap y fallo de bootstrap, bootstrap y cambios con rollback, nombre pendiente, pipeline contra MockWebServer (push, aislamiento, 503, `IN_FLIGHT`, sin sitio, 409, catálogo vacío, refresh, 403, refresh inválido, sin tokens, refresh transitorio, keyring roto), 3 golden de envelope de M1 y scheduler.
- **Pendiente:** verificar `secret-tool` en la PC Linux de la sede y DPAPI en Windows; cablear scheduler y mensajes de sync (`formatForegroundSyncOutcome`) en X6.

### X5 — Impresión de Desktop (completada)
- **Procesador** (`desktop/printing/`): `DesktopPrintJobProcessor` replica `PrintJobProcessor` con el mismo SQL de cola (`nextPrintJob`, `markPrintJobPrinting`, `reclaimStalePrintingJobs`, `finishPrintJob`): recupera `PRINTING` de más de 2 min, expira automáticos de más de 30 min o de turno cerrado (las reimpresiones nunca), y genera los mismos documentos con `EscPosEncoder` y el perfil POS-5890A (CP850): ticket de venta con pulso de cajón solo en efectivo, `DRAWER_KICK` solo para ventas en efectivo, "Retiro de efectivo" y "Cierre de turno" con resumen de productos. `UNSUPPORTED` no bloquea la cola; cualquier otro fallo corta la pasada y se reintenta.
- **Transportes, sin dependencias nativas nuevas:** `SpoolerPrintTransport` envía bytes crudos (`javax.print`, `AUTOSENSE`) a una cola del sistema: la impresora instalada en Windows con su driver o "Generic / Text Only", o una cola CUPS raw en Linux. `DevicePortPrintTransport` escribe directo a `/dev/usb/lp*`, `/dev/ttyUSB*`, `/dev/ttyACM*`, `/dev/rfcomm*` (Linux) o `COMn` (Windows, vía `\\.\COMn`; cubre adaptadores USB-serie y Bluetooth SPP). En Linux no crea archivos para rutas inexistentes y reporta `PERMISSION_REQUIRED` si falta el grupo `lp` o `dialout`. Una escritura colgada se corta a los 10 s cerrando el puerto (`TIMEOUT`).
- **Configuración:** `DesktopPrinterPreferences` (`printer.properties`, fuera de Room, como `PrinterPreferences` de Mobile) guarda el enlace y el nombre. `DesktopPrinterFactory` usa la impresora guardada en ambos modos; sin impresora, capacitación simula éxito y producción deja los jobs en `NO_PRINTER`. `DesktopPrinterDiscovery` lista colas del sistema, puertos COM (registro `SERIALCOMM` vía JNA) y nodos de `/dev`.
- **Scheduler:** `DesktopPrintScheduler` sustituye a `PrintWorker`: drena al encolar y deja un único seguimiento (KEEP) a los 30 s con backoff exponencial (tope 5 h) mientras el enlace siga caído; pasadas de hasta 50 jobs, serializadas. `enqueuePrintAfterLink` espera 1 s y `cancelPrint` detiene todo antes de resetear capacitación. `DesktopTaskScheduler` implementa `TaskScheduler` con los schedulers de sync e impresión.
- **Diferencias técnicas de plataforma:** con la cola del sistema, "impreso" significa que el spooler aceptó el job (Windows o CUPS siguen el resto). Los puertos serie se usan con la configuración del sistema (sin fijar baudios); los puertos virtuales USB y Bluetooth la ignoran.
- **Pruebas JVM (24 en X5):** reglas de expiración de Mobile, bytes exactos del ticket, cajón solo en efectivo, sangría y Corte Z, política de fallos y reintentos, reclamo de `PRINTING`, transportes (nodo real, ruta inexistente, sin permisos, `COMn`, timeout, error de escritura, cola inexistente), preferencias, fábrica, descubrimiento y scheduler.
- **Pendiente:** probar la POS-5890A real en la PC Linux y en Windows (cola y puerto); cablear la pantalla de impresora y `DesktopTaskScheduler` en X6.

### X6 — Demo headless y UI Compose Desktop
- Flujo completo headless en JVM y luego UI Compose Desktop. Al finalizar: decidir si conviene compartir holders/UI con Mobile.
- **X6a, composición y flujo headless (completada)** (`desktop/app/`): `DesktopAppContainer` replica `PosApplication`: un único proveedor de bases, `DeviceSession`, ajustes locales, impresora guardada, `DesktopSyncPipeline` (reenrolamiento → `cancelSync`), schedulers de sync e impresión y `DesktopTaskScheduler`. `start()` arranca como `onCreate` (capacitación: importa la plantilla si no existe la base, si no solo agrega usuarios faltantes, y drena impresión; producción: sync e impresión). `enterTrainingMode`, `exitTrainingMode` y `resetTrainingPlayground` siguen el mismo orden que Mobile. `operations(mode)` arma todos los casos de uso sobre la base de un solo modo. `DesktopRuntimeModeStore` (debug arranca en capacitación) y `DesktopLocalSettings` usan properties con los defaults de Mobile. `DesktopTrainingTemplate` replica `TrainingBootstrapImporter` y lee el mismo `pos-training-bootstrap.json`, que Gradle copia desde los assets de Mobile al empaquetar.
- **Pruebas JVM (6 en X6a):** turno completo en capacitación (venta, cancelación, merma, sangría, reimpresión, conteo, Corte Z, impresión simulada y reset), reinicio conservando ventas y modo persistido, producción contra MockWebServer (enrolar, vender, push en segundo plano y ticket en espera con `NO_PRINTER`), modo, ajustes y plantilla.
- **X6b, UI Compose Desktop (siguiente):** portar `SessionCoordinator` y los holders, y las pantallas de Mobile; cablear `DesktopAppContainer` en `Main.kt` (hoy sigue la ventana placeholder).
