# Roadmap POS Desktop — KMP + Compose Multiplatform

> **Estado al 2026-12-21. Leer primero.**
>
> Este es el documento principal del proyecto Desktop. Se complementa con:
>
> | Documento | Para qué |
> |---|---|
> | [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md) | Estado real verificado, siguiente tarea autorizada e instrucciones para el agente que retoma |
> | [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md) | Arquitectura objetivo, módulos, dependencias permitidas y prohibidas |
> | [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md) | Etapas vigentes M0–M3 y X1–X6, con criterios y autorización |
> | [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md) | Decisiones, alternativas evaluadas y restricciones no negociables |
>
> **Arquitectura aprobada: híbrida B+C** (núcleo compartido, infraestructura por plataforma):
>
> - `:pos-domain` (existe): modelos, reglas, cálculos y políticas compartidas.
> - `:pos-sync-protocol` (propuesto, no existe): DTOs, API, payloads del outbox y políticas de sync.
> - `:pos-hardware-api` (existe): contratos de hardware y ESC/POS.
> - `:app` (Mobile, en producción): **conserva** Room Android, DAOs, transacciones, migraciones, schema v21, casos de uso y pipeline de sync.
> - `:desktop-data` (propuesto): persistencia propia de Desktop con Room JVM, DAOs suspend y schema independiente.
> - `:desktopApp` (propuesto): casos de uso, sync, impresión e interfaz Compose Desktop.
>
> **Se descartó Room KMP compartido.** El spike demostró que Room 2.7.2 prohíbe DAOs bloqueantes fuera de Android, que `runInTransaction` y `clearAllTables()` no existen en JVM, que la semántica de las transacciones anidadas difiere y que un módulo Room con Android + JVM obliga a cambiar KSP. **No se adapta Mobile a esas limitaciones:** serían cambios en el camino de cobro, sin beneficio para Mobile y solo verificables en dispositivo. Detalle en `DESKTOP_DECISIONS.md` (DEC-003 y DEC-004).
>
> **Autorización vigente:** M0 (documentación) y M1 (fixtures golden del protocolo, solo tests). M2a, M2b, M3 y X1–X6 **no** están autorizadas.
>
> Las secciones 3, 4.5, 5, 6 (Fase 2) y 9 se actualizaron con esta decisión. Donde quedaron restos del plan anterior (`:pos-data` compartido, `:pos-ui-shared`), están marcados como **reemplazados** o **diferidos**. Las Fases 3–5 siguen vigentes como objetivo de producto; su implementación técnica se rige por `DESKTOP_ROADMAP.md`.

Este documento es el plan de trabajo para llevar el POS de caja a PC (Windows y Lubuntu) **compartiendo Kotlin** con la tablet Android.

La decisión de Fase 0 ya está tomada:

- **Stack:** Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP) Desktop.
- **Android** sigue en producción durante todo el refactor.
- **Desktop** arranca cuando el núcleo compartido ya corre en JVM.
- El calendario es corto; el alcance se recorta por **orden de fases y criterios de salida**, no por un segundo stack.

“KMP” aquí significa: módulos Kotlin compartidos (Android + JVM Desktop), con `expect`/`actual` solo en los bordes del sistema operativo. Retrofit y OkHttp pueden vivir en el target JVM compartido. `commonMain` puro no es un prerrequisito. **Room no se comparte** (decisión del 2026-12-21): Mobile usa Room Android y Desktop, Room JVM, cada uno con su schema.

---

## Cómo usar este documento

1. Completar las casillas de cada fase en orden.
2. No abrir la UI desktop hasta que el núcleo compartido compile y el demo headless de Fase 3 pase.
3. Cada PR de Fase 1–2 debe dejar la tablet cobrando igual que hoy.
4. Las reglas de producto siguen en `mobile/pos/docs/product/`. Este roadmap no inventa reglas de caja.

---

## 1. Foto actual del proyecto

### Escala

| Dato | Valor real |
|------|------------|
| Gradle | Al inicio, un solo módulo `:app` (`mobile/pos`). Al 2026-12-21: `:app`, `:pos-domain` y `:pos-hardware-api` (más `:pos-data-spike`, solo sin commit en la rama desechable `spike/room-kmp`) |
| Código main | ~14.7k LOC Kotlin |
| Tests JVM | 42 archivos, ~3.8k LOC |
| Tests instrumentados | 15 archivos |
| DI | Manual desde `PosApplication` / `MainActivity` (el blueprint menciona `AppContainer`, pero esa clase no existe) |
| ViewModels | Ninguno. `SessionCoordinator` es el único holder de estado extraído *(Trabajo 5: más los holders de `presentation/`)* |
| Room | 2.7.2, schema v21, dos archivos (`pimienta-pos-production.db` / `pimienta-pos-training.db`) |
| HTTP | Retrofit 3 + OkHttp 5 + kotlinx.serialization |
| PIN | BouncyCastle Argon2id (`bcprov-jdk18on`) |
| Target actual | Android nativo (`minSdk 26`). `AGENTS.md` aún dice “not KMP” |

Los docs de arquitectura ya describen `:domain` / `:data` / `:hardware` / `:app`. Esa extracción nunca ocurrió.

### Checklist — qué ya está sano

- [x] Confirmar que el paquete `domain/` no importa `android.*` (hoy: limpio; verificado tras la extracción a `:pos-domain`).
- [x] Conservar como base compartible: `SaleCalculator`, `ShiftCloseCalculator`, `Money`, `OpenAmountName`, `CategoryOrdering` (ya en `:pos-domain`).
- [ ] Conservar contratos de hardware: `BarcodeScanner`, `TicketPrinter`, `CashDrawer`, `PrintTransport`, `EscPosEncoder`, fakes. *Parcial: contratos y encoder en `:pos-hardware-api`; `FakePeripherals` sigue en `:app`.*
- [ ] Conservar el diseño de sync: cola Room + `PosSyncPipeline` + sobres idempotentes. WorkManager solo dispara.
- [ ] Conservar puertos de sesión: `SessionEnvironment`, `SessionCoordinator`, `SessionState`, `DeviceTokenStore`. *Parcial: `DeviceTokenStore` ya está en `:pos-domain`; el resto sigue en `:app`.*
- [ ] Mantener la frontera `data/` sin Compose.

### Checklist — acoplamiento que hay que romper

- [x] `SaleScreen` (756 LOC) y paneles de manager llaman `PosRepository`, `ProvisioningRepository`, `PrintWorker` y `runForegroundSync` con `LocalContext` + `Dispatchers.IO`. *Resuelto en el Trabajo 5: las pantallas solo hablan con holders en `presentation/`.*
- [x] `PosRepository` (683 LOC) concentra auth, ventas, turnos, outbox, impresión, prefs y dashboards. *Ahora es una fachada de ~170 LOC sobre `domain/usecase/` + `PosQueries`.*
- [x] La UI importa entidades Room (`ProductEntity`, `ShiftEntity`, `SaleEntity`, `CashCountAttemptEntity`, …).
- [ ] `PosRepository` lee `PosLocalPreferences(Context)` y `PosDatabaseProvider`.
- [ ] `PosSyncPipeline`, `ProvisioningRepository`, `ForegroundSync` y workers reciben `Context`.
- [ ] `DeviceCredentials` usa Android Keystore AES-GCM.
- [ ] `SyncWorker` / `PrintWorker` son WorkManager.
- [ ] Periféricos Android: USB host, BT RFCOMM, `MainActivity.dispatchKeyEvent`.
- [ ] Updates: `ApkInstaller` + fuentes desconocidas.
- [ ] `TrainingBootstrapImporter` lee assets Android y `org.json`.
- [ ] Tema: `Font.kt` usa `R.font` de Android; `UiFormHelpers` fuerza IME y usa APIs de ventana Android.
- [x] Varios composables importan entidades Room y `PrintWorker` aunque no los usen (imports copiados). Eso hay que limpiar al extraer UDF.

### Arquitectura: docs vs código

**Intención de los docs**

```text
UI → casos de uso de dominio → repositorios → Room / Outbox / adaptadores de hardware
```

**Código de hoy**

```text
Compose screens ──► PosRepository (entidades Room) ──► Outbox / PrintJob
                 └─► ProvisioningRepository / Sync / Context APIs
```

### Checklist — fragilidades a vigilar durante el refactor

- [ ] No reintroducir un segundo `PosDatabaseProvider` sobre el mismo archivo (desincroniza Flows; ver `PosApplication`).
- [ ] Guardar el atajo sandbox de `PinVerifier` (`"1234"` solo si `sandbox`; nunca en paths de producción).
- [x] Quitar entidades Room del estado de UI (p. ej. `CashCountAttemptEntity` en Corte Z).
- [ ] Sacar la orquestación de venta/confirmación/sync de los composables.
- [ ] En desktop: lector en USB-COM, impresora USB o COM; Bluetooth no es el camino principal.
- [ ] Updater de PC separado del APK.

---

## 2. Decisión de Fase 0 (cerrada)

| Pregunta | Decisión |
|----------|----------|
| ¿Hay que abrir sede en PC? | Sí |
| ¿Hay poco calendario? | Sí. Aun así se entrega. |
| ¿Con qué stack? | **KMP + CMP Desktop** |
| ¿Se retrasa el POS de PC a web/admin? | No |
| ¿Se reescribe en Electron / .NET / JavaFX? | No |
| ¿Se congela Android para duplicar lógica? | No. Android sigue recibiendo reglas de caja |
| ¿Qué se recorta si aprieta el calendario? | Chrome de UI desktop, updater pulido y paneles de dispositivos. Nunca outbox, sync, PIN, turno ni ticket |

### Checklist de Fase 0

- [x] Stack: KMP + CMP Desktop.
- [x] Android permanece como caja de producción durante el refactor.
- [x] Desktop comparte dominio, datos, sync, impresión ESC/POS y sesión. *(Matizado el 2026-12-21: se comparten dominio, protocolo de sync, contratos de hardware y ESC/POS. La persistencia ("datos") y la orquestación son por plataforma; ver `DESKTOP_DECISIONS.md`.)*
- [x] Hardware, secretos, scheduler y updater son por plataforma.
- [x] Retrofit/OkHttp se quedan en JVM. Ktor solo si más adelante hace falta un target no-JVM.
- [ ] Comunicar al equipo: no se empieza UI desktop antes de cerrar Fase 2 y el demo headless de Fase 3.

---

## 3. Arquitectura objetivo

> **Actualizado el 2026-12-21: arquitectura híbrida B+C.** La fuente detallada es [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md).

```text
 :app (Android, producción)                      :desktopApp (JVM Desktop)
 Room Android v21, DAOs, runInTransaction,       casos de uso, sync loop, impresión,
 migraciones, casos de uso, PosSyncPipeline      UI Compose Desktop
        │                                              │            │
        │                                              │            ▼
        │                                              │      :desktop-data
        │                                              │      Room JVM, DAOs suspend,
        │                                              │      schema propio
        ▼                                              ▼
   :pos-domain ◄──── :pos-sync-protocol (propuesto) ────► (usado por ambos)
   reglas, Money,    DTOs, DeviceApi, payloads outbox,
   políticas         políticas de sync/sesión
        ▲
   :pos-hardware-api  contratos + EscPosEncoder (usado por ambos)
```

| Módulo | Responsabilidad | Targets | Estado |
|--------|-----------------|---------|--------|
| `:pos-domain` | Modelos, reglas, cálculos, políticas, puertos | Android + JVM (`jvmSharedMain`) | Existe |
| `:pos-hardware-api` | Contratos de hardware, encoder, perfiles ESC/POS | Android + JVM | Existe |
| `:pos-sync-protocol` | DTOs, API, codificador de payloads, políticas de sync, sesión y secuencia, `PinVerifier` | Android + JVM | Propuesto (M2a, M2b, M3) |
| `:app` | APK, UI Android, Room Android, casos de uso, sync pipeline, WorkManager, USB/BT/HID, Keystore | Android | Existe, en producción |
| `:desktop-data` | Room JVM + `BundledSQLiteDriver`, DAOs suspend, schema independiente | JVM | Propuesto (X1) |
| `:desktopApp` | `main()`, casos de uso, sync, impresión, hardware de PC, UI Compose Desktop | JVM Desktop | Propuesto (X2–X6) |

#### Plan anterior (reemplazado; se conserva como referencia histórica)

El diagrama y la tabla siguientes describen el objetivo previo: `:pos-data` con Room compartido y `:pos-ui-shared`. **Ya no son el objetivo.** `:pos-data` quedó descartado y `:pos-ui-shared` quedó diferido al punto de decisión posterior a X6.

```text
                    ┌─────────────────────────────┐
                    │  :desktopApp   CMP window   │
                    │  :app          Android UI   │
                    └──────────────┬──────────────┘
                                   │ UDF state + events
                    ┌──────────────▼──────────────┐
                    │  :pos-ui-shared  (CMP)      │  venta, manager, setup
                    └──────────────┬──────────────┘
                                   │
          ┌────────────────────────┼────────────────────────┐
          ▼                        ▼                        ▼
   :pos-domain              :pos-data                 :pos-hardware-api
   reglas, casos de uso     Room, outbox, sync,       contratos + encoder
   DTOs, Money              repos, HTTP JVM           + perfiles ESC/POS
          │                        │                        │
          └────────────┬───────────┴────────────┬───────────┘
                       ▼                        ▼
              androidMain / :app         desktopMain / :desktopApp
              USB, BT, HID, Keystore,    USB/COM print, serial scanner,
              WorkManager, APK           keyring, coroutine loops, installer
```

### Módulos Gradle (plan anterior, reemplazado)

| Módulo | Responsabilidad | Targets |
|--------|-----------------|---------|
| `:pos-domain` | Modelos, políticas, casos de uso, puertos | `commonMain` (o JVM-common si Room obliga) |
| `:pos-hardware-api` | Contratos, encoder, fakes, burst HID | `commonMain` |
| `:pos-data` | Room, DAOs, repos, outbox, sync, provisioning | Android + JVM |
| `:pos-ui-shared` | Composables UDF-limpios + tokens de tema | Android + JVM (CMP) |
| `:app` | `MainActivity`, USB/BT/HID, Keystore, WorkManager, APK | Android |
| `:desktopApp` | `main()`, ventana CMP, COM/USB desktop, keyring, loops | JVM Desktop |

Nombres de paquete actuales (`io.github.alexistrejo.pimienta.pos…`) se conservan.

### Checklist de arquitectura

- [x] `:pos-domain` no depende de Android, Room, HTTP ni Compose (su única dependencia externa es `kotlinx-serialization-json`).
- [ ] ~~`:pos-data` implementa puertos de dominio y no conoce pantallas.~~ *Reemplazado (2026-12-21): no habrá `:pos-data` compartido. La persistencia queda en `:app` (Mobile) y en `:desktop-data` (Desktop).*
- [ ] `:pos-sync-protocol` no depende de Room, entidades, Android ni Compose. *Propuesto; el módulo no existe.*
- [ ] UI (Android o Desktop) no abre Room, no llama Device API y no instancia workers. *Parcial: la UI ya no usa entidades Room, pero sigue creando `ProvisioningRepository` (Device API) y llamando `PosRepository` desde composables.*
- [ ] Hardware de plataforma implementa los contratos de `:pos-hardware-api`. *Parcial: contratos en el módulo; implementaciones USB/BT/HID siguen en `:app`.*
- [x] Un solo `PosDatabaseProvider` por proceso y por archivo DB, en Android. *Solo Android: el provider sigue exigiendo `Context` y `RuntimeModeStore`. `PosDatabaseFactory` es inyectable, pero no hay implementación JVM.*

---

## 4. Cómo refactorizar la app Android actual

El refactor es **behavior-preserving**. La tablet sigue cobrando. Primero se ordena el monolito; después se extraen módulos Gradle; al final entra KMP.

### 4.1 Puertos que ya existen o faltan

| Puerto | Hoy | Destino |
|--------|-----|---------|
| `DeviceTokenStore` | Puerto en `:pos-domain` + `DeviceCredentials` Android (Keystore) | Implementación desktop (no existe aún) |
| `SessionEnvironment` | Ya inyectable | Implementaciones Android y Desktop |
| `LocalSettings` | `PosLocalPreferences` + flags en `PosRepository` | Interfaz; Android = SharedPreferences; Desktop = archivo/prefs |
| `RuntimeModeStore` | SharedPreferences + `BuildConfig` | Puerto; default desktop = PRODUCTION en release |
| `TaskScheduler` | `SyncWorker` / `PrintWorker.enqueue` | Android = WorkManager; Desktop = loop de corrutinas |
| `DatabaseFactory` | `PosDatabase.create(Context, name)` | Android = Room+Context; Desktop = Room JVM + path |
| `AssetReader` | `TrainingBootstrapImporter(Context)` | Classpath / CMP resources |
| `HttpClientFactory` | `DeviceApiFactory` (ya sin Context) | Reutilizar en JVM |
| `Clock` / `DeviceId` | `System.currentTimeMillis()` / UUID inline | Suficiente en JVM; extraer solo si los tests lo piden |

### 4.2 Partir `PosRepository`

Casos de uso (escrituras + invariantes). *Hecho en `:app` → `domain/usecase/` (Trabajo 4). Persisten en Room vía `PosLocalStore`; sus reglas puras viven en `:pos-domain` con tests JVM. Por la decisión del 2026-12-21 se quedan en `:app` de forma permanente.*

- [x] `AuthenticateUser`
- [x] `OpenShift`
- [x] `ConfirmSale` (reglas: `SaleConfirmationRules.validateLines` / `amounts`)
- [x] `CancelCashSale` (reglas: `SaleCancellationRules`)
- [x] `ApplySaleDiscount` → `SaleConfirmationRules.resolveDiscount` + `SaleDiscountDraft` (ya en `:pos-domain`, sobre `LocalUser`). La UI todavía arma el borrador.
- [x] `RecordCashWithdrawal` (reglas: `CashWithdrawalRules`, `Folios.withdrawal`)
- [x] `RecordWaste` / `RecordRestock` → `RecordInventoryMovement` con `InventoryMovementKind` (hoy sin llamadores en UI)
- [x] `SubmitCashCount`
- [x] `RejectCashCount`
- [x] `ApproveShiftClose` (reglas: `ShiftCloseRules`)
- [x] `RequestTicketReprint` / `reprintLatestTicket` (`RequestTicketReprint.latestTicket()`)
- [x] `CreateTrainingProduct` / `UpdateTrainingProduct`

Consultas (solo lectura, sobre DTOs). *Hecho en `PosQueries`.*

- [x] Catálogo, usuarios, política, estado de sync, turno activo
- [x] Corte Z, sangrías (`WithdrawalDetail` sobre DTOs), historial, conteos, print jobs pendientes. *Se eliminaron de la fachada lecturas sin llamadores (`shiftTotals`, `withdrawals`, `withdrawalTotal`, `linesForSale`, movimientos de inventario, `expectedCash`).*
- [x] Dashboard del día

Prefs locales salen de `PosRepository` hacia `LocalSettings`.

### 4.3 DTOs de UI (sustituyen entidades Room)

- [x] `LocalUser`
- [x] `Product`
- [x] `Shift`
- [x] `Sale` / `SaleLine`
- [x] `CashCountAttempt`
- [x] `CashWithdrawal`
- [x] `DeviceInfo`
- [x] `PrintJobSummary`
- [x] `PosPolicy`
- [x] `SyncStatus`

Los mappers viven en `data/local/EntityMappers.kt` de `:app` y ahí se quedan (antes se planeaba moverlos a `:pos-data`, ya descartado). Dominio y UI no importan `data.local.entity`. *Cumplido para `ui/`, `app/` (sesión) y `MainActivity`; también `ProvisioningRepository.createProduct/updateProduct` devuelven `Product`.*

### 4.4 UDF por pantalla

Patrón: `StateFlow<UiState>` + `onEvent`. Puede ser holder propio; Jetpack ViewModel es opcional en Android y no existe igual en Desktop.

| Holder | Pantallas hoy | Eventos clave |
|--------|---------------|---------------|
| `SessionCoordinator` (ya existe) | Root, enrollment, modo, update banner | enroll, sync, training, update |
| `SaleHolder` | `SaleScreen`, catálogo, carrito, checkout | scan, add, pay, discount, reprint |
| `ShiftCloseHolder` | `ZClosePanel` | submit count, reject, approve |
| `ManagerHolder` | dashboard, history, withdrawals, products | reprint, cancel, waste/restock |
| `DevicesHolder` | `DevicesPanel`, `StatusPanel` | test print, drain, sync ahora |
| `SetupHolder` | enrollment, runtime mode, config | rename device, kitchen filter |

*Hecho en el Trabajo 5 (`:app` → `presentation/`), salvo que enrollment y runtime mode siguen en `SessionCoordinator`; `SetupHolder` cubre Configuración.*

### 4.5 Mapa de archivos → módulo (estado final)

#### `:pos-domain`

- [x] `SaleCalculator`, `ShiftCloseCalculator`, `Money`, `OpenAmountName`, `CategoryOrdering`
- [x] `HighSaleWarning`, `UnusualChangeWarning`, `SaleTicketPolicy`, `TrainingModePolicy`, `WithdrawalLabels` *(en `:pos-domain`; en `:app` solo quedan los adaptadores `SaleTicketPolicy` sobre `ProductEntity` y `TrainingModePolicy.isEnrolled(provider)`).*
- [x] `CartLine`, `PaymentMethod` (extraídos a `:pos-domain`; `ShiftTotals`, `DashboardSummary`, `TopProductSummary`, `SaleDiscountDraft` y `WithdrawalDetail` también).
- [ ] Casos de uso y puertos de repositorio. *Parcial: las reglas puras de cada caso de uso ya están en `:pos-domain` (`SaleConfirmationRules`, `ShiftOperationRules.kt`); las clases de caso de uso siguen en `:app` porque escriben en Room. Faltan los puertos de repositorio.*
- [ ] `PinVerifier` puede quedar aquí o en data; no debe depender de Android (hoy ya es Java puro + BouncyCastle)

#### `:pos-hardware-api`

- [ ] `HardwareContracts.kt`, `EscPosEncoder`, `FakePeripherals` *(parcial: los dos primeros ya están; `FakePeripherals` sigue en `:app`)*
- [ ] `HidScanBurstHelper`, `HidKeySource` (si no dependen de `KeyEvent`)
- [ ] `MultiplexBarcodeScanner`, labels de presentación que no usen Android
- [x] `PrinterProfiles` (extraído de `FakePeripherals`)
- [ ] `PrinterRoute` / `choosePrinterRoute` si son reglas puras

#### ~~`:pos-data`~~ → `:pos-sync-protocol` (actualizado el 2026-12-21)

`:pos-data` quedó descartado. Room, `PosDatabase`, `Migrations`, DAOs, entidades, `PosSyncPipeline`, `ProvisioningRepository`, `PrintJobProcessor` y `CatalogMappings` **se quedan en `:app`**. Al protocolo compartido solo pasan las piezas puras:

- [ ] M2a: `DeviceSequenceClock`, `DeviceSessionPolicy`, `PosSyncErrorPolicy`, `PosApiUserMessages`, `ProductEdit`
- [ ] M2b: `ApiModels`, `DeviceApi`, `DeviceApiFactory`, `TraceIdInterceptor`, `PinVerifier`
- [ ] M3: codificador de payloads con tipos neutrales; `OutboxPayloadBuilder` de `:app` conserva su firma y delega

#### `:desktop-data` (nuevo, propuesto)

- [ ] Room JVM + `BundledSQLiteDriver`, DAOs suspend, schema v1 propio exportado, runner transaccional, reset de capacitación (X1)

#### `:app` (Android)

- [ ] `MainActivity`, `PosApplication`, `AndroidSessionEnvironment`
- [ ] `DeviceCredentials`, `PosLocalPreferences`, `RuntimeMode` Android
- [ ] `SyncWorker`, `PrintWorker`, `ForegroundSync` como adaptadores de `TaskScheduler`
- [ ] USB / Bluetooth / HID: `Usb*`, `Bluetooth*`, `HidKeyboardBarcodeScanner`, `PrinterFactory`, registries
- [ ] Update APK: `Apk*`, `PosAppUpdater`, release check Android
- [ ] `UiFormHelpers` partes IME / insets
- [ ] `Font.kt` mientras use `R.font`

#### `:desktopApp` (nuevo)

- [ ] Entry `main()`, ventana, menú nativo, atajos de teclado
- [ ] `DesktopSessionEnvironment`
- [ ] Casos de uso de Desktop sobre reglas de `:pos-domain` (X2, X3)
- [ ] Paths de disco para las bases de `:desktop-data`
- [ ] Token store + prefs de archivo
- [ ] Loop sync/print
- [ ] `SerialPrintTransport` / USB raw / COM Bluetooth
- [ ] Scanner USB-COM (Shawty S0024 en modo serial)
- [ ] Updater / empaquetado MSI, zip portable, deb

#### `:pos-ui-shared` (diferido: punto de decisión después de X6)

- [ ] Venta, catálogo, carrito, checkout, manager, setup — sin `android.*` ni `R.*`
- [ ] Tema y tokens alineados con `pimienta-pos-ui`
- [ ] Fuentes vía CMP resources (no `R.font`)

### Checklist de refactor Android (orden de PRs)

1. [x] Introducir puertos `LocalSettings`, `TaskScheduler`, `DatabaseFactory` sin cambiar comportamiento.
2. [x] Inyectar `PosSyncPipeline` y `ProvisioningRepository` sin `Context` en el constructor primario. *`PosDatabaseProvider(modes, databaseFactory)` tampoco exige `Context`; los constructores de conveniencia Android conservan `Context`.*
3. [x] Mapear entidades → DTOs en el borde de `PosRepository`.
4. [x] Extraer casos de uso; `PosRepository` queda como fachada temporal.
5. [x] Crear holders UDF; `SaleScreen` y Corte Z dejan de orquestar IO.
6. [x] Quitar `PrintWorker.enqueue(context)` de composables; el holder pide al scheduler.
7. [x] Tests JVM de `ConfirmSale`, turno, outbox y PIN **sin** `androidTest`. *Reglas en `:pos-domain` (`SaleConfirmationRulesTest`, `ShiftOperationRulesTest`), `PinVerifierTest` y `OutboxPayloadBuilderTest` en `:app`.*
8. [ ] Extraer módulos Gradle. *Movido a Fase 2.* Android app sigue siendo el único binario de producción en esta etapa.
9. [ ] Borrar la fachada `PosRepository` cuando la UI ya hable con casos de uso / holders. *Movido a Fase 2. Desde el 2026-12-21 queda fuera del roadmap vigente: la fachada se conserva porque Desktop no la necesita borrada.*
10. [ ] Actualizar `mobile/pos/AGENTS.md` y el blueprint: el POS deja de ser “Android only”. *Blueprint hecho; `AGENTS.md` movido a Fase 2.*

### Criterio de salida del refactor Android

- [x] La tablet abre turno, vende, imprime, sincroniza y cierra igual que antes. *Validado manualmente por Alexis (producción y capacitación).*
- [x] Ningún composable de venta/manager importa Room entities ni `Context` para reglas de negocio. *`LocalContext` solo para hardware, updater de APK y estado de impresora.*
- [x] Tests JVM cubren venta, turno y outbox.
- [ ] El APK de producción se puede seguir publicando. *`:app:assembleDebug` OK; build release no verificado en esta fase.*

**Estado: Fase 1 cerrada (2026-12-19).** *(Actualización del 2026-12-21: el `AccessHolder` quedó hecho en la Etapa A, ver la sección 10. Siguen pendientes los instrumentados y la validación del release.)* Pendientes que se trasladan a la Fase 2: `AccessHolder` para la pantalla de apertura de turno (`Access` en `MainActivity`, todavía llama a `PosRepository` y al scheduler), borrar la fachada `PosRepository`, `AGENTS.md`, y la validación de build release y de los 15 archivos de `androidTest`.

---

## 5. Cómo hacer después la parte desktop

> **Actualizado el 2026-12-21.** Con la arquitectura B+C, Desktop **no reimplementa reglas** de venta, turno, outbox ni PIN: usa `:pos-domain` y `:pos-sync-protocol`. **Sí tiene su propia orquestación** (casos de uso, loop de sync, procesador de impresión) sobre su propia persistencia (`:desktop-data`), protegida contra la deriva con las fixtures golden del protocolo y los invariantes escritos (`DESKTOP_ARCHITECTURE.md` §7).

Desktop aporta:

1. Un host CMP (`:desktopApp`).
2. Persistencia propia (`:desktop-data`) y adaptadores JVM de secretos, scheduler y hardware.
3. Casos de uso y sync propios, sobre reglas y protocolo compartidos.
4. Layout de monitor, teclado y ratón. Compartir holders con Mobile queda diferido.
5. Empaquetado e instalación en la PC de sede.

### 5.1 Runtime JVM

- [ ] Un proceso, una instancia Room por archivo DB.
- [ ] Directorio de datos: `%APPDATA%/PimientaPOS` en Windows; `~/.local/share/pimienta-pos` en Lubuntu.
- [ ] Misma pareja production/training.
- [ ] Sync y print en loops de corrutinas mientras la ventana está abierta (el POS de caja permanece abierto).
- [ ] Al arrancar, drenar outbox e impresiones pendientes, igual que WorkManager hoy.

### 5.2 Hardware de PC

Hardware de producción ya validado en tablet:

| Pieza | Android hoy | PC |
|-------|-------------|----|
| Impresora POS-5890A, ESC/POS, 58 mm | USB bulk; BT RFCOMM si la tablet carga | **USB** (spooler RAW o libusb/jSerialComm según SO). Si el SO expone COM, tratarlo como serial. TCP no aplica a este modelo |
| Lector Shawty S0024 | USB-HID; BT teclado al cargar | **USB-COM / Virtual COM** (código de config del manual). Evita pelear el foco con el teclado |
| Cajón RJ11 | Pulso ESC/POS | Mismo pulso por el transporte de la impresora |
| Scanner HID | `dispatchKeyEvent` | Plan B: `onKeyEvent` CMP si el lector queda en HID |

### 5.3 UI desktop

- [ ] Misma pantalla dividida: catálogo + carrito + cobro.
- [ ] Teclado: Enter confirma, Esc cierra diálogos, atajos de efectivo exacto / reimpresión.
- [ ] `DevicesPanel` / `StatusPanel` pueden ser específicos de plataforma (puertos COM, USB desktop).
- [ ] Tema oscuro y tokens Pimienta, fuentes Manrope / Work Sans empaquetadas en CMP.

### 5.4 Fuera del MVP desktop

- [ ] Bluetooth como camino principal (el PC no tiene el problema USB-C host vs carga de la tablet).
- [ ] Self-update tipo store. El primer entrega puede ser instalador manual.
- [ ] iOS / web POS.
- [ ] Migrar HTTP a Ktor.

### Criterio de salida desktop operativo

- [ ] Enrolar PC contra Device API.
- [ ] Abrir turno, vender offline, imprimir ticket ESC/POS, encolar outbox.
- [ ] Recuperar red y sincronizar sin duplicar venta.
- [ ] Corte Z + PIN manager.
- [ ] Un turno de cajero E2E en hardware real de la nueva sede (Windows o Lubuntu).

---

## 6. Fases, alcance y checklists

Orden fijo:

```text
Fase 0 decisión
    → Fase 1 refactor Android (límites reales)
        → Fase 2 módulos KMP + core JVM
            → Fase 3 adaptadores desktop + demo headless
                → Fase 4 UI CMP Desktop
                    → Fase 5 empaquetado y sede PC
```

---

### Fase 1 — Refactor Android (sin desktop todavía)

**Objetivo.** Hacer cumplibles los límites que los docs ya describen, con el APK actual.

**Alcance**

- Puertos, DTOs, casos de uso, holders UDF.
- UI de venta y manager deja de hablar con Room/Context.
- Tests JVM de reglas operativas.
- Comportamiento de tablet intacto.

**Fuera de alcance**

- Plugins KMP, ventana desktop, jSerialComm, MSI.
- Rediseño visual.
- Cambios de contrato Device API.

#### Checklist Fase 1

- [x] `LocalSettings` + `TaskScheduler` + `DatabaseFactory` cableados en `PosApplication` / `MainActivity`.
- [x] `PosSyncPipeline(provider, session, provisioning, appVersionName)` sin `Context` en el constructor primario. *`PosDatabaseProvider(modes, databaseFactory)` ya no exige `Context`.*
- [x] `ProvisioningRepository(provider, session, deviceConfig, onCancelSync, isDebug, appVersionName)` sin `Context` en el constructor primario; `DeviceConfigStore` inyectado; sin valores por defecto de `BuildConfig`. *`TaskScheduler` inyectado en lugar de `onCancelSync`; la normalización de `pendingDeviceName` vive en el repositorio y tiene tests.*
- [x] `runForegroundSync` deja de ser llamado desde UI; lo invoca el holder vía scheduler/pipeline. *Desde `ui/` (salvo apertura de turno y updater): los holders lo piden por `RemoteOperations.syncNow()`; `AndroidRemoteOperations` lo implementa.*
- [x] Fachada temporal sobre `PosRepository` que expone DTOs, no `*Entity`.
- [x] Casos de uso de la lista 4.2 extraídos y cubiertos por tests JVM. *Reglas en `:pos-domain` (`SaleConfirmationRulesTest`, `ShiftOperationRulesTest`). La parte transaccional (Room) queda para instrumentados, porque `:app` no tiene Robolectric; se trata en Fase 2.*
- [x] `SaleHolder` posee carrito, pago, scan, confirmación, reprint.
- [x] `ShiftCloseHolder` posee conteo ciego, rechazo y aprobación.
- [x] Holders de manager y devices no usan `LocalContext` para reglas. *`DevicesPanel` conserva `LocalContext` solo para USB/Bluetooth; `StatusPanel` para el updater de APK.*
- [x] `SessionDataSource` / `SessionCoordinator` pasan a DTOs o siguen detrás de un mapper, sin filtrar Room a pantallas nuevas.
- [x] Limpiar imports muertos (`PrintWorker` en `PosButton`, `Numpad`, etc.).
- [x] `PinVerifier` sandbox `"1234"` solo con flag de modo capacitación. *Verificado en `AuthenticateUser` (`store.mode == RuntimeMode.SANDBOX`) y cubierto en `PinVerifierTest`.*
- [x] APK de debug/tablet: venta, sync, print, capacitación, Corte Z. *Validado manualmente por Alexis; release no verificado.*
- [x] Docs: anotar en blueprint que la extracción de módulos empieza en Fase 2.

**Criterio de salida.** Tablet en producción sin regresiones; tests JVM de venta/turno/outbox en verde; UI de caja ya es UDF. *Cumplido (2026-12-19); ver estado arriba.*

---

### Fase 2 — Extraer módulos KMP y compilar el core para JVM

> **Redefinida el 2026-12-21.** La Fase 2 ya no mueve Room ni datos a un módulo compartido. Su versión vigente son las etapas **M0–M3** de [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md): documentación, fixtures golden del protocolo y `:pos-sync-protocol`. El alcance y el checklist siguientes son del plan original; los puntos de Room, `:pos-data` y el importador de capacitación quedan **reemplazados** (Mobile conserva su persistencia; Desktop tendrá la suya).

**Objetivo (original).** El mismo código de dominio/datos/contratos de hardware compile para **Android y Desktop JVM**.

**Objetivo vigente.** Dominio, protocolo de sync y contratos de hardware compilan para Android y JVM. La persistencia de cada plataforma es independiente.

**Alcance**

- Plugins KMP + CMP en `mobile/pos`.
- Módulos `:pos-domain`, `:pos-hardware-api`, `:pos-data`. *(Vigente: `:pos-sync-protocol` en lugar de `:pos-data`.)*
- ~~Room multiplatform (ya hay Room 2.7.2) con driver Android en `:app`.~~ *Reemplazado: Room no se comparte.*
- `:app` pasa a depender de esos módulos; sigue siendo el APK.
- CI (o al menos el Makefile/Gradle local) construye `assembleDebug` y, en esta fase, un target JVM de tests compartidos.

**Fuera de alcance**

- UI CMP compartida completa (puede empezar el módulo vacío o solo tema).
- Drivers USB/COM de PC.
- Instalador.

#### Checklist Fase 2

- [x] `settings.gradle.kts` incluye los módulos nuevos (`:pos-domain`, `:pos-hardware-api`).
- [x] `libs.versions.toml` declara plugins KMP / serialization compatibles con Kotlin 2.2.10 y AGP 9.3.2. *CMP no se añadió (fuera de alcance de Fase 2 real).*
- [x] `:pos-domain` sin dependencias Android.
- [x] `:pos-hardware-api` sin `android.*`.
- [ ] ~~`:pos-data` con source sets Android + JVM; Room schema y migraciones v1→v21 intactos.~~ *Reemplazado: Room se queda en `:app`. El schema v21 está protegido por `RoomSchemaBaselineTest` y `PosV21FixtureTest` (Stage B).*
- [ ] ~~`PosDatabase` deja de llamar `Room.databaseBuilder(context, …)` en código común.~~ *Reemplazado: no hay código común de Room.*
- [ ] ~~`TrainingBootstrapImporter` lee bytes inyectados y deja `org.json`.~~ *Reemplazado en Mobile. Desktop tendrá su propio importador de capacitación si lo necesita.*
- [ ] ~~Asset `pos-training-bootstrap.json` como recurso de classpath compartido.~~ *Por decidir en Desktop (X1/X6); Mobile no cambia.*
- [ ] M1: fixtures golden del protocolo actual (autorizada).
- [ ] M2a, M2b: `:pos-sync-protocol` con políticas puras, DTOs y API (no autorizadas).
- [ ] M3: codificador de payloads compartido, JSON idéntico byte por byte (no autorizada).
- [ ] BouncyCastle, OkHttp, Retrofit y kotlinx.serialization resuelven en JVM.
- [ ] Tests JVM existentes del core corren en el módulo compartido, no solo en `:app`. *Parcial: Money, Sale/ShiftClose, OpenAmountName, CategoryOrdering, CartLine y EscPosEncoder ya corren en módulos compartidos; los tests de `PosRepository`/sync siguen en `:app`.*
- [ ] `:app` sigue publicable; `make run` / Waydroid siguen siendo el flujo Android en Linux. *Pendiente de validar en dispositivo: `:app:assembleDebug` pasa; instrumentados no ejecutados.*
- [ ] Actualizar `AGENTS.md`: el repo ahora es KMP en el core, UI Android todavía nativa.

**Criterio de salida (original, reemplazado).** `./gradlew :pos-domain:jvmTest :pos-data:jvmTest` (o equivalente) en verde, APK Android igual de funcional.

**Criterio de salida vigente.** `./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :pos-sync-protocol:jvmTest :app:test` en verde, los golden del protocolo idénticos y el APK Android, debug y release, igual de funcional.

---

### Fase 3 — Adaptadores desktop y demo headless

**Objetivo.** En Windows y Lubuntu, sin UI de caja todavía: confirmar una venta ficticia, persistir outbox, sincronizar y producir bytes ESC/POS.

**Alcance**

- Módulo `:desktopApp` mínimo (puede ser `main()` de consola).
- Room JVM + dos archivos DB.
- `DesktopTokenStore` + prefs.
- Loops de sync e impresión.
- Transporte de impresora USB/COM.
- Lector serial Shawty.
- Fakes para CI sin hardware.

**Fuera de alcance**

- Pantalla de venta pulida.
- Instalador firmado.
- Bluetooth desktop como requisito.

#### Checklist Fase 3

- [ ] `:desktop-data` (X1) crea `pimienta-pos-production.db` y `pimienta-pos-training.db` en el directorio de datos del SO, con su propio schema.
- [ ] Una sola instancia Room por archivo; invalidación correcta de Flows.
- [ ] `DesktopTokenStore` cifra tokens (DPAPI / libsecret / archivo cifrado con clave de SO).
- [ ] `DesktopLocalSettings` + `RuntimeModeStore`.
- [ ] `DesktopTaskScheduler`: loop de outbox y loop de `PrintJobProcessor`.
- [ ] Enrolamiento desktop contra Device API (mismo contrato que la tablet).
- [ ] `UsbRawPrintTransport` y/o `SerialPrintTransport` implementan `PrintTransport`.
- [ ] Perfil `PrinterProfiles.pos5890A` reutilizado; code page CP850.
- [ ] Impresión de prueba desde el demo (ticket + pulso de cajón si el hardware está).
- [ ] Shawty en modo USB-COM; `SerialBarcodeScanner` emite `BarcodeRead` con `ScannerSource.USB_SERIAL`.
- [ ] Fallback HID documentado, no bloqueante para el demo.
- [ ] Demo headless: bootstrap capacitación → confirmar venta → fila outbox → sync (si hay red) → bytes de ticket.
- [ ] El mismo demo corre en Windows y en Lubuntu.
- [ ] Tests con `FakeTicketPrinter` + `FakeBarcodeScanner` sin hardware.

**Criterio de salida.** El demo headless cierra el ciclo local de caja en ambos SO.

---

### Fase 4 — Shell Compose Multiplatform Desktop

**Objetivo.** Caja usable en PC: enrollment, venta, manager, estado, capacitación.

**Alcance**

- Ventana CMP, tema compartido, holders de Fase 1.
- Compartir composables UDF-limpios.
- Paneles de dispositivos adaptados a COM/USB desktop.
- Flujo de sede: abrir app → enroll o login PIN → turno → ventas → Corte Z.

**Fuera de alcance**

- Store / auto-update sofisticado.
- Paridad pixel-perfect con la tablet en vertical.
- Reescritura de reglas de catálogo o pagos.

#### Checklist Fase 4

- [ ] `main()` abre ventana; cierre de ventana no pierde outbox ni print jobs (ya están en Room).
- [ ] `:pos-ui-shared` (o desktop que reutiliza pantallas) sin `R.font` ni `LocalContext` de reglas.
- [ ] Fuentes Manrope / Work Sans en recursos CMP.
- [ ] `DesktopSessionEnvironment` implementa enrollment, training, sync y check de update.
- [ ] Pantalla de venta: catálogo, scan continuo, carrito, efectivo, tarjeta externa, monto abierto, barcode pendiente, descuento con PIN.
- [ ] Manager: dashboard, historial, reimpresión, cancelación efectivo, mermas/reposiciones, sangría, Corte Z.
- [ ] Setup: modo capacitación, configuración local, nombre de dispositivo.
- [ ] Estado: sync, cola de impresión, puertos de impresora/lector.
- [ ] Atajos de teclado de caja.
- [ ] Modo oscuro por defecto, tokens Pimienta.
- [ ] Layout de monitor ancho (no copiar el panel portrait de tablet salvo que haga falta).
- [ ] Tests de holder (JVM) para venta y cierre en desktop.
- [ ] Smoke test manual: un turno completo con fakes; después con impresora y lector reales.

**Criterio de salida.** Un cajero puede operar un turno offline en la PC con fakes, y el mismo flujo imprime y lee códigos con el hardware de sede.

---

### Fase 5 — Empaquetado y apertura de sede PC

**Objetivo.** Instalar el POS en la PC de caja y operarlo como dispositivo enrolado, igual que una tablet.

**Alcance**

- Artefacto instalable por SO.
- Runbook de hardware (impresora, lector COM, cajón).
- Enrolamiento de esa PC en la web central.
- Checklist de apertura de turno el día 1.

**Fuera de alcance**

- Segunda reescritura de sync.
- App de administración nueva (la web central ya existe).

#### Checklist Fase 5

- [ ] Build release Windows: MSI o zip portable + JRE embebido si hace falta.
- [ ] Build release Lubuntu: deb o AppImage/zip + JRE.
- [ ] Icono, nombre de app, datos en el directorio de usuario, no junto al binario.
- [ ] Updater: al menos “hay versión nueva” + descarga; instalación puede ser manual en el primer corte.
- [ ] Runbook: poner Shawty en USB-COM, instalar impresora POS-5890A, probar CP850 con `áéíóúüñ`.
- [ ] Enrolar la PC; código visible estable para folios.
- [ ] Capacitación en esa PC antes de producción.
- [ ] Turno E2E en hardware real: fondo, ventas, sangría, conteo ciego, PIN manager, ticket, sync.
- [ ] Verificar que una tablet y la PC de la misma sede no mezclan bases locales (cada dispositivo, su outbox).
- [ ] Actualizar `mobile/pos/docs` (cliente, hardware, entorno) con el camino desktop.

**Criterio de salida.** La sede PC cobra un turno real con el mismo Device API y las mismas invariantes que la tablet.

---

## 7. Checklist maestro por área

### Dominio y casos de uso

- [ ] Totales, descuento, cambio y Corte Z solo en dominio.
- [ ] Confirmar venta = transacción local: venta + líneas + pago + movimientos + outbox + print job.
- [ ] Folio y UUID no se reutilizan.
- [ ] PIN manager no cambia la sesión del cajero.
- [ ] Cortesía / cancelación / sangría respetan las reglas de producto.

### Datos, outbox y sync

- [ ] UI lee solo almacenamiento local.
- [ ] Un drenador de outbox por dispositivo.
- [ ] Idempotencia por `eventId`.
- [ ] `401/403` detiene sync y pide reenrollment.
- [ ] Capacitación no sincroniza a producción.
- [ ] `clean` local rechazado si hay pendientes.

### Hardware

- [ ] Encoder y perfiles compartidos.
- [ ] Transporte sustituible por plataforma.
- [ ] Fallo de impresora no revierte cobro.
- [ ] Reimpresión = duplicado, no venta nueva.
- [ ] Lector entrega códigos completos; el catálogo se resuelve después.

### UI

- [x] Holders UDF en venta, cierre, manager, devices, setup.
- [ ] Sin red desde composables. *Parcial: venta, manager, devices y configuración ya no; quedan apertura de turno (`Access` en `MainActivity`) y el updater de APK.*
- [ ] Doble confirmación bloqueada mientras el cobro local corre.
- [ ] Desktop y tablet pueden divergir en layout; no en reglas.

### Desktop host

- [ ] Persistencia en `:desktop-data`; secretos, scheduler, USB/COM y updater en `:desktopApp`.
- [ ] Demo headless antes de UI.
- [ ] Instalador y runbook antes del día de sede.

### Docs y convenciones

- [ ] `AGENTS.md` de POS describe KMP + CMP.
- [ ] Blueprint deja de decir “no extraer módulos” cuando Fase 2 exista.
- [ ] Hardware doc: modo USB-COM del Shawty y transporte de impresora en PC.
- [ ] Comentarios cortos en inglés en Kotlin nuevo, como pide el POS.

---

## 8. Riesgos del camino elegido y cómo se cubren

| Riesgo | Mitigación en este roadmap |
|--------|----------------------------|
| Romper cobro en tablets | Fase 1–2 behavior-preserving; APK sigue publicable |
| Arrancar UI desktop sobre monolito Android | Prohibido: Fase 4 exige Fase 2 + demo Fase 3 |
| Room/Flows duplicados | Un provider por proceso; misma regla que `PosApplication` |
| Lector HID robando foco en PC | Shawty en USB-COM |
| Impresora distinta en PC | Mismo ESC/POS; cambia solo `PrintTransport` |
| Secretos en disco | Token store de SO; nunca tokens en claro en prefs |
| Deriva de reglas entre tablet y PC | Reglas una sola vez en `:pos-domain`; protocolo una sola vez en `:pos-sync-protocol` |
| Deriva de la orquestación duplicada (casos de uso y sync de Desktop) | Fixtures golden del protocolo (M1) validadas en ambas plataformas, e invariantes escritos y probados en cada una (`DESKTOP_ARCHITECTURE.md` §7) |
| Romper Mobile por compatibilidad con Room JVM | Prohibido por decisión: Mobile conserva DAOs, transacciones y schema v21 (`DESKTOP_DECISIONS.md`, DEC-004) |
| Calendario corto | Recortar pulido de UI/updater; no recortar outbox, PIN, turno ni ticket |

---

## 9. Siguiente paso concreto

> **Actualizado el 2026-12-21.**

- **Autorizado:** M0 (revisión de la documentación) y M1 (fixtures golden del JSON actual de cada payload del outbox y del envelope; solo tests y fixtures, sin cambios de producción). Detalle en [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md).
- **Después de M1:** detenerse y presentar resultados para revisión.
- **No autorizado:** M2a, M2b, M3 y X1–X6.
- **Bloqueo externo:** confirmar que el backend permite enrolar Desktop como dispositivo independiente de la sede, con su propio `publicId` y su propia secuencia. Bloquea X4.
- **Pendiente de dispositivo:** los tests instrumentados (incluidos `ShiftOpeningComposeTest` y `PosV21FixtureInstrumentedTest`) y la validación del build release.

Instrucciones operativas completas en [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md).

---

## 10. Registro de avance

Este registro documenta lo ejecutado sobre el código en `mobile/pos/`. Para evitar confusión con las Fases 0–5 de la sección 6, aquí se usa la palabra **Trabajo**: los Trabajos 1–3 son bloques de trabajo ejecutados en sesiones previas y no corresponden 1 a 1 con las fases de la sección 6.

| Trabajo | Alcance | Relación con la sección 6 |
|-----------------|---------|---------------------------|
| Trabajo 1 — Dominio KMP | Crear `:pos-domain`, extraer lógica pura y migrar sus tests JVM | Fase 2 (parcial) y sección 4.5 `:pos-domain` |
| Trabajo 2 — Puertos y contratos | Separar contratos Android-agnósticos; crear `:pos-hardware-api` | Fase 1 puntos 1–2 y sección 4.5 `:pos-hardware-api` |
| Trabajo 3 — Infraestructura de datos | Quitar `Context` de sync/provisioning; preparar factory de Room sin tocar schema | Fase 1 puntos 1–2 y preparación de Fase 2 (`:pos-data` aún no creado) |

### Trabajo 1 — Dominio KMP (completado)

- Nuevo módulo `:pos-domain` (Kotlin Multiplatform, targets Android + JVM, source set compartido `jvmSharedMain`).
- Movidos sin cambiar reglas: `Money`, `SaleCalculator`, `ShiftCloseCalculator`, `OpenAmountName`, `CategoryOrdering`, `CartLine` / `SaleLineType`, `PaymentMethod`, `ShiftTotals`, `DashboardSummary`, `TopProductSummary`.
- Tests JVM migrados a `:pos-domain` (`MoneyTest`, `SaleCalculatorTest`, `ShiftCloseCalculatorTest`, `OpenAmountNameTest`, `CategoryOrderingTest`, `CartLineTest`).
- `PosRepository` no se dividió en este trabajo; solo se quitaron las declaraciones movidas.
- Validación: `:pos-domain:jvmTest` → 41 tests, 0 fallos.

### Trabajo 2 — Puertos y contratos (completado con excepciones)

- Nuevo módulo `:pos-hardware-api` (KMP, depende de `:pos-domain` y coroutines).
- Movidos: `HardwareContracts.kt` (`BarcodeScanner`, `TicketPrinter`, `CashDrawer`, `PrintTransport`), `EscPosEncoder`, `PrinterProfiles` (extraído de `FakePeripherals`), y su test `EscPosEncoderTest` (7 tests).
- Puertos nuevos en `:pos-domain`: `LocalSettings`, `DeviceConfigStore`, `DeviceTokenStore` (movido desde `:app`), `RuntimeMode`.
- Validación: `:pos-hardware-api:jvmTest` → 7 tests, 0 fallos.
- Excepciones: `FakePeripherals` sigue en `:app`; `SessionEnvironment`, `SessionState`, `DeviceCredentials` (Keystore) y USB/BT/HID siguen Android-only.

### Trabajo 3 — Infraestructura de datos (completado de forma incremental)

- `PosRepository` recibe `LocalSettings` por constructor; `PosLocalPreferences` implementa el puerto en `:app`.
- `PosDatabaseProvider` usa una `PosDatabaseFactory` inyectable (por defecto `AndroidPosDatabaseFactory`). Un solo provider; nombres de archivo `pimienta-pos-production.db` / `pimienta-pos-training.db` sin cambios; `PosDatabase` y schema v21 con migraciones V1→V21 sin tocar.
- `AndroidDeviceConfigStore` (SharedPreferences) implementa `DeviceConfigStore`.
- `PosSyncPipeline` y `ProvisioningRepository` tienen constructor primario sin `Context`, pero siguen dependiendo de `PosDatabaseProvider`, que exige `Context`. No son ejecutables en JVM. Los constructores `(context)` se conservan para los call sites Android (`SyncWorker`, `ForegroundSync`, UI). `isDebug` y `appVersionName` son explícitos en el constructor primario.
- `pendingDeviceName` se normaliza en `ProvisioningRepository` (trim y vacío → `null`), no en el adaptador.
- `ForegroundSync` expone `runForegroundSync(context)` que delega en una versión con pipeline y provider.
- Validación: `:app:test` → 185 tests, 0 fallos; `:app:assembleDebug` OK; sin imports `android.*`/`androidx.*` en `:pos-domain` ni `:pos-hardware-api`.
- Pendiente: tests instrumentados (15 archivos) y verificación manual de las dos bases en dispositivo. Waydroid estaba detenido y el adb no tenía dispositivo, así que no se ejecutaron.

### Trabajo 4 — Partir `PosRepository` y borde DTO (completado)

Corresponde a la sección 4.2, la sección 4.3 y los puntos 3–4 del checklist de refactor Android.

- Reglas puras nuevas en `:pos-domain`: `SaleConfirmationRules` (líneas, descuento, pago → `SaleAmounts`), `Folios`, `CashWithdrawalRules`, `SaleCancellationRules`, `InventoryMovementKind` / `InventoryMovementRules`, `ShiftCloseRules`. `SaleDiscountDraft` y `WithdrawalDetail` se movieron a `:pos-domain` sobre DTOs.
- Casos de uso en `:app` → `domain/usecase/`: `AuthenticateUser`, `OpenShift`, `ConfirmSale`, `CancelCashSale`, `RecordCashWithdrawal`, `RecordInventoryMovement`, `SubmitCashCount`, `RejectCashCount`, `ApproveShiftClose`, `RequestTicketReprint`, `CreateTrainingProduct`, `UpdateTrainingProduct`. Comparten `PosLocalStore` (outbox, print jobs, política, Corte Z).
- Lecturas en `PosQueries`, que devuelve solo DTOs (incluidos los `Flow`).
- `PosRepository` queda como fachada temporal: misma API de métodos, pero entradas y salidas son DTOs.
- `SessionState`, `SessionDataSource`, `SessionEnvironment`, `SessionCoordinator`, todas las pantallas de `ui/` y `MainActivity` usan DTOs; ya no importan `data.local.entity`.
- `ProvisioningRepository.createProduct/updateProduct` reciben y devuelven `Product`.
- Comportamiento: las transacciones, folios, eventos de outbox y print jobs se conservan. Cambios menores intencionales: `CancelCashSale` arma el payload desde la fila guardada (no desde la copia de UI), y `UpdateTrainingProduct` / `RecordInventoryMovement` releen el producto de Room y fallan si ya no existe.
- Validación: `:pos-domain:jvmTest` → 98 tests (nuevos `SaleConfirmationRulesTest`, `ShiftOperationRulesTest`); `:pos-hardware-api:jvmTest` → 7; `:app:testDebugUnitTest` → 172; `:app:compileDebugAndroidTestKotlin` y `:app:assembleDebug` OK. Instrumentados no ejecutados (sin dispositivo).

### Trabajo 5 — Holders UDF y UI sin IO (completado)

Corresponde a la sección 4.4 y los puntos 5–6 del checklist de refactor Android.

- Paquete nuevo `presentation/` en `:app`, en Kotlin puro (sin `android.*`): `SaleHolder`, `ShiftCloseHolder`, `ManagerHolder`, `DevicesHolder`, `SetupHolder`. Cada uno expone `StateFlow<UiState>` y métodos de evento; recibe puertos, el scope de la pantalla y un dispatcher de IO.
- Puertos de pantalla en `ScreenPorts.kt`: `SaleOperations`, `ShiftCloseOperations`, `ManagerOperations`, `DevicesOperations`, `SetupOperations` (los implementa la fachada `PosRepository`), `RemoteOperations` (sync en primer plano, alta/edición de producto en servidor, renombrar tablet), `DeviceDiagnostics` (ticket de prueba), `TaskScheduler` y `PinCheck`. `app/AndroidScreenPorts.kt` los cablea; `MainActivity` arma `ScreenPorts` una vez por modo.
- Impresión y sync se piden con `scheduler.enqueuePrint()` / `enqueueSync()` desde los holders. Ningún archivo de `ui/` importa `PosRepository`, `ProvisioningRepository`, `PrintWorker`, `SyncWorker`, `runForegroundSync` ni entidades Room.
- Venta y Corte Z sobreviven rotación y muerte de proceso con `rememberSaveable` + snapshot JSON del holder. Los campos de texto libre (motivo de rechazo, búsqueda, formularios de producto) se quedan en estado de Compose para no mover el cursor.
- Imports muertos eliminados en los 25 archivos de `ui/` (incluidos `PosButton`, `Numpad`, `StatusChip`, `UiFormHelpers`).
- `LocalContext` queda solo donde es plataforma: USB/Bluetooth en `DevicesPanel`, updater de APK en `StatusPanel` y estado de impresora en `SaleStatusBar`.
- Fuera de alcance: la pantalla de apertura de turno (`Access` en `MainActivity`) todavía usa `PosRepository` y `taskScheduler()` directamente.
- Validación: tests JVM nuevos `SaleHolderTest` (7) y `ShiftCloseHolderTest` (5); `:app:testDebugUnitTest` → 184, 0 fallos; `:pos-domain:jvmTest` → 98; `:app:compileDebugAndroidTestKotlin` y `:app:assembleDebug` OK. Instrumentados no ejecutados (sin dispositivo); `ShiftCloseComposeTest` ahora recibe `ScreenPorts`.

### Etapa A — `AccessHolder` para la apertura de turno (completada el 2026-12-21)

Cierra el pendiente de Fase 1 "`AccessHolder` para la pantalla de apertura de turno".

- `presentation/AccessHolder.kt` (nuevo): etapas del asistente, `shiftAuthorizers`, `allowedShiftAssignees` (movido desde `MainActivity`), `AccessUiState`, apertura de turno y snapshot JSON para `rememberSaveable`. `busy` no se restaura.
- Puerto `ShiftOpeningOperations` en `ScreenPorts.kt`, implementado por `PosRepository` y cableado en `AndroidScreenPorts.kt`. `Access` en `MainActivity` ya no usa corrutinas, `Dispatchers.IO`, `LocalContext` ni `taskScheduler()`.
- `ShiftOpeningComposeTest` (instrumentado) usa `ScreenPorts`; su expectativa pasó de `500L` a `50_000L` porque `Money.fromInput("500")` da 50,000 centavos.
- Commits en `version2`: `2a7da4f` y `07eea5a`.
- Validación: `:app:testDebugUnitTest` dio 194 tests y 0 fallos (incluye `AccessHolderTest`, 9); `:app:assembleDebug` y `:app:compileDebugAndroidTestKotlin` OK. El usuario lo probó a mano sin problemas. **Instrumentado sin ejecutar.**

### Etapa B — Protección del schema v21 (completada el 2026-12-21)

- `PosDatabase` pasa a `exportSchema = true`, con el argumento KSP `room.schemaLocation`. Se agregó `app/schemas/io.github.alexistrejo.pimienta.pos.data.local.PosDatabase/21.json`, con identity hash `1c12ae8839f6149404b63720eed89235`. El `PosDatabase_Impl` generado quedó idéntico.
- Fixture anonimizada y determinista: `app/src/androidTest/assets/fixtures/pos-v21-fixture.db`, generada por `tools/db-fixtures/generate_v21_fixture.py`.
- Guardas JVM `RoomSchemaBaselineTest` (3) y `PosV21FixtureTest` (5, con sqlite-jdbc 3.49.1.0 solo para tests). `PosV21FixtureInstrumentedTest` está escrito pero **sin ejecutar**.
- Commits en `version2`: `985cf82` y `4fe5b57`.
- Validación: `:app:test` (202 tests), `:app:assembleDebug` y `:app:compileDebugAndroidTestKotlin` en verde.

### Etapa C — Spike de Room KMP (completada el 2026-12-21, rama desechable)

- El spike quedó commiteado solo en la rama `spike/room-kmp` (`7a94c54`): el módulo `:pos-data-spike` y entradas en el catálogo y en settings. No se mergea.
- Resultado: Room KMP impone DAOs suspend, no tiene `runInTransaction` ni `clearAllTables()` en JVM, usa savepoints en transacciones anidadas, y un módulo con Android + JVM requiere KSP 2.3.x. Con base en esto se decidió la **arquitectura híbrida B+C** (`DESKTOP_DECISIONS.md`).
- Detalle de pruebas (16 de 16 en JVM) y experimentos de KSP en `DESKTOP_HANDOFF.md` §6.

### M0 — Documentación (completada el 2026-12-21)

- Documentos `DESKTOP_*.md` commiteados en `version2` (`1cf1e51`), con enlace desde `mobile/pos/AGENTS.md`, que además ya no dice que el POS es un único módulo no KMP.

### M1 — Golden del protocolo (completada el 2026-12-21)

- `app/src/test/.../data/sync/OutboxPayloadGoldenTest.kt` y 17 archivos en `app/src/test/resources/golden/outbox/`. Commit `b587d50`. Sin cambios en `src/main`.
- Casos: los 8 tipos de evento; `SALE_CONFIRMED` en efectivo con cambio (líneas con y sin costo, barcode del producto y escaneado, producto no disponible, unidad `KG`, producto ausente del mapa), tarjeta externa, descuento con modo, descuento legacy sin modo, `OPEN_AMOUNT`, `PENDING_CATALOG` autorizada y cortesía; envelope con metadatos guardados, fila legacy (defaults y payload de respaldo) y lote de dos eventos, serializados como `EventsRequest` con `DeviceApiFactory.json()`.
- Hechos congelados que conviene conocer: el descuento no envía `authorizedByRole`; el envelope omite `shiftId` nulo (`explicitNulls = false`), mientras que los payloads sí emiten `null` explícitos.
- Validación: 17 de 17; un golden alterado en un carácter falla y se revirtió; compuerta base en verde (`:app` 219, `:pos-domain` 98, `:pos-hardware-api` 7, 0 fallos).

### Blockers documentados

1. ~~**Room, DAOs y `PosDatabase` siguen en `:app`.**~~ *Ya no es un bloqueo: por decisión del 2026-12-21, Room y los casos de uso **se quedan** en `:app`. Desktop tendrá `:desktop-data`.*
2. ~~**Entidades Room en la UI.**~~ Resuelto en el Trabajo 4.
3. ~~**`PosRepository` sin dividir.**~~ Resuelto en el Trabajo 4; queda como fachada hasta que existan los holders UDF.
4. **`SessionEnvironment`, `SessionState`, `DeviceCredentials`** dependen de Android (Context, Keystore). Sin puerto de plataforma aún.
5. **USB / Bluetooth / HID / WorkManager / APK** permanecen en `:app` como adaptadores Android (esperado).
6. **Validación instrumentada pendiente.** Sin dispositivo ni emulador disponible en esta sesión.

### Fuera de alcance y no ejecutado (por instrucción)

- Módulo `:pos-data` (ahora descartado), `:pos-ui-shared` (diferido), `:desktopApp`, `:desktop-data` y `:pos-sync-protocol` (propuestos, no autorizados).
- Implementaciones Desktop de cualquier puerto (incluido `DesktopTokenStore`).
- Compose Desktop, migración de schema o migraciones nuevas.
- Cambios al protocolo de sync, idempotencia, outbox o reglas de negocio.

### Próximos pasos propuestos (requieren aprobación)

> Lista histórica. **La vigente es la sección 9 y [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md).**

1. Revisión de los cambios de los trabajos 1–4.
2. Ejecutar tests instrumentados y verificación manual de las dos bases en Waydroid/dispositivo. *Sigue pendiente.*
3. ~~Holders UDF y quitar `PosRepository` / `ProvisioningRepository` / `LocalContext` de los composables.~~ Hecho en el Trabajo 5. ~~Falta un `AccessHolder` para la apertura de turno~~ (hecho en la Etapa A). Borrar la fachada `PosRepository` queda fuera del roadmap vigente; no es necesario para Desktop.
4. ~~Puertos de repositorio en `:pos-domain` para que los casos de uso puedan moverse allí cuando exista `:pos-data`.~~ *Descartado (DEC-002): los casos de uso de Mobile se quedan en `:app`.*
