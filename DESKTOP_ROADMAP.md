# Roadmap — POS Desktop (arquitectura híbrida B+C)

> **M0 y M1 están completadas (2026-12-21); el resto no está implementado.** Las etapas previas ya terminadas (Fase 1, Trabajos 1–5, Etapas A, B y C) están en `DESKTOP_ANALSYS.md`, sección 10, y en `DESKTOP_HANDOFF.md`.
> Arquitectura: [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md). Decisiones: [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md).

## Estado de autorización (2026-12-21)

| Etapa | Estado |
|---|---|
| **M0** — Documentación | **Completada** (`1cf1e51`) |
| **M1** — Fixtures golden del protocolo actual (solo tests y fixtures) | **Completada** (`b587d50`), pendiente de revisión |
| **X0** — Bootstrap de `:desktopApp` (ventana Hello World) | **Completada** |
| M2a — Extraer políticas puras a `:pos-sync-protocol` | **No autorizada** |
| M2b — Extraer API y dependencias | **No autorizada** |
| M3 — Codificador de payloads compartido | **No autorizada** |
| X1–X6 — Implementación de Desktop | **No autorizada** |

Que la arquitectura esté aprobada **no autoriza** implementar el roadmap. Cada etapa no autorizada necesita la aprobación explícita del usuario.

## Reglas para todas las etapas

- **Mobile compila, pasa sus pruebas y conserva su comportamiento** después de cada etapa.
- **Compuerta base en Mobile.** Desde `mobile/pos`:
  ```bash
  ./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon
  ```
  Es lo mismo que corre CI en `.github/workflows/pos-ci-cd.yml`.
- El hash v21 no cambia: `RoomSchemaBaselineTest` y `PosV21FixtureTest` en verde, y solo existe `21.json`.
- No se tocan el schema v21, los DAOs, las transacciones, las migraciones, el protocolo ni el outbox de Mobile.
- Commits atómicos según `.agents/skills/pimienta-git-commits/SKILL.md`, en `version2` y nunca en `main`. **Solo se commitea cuando el usuario lo pide.**
- **Al terminar cada etapa, el agente se detiene, presenta resultados y espera revisión.**

## Dependencias entre etapas

```text
M0 ──► M1 ──────────────┐
  └──► M2a ──► M2b ──┐  │
             │       │  ▼
             └───────┼► M3 ──► X2 ──► X3 ──┐
                     │          ▲          │
  (M0) ──► X1 ───────┼──────────┘          ├──► X6 ──► [decisión: compartir presentación]
                     └──► X4 ◄── confirmación backend (bloqueo externo)
                X1 + X2 ──► X5 ────────────┘
```

| Etapa | Depende de | Bloqueos |
|---|---|---|
| M1 | M0 | — |
| M2a | M0 | Autorización |
| M2b | M2a | Autorización; verificar R8 en release |
| M3 | M1, M2a | Autorización |
| X1 | M0 | Autorización |
| X2 | X1, M3 | Autorización |
| X3 | X2 | Autorización |
| X4 | X1, M2b, M3 | Autorización; **confirmación del backend sobre el enrolamiento de Desktop** |
| X5 | X1, X2 | Autorización; hardware de PC para la prueba real |
| X6 | X2–X5 | Autorización |

---

## M0 — Documentación de la arquitectura

- **Estado:** Completada.
- **Objetivo:** que el repositorio documente la arquitectura aprobada y que un agente nuevo pueda continuar sin historial.
- **Alcance:**
  - revisar la coherencia de `DESKTOP_ANALSYS.md`, `DESKTOP_ARCHITECTURE.md`, `DESKTOP_ROADMAP.md`, `DESKTOP_DECISIONS.md` y `DESKTOP_HANDOFF.md`, creados o actualizados el 2026-12-21;
  - corregir incoherencias contra el repositorio real;
  - opcional: agregar a `mobile/pos/AGENTS.md` un enlace a estos documentos, sin cambiar el resto de sus reglas.
- **Fuera de alcance:** código, Gradle, configuración, commits no pedidos.
- **Entregables:** documentos coherentes y la lista de cambios hechos.
- **Pruebas:** no aplica. Verificar que cada ruta, archivo, commit y comando citado exista (con `git log`, `ls`, `rg`).
- **Criterios de aceptación:**
  - no se presenta como implementado nada que solo está planeado;
  - las rutas citadas existen;
  - `git status` muestra solo cambios en archivos `.md`.
- **Punto de detención:** presentar el resumen. Se puede continuar con M1 en la misma sesión, porque está autorizada, pero sin pasar de M1.

## M1 — Fixtures golden del protocolo actual

- **Estado:** Completada (`OutboxPayloadGoldenTest`, 17 golden). **Solo tests y fixtures. Cero cambios de producción.**
- **Objetivo:** congelar el JSON exacto que Mobile produce hoy para cada evento del outbox y para el envelope. Es la red de seguridad de M3 y la referencia de Desktop.
- **Alcance:**
  - un test JVM nuevo en `mobile/pos/app/src/test/java/io/github/alexistrejo/pimienta/pos/data/sync/`, por ejemplo `OutboxPayloadGoldenTest.kt`;
  - archivos golden en `mobile/pos/app/src/test/resources/golden/outbox/`. Ese directorio no existe todavía; `app/src/test/resources` tampoco existe hoy;
  - cubrir los 8 métodos públicos de `OutboxPayloadBuilder` (`data/sync/OutboxPayloadBuilder.kt`), que corresponden a estos tipos de evento:
    - `shiftOpened` → `SHIFT_OPENED`
    - `saleConfirmed` → `SALE_CONFIRMED`
    - `saleCancelled` → `SALE_CANCELLED`
    - `wasteRecorded` → `WASTE_RECORDED`
    - `restockRecorded` → `RESTOCK_RECORDED`
    - `cashWithdrawalRecorded` → `CASH_WITHDRAWAL_RECORDED`
    - `cashCountSubmitted` → `CASH_COUNT_SUBMITTED`
    - `shiftClosed` → `SHIFT_CLOSED`
  - variantes de `SALE_CONFIRMED`: efectivo con cambio; tarjeta externa; con descuento y sin él; línea de monto abierto (`OPEN_AMOUNT`); línea pendiente de catálogo (`PENDING_CATALOG`); cortesía (`CORTESIA`); producto con costo y sin él;
  - el envelope `OutboxEventEntity.toEnvelope(...)` (`data/sync/PosSyncPipeline.kt:287`, `internal`, accesible desde los tests de `:app`), serializado con el `Json` que usa la app.
- **Reglas de las fixtures:**
  - entradas deterministas, con ids, timestamps y montos fijos;
  - datos ficticios;
  - comparación **exacta de cadenas**, sin normalizar JSON;
  - el test nunca reescribe los golden. Generarlos o actualizarlos es un paso manual documentado en el propio test y requiere revisión.
- **Fuera de alcance:** modificar `OutboxPayloadBuilder`, `PosSyncPipeline`, entidades o cualquier archivo de `src/main`; crear módulos; mover archivos.
- **Entregables:** el test, los archivos golden y una nota en el reporte con los casos cubiertos.
- **Pruebas:**
  ```bash
  cd mobile/pos
  ./gradlew :app:testDebugUnitTest --tests '*OutboxPayloadGolden*' --no-daemon
  ./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon
  ```
  Verificar el resultado en los XML de `app/build/test-results/testDebugUnitTest/`.
- **Criterios de aceptación:**
  - el test pasa;
  - la suite completa de `:app:test` sigue en verde (la última corrida completa conocida dio 202 tests y 0 fallos, el 2026-12-21, en Stage B);
  - `git status` y `git diff` muestran cambios **solo** en `app/src/test/**` (y en documentación si aplica);
  - un cambio deliberado de un carácter en un golden hace fallar el test. Se comprueba y se revierte.
- **Punto de detención:** al terminar M1, **detenerse** y presentar resultados. No iniciar M2a.

## M2a — Crear `:pos-sync-protocol` y mover políticas puras

- **Estado:** No autorizada.
- **Objetivo:** primer módulo de protocolo compartido, sin dependencias pesadas.
- **Alcance:**
  - módulo KMP Android + JVM con el mismo patrón que `:pos-domain` (`jvmSharedMain`, `kotlin.mpp.applyDefaultHierarchyTemplate=false` ya está en `gradle.properties`), sin KSP;
  - mover, **con el mismo paquete**, `DeviceSequenceClock`, `DeviceSessionPolicy`, `PosSyncErrorPolicy`, `PosApiUserMessages` y `ProductEdit` desde `app/src/main/.../data/sync/`, junto con sus tests de `app/src/test/.../data/sync/`;
  - `:app` pasa a depender del módulo.
- **Fuera de alcance:** Retrofit, OkHttp, DTOs, `PinVerifier`, payloads y cualquier cambio de comportamiento.
- **Pruebas:** `:pos-sync-protocol:jvmTest` con los tests movidos y los mismos conteos; la compuerta base; `:app:assembleDebug`; `:app:assembleRelease`; `rg` confirma que no hay `android.*` en el módulo; CI actualizada para incluir `:pos-sync-protocol:jvmTest`.
- **Criterios de aceptación:** sin cambios funcionales; el hash v21 no cambia; los tests movidos pasan sin modificar sus aserciones.
- **Punto de detención:** presentar resultados y esperar revisión.

## M2b — Mover API, DTOs y dependencias JVM

- **Estado:** No autorizada.
- **Alcance:**
  - mover `ApiModels`, `DeviceApi`, `DeviceApiFactory`, `TraceIdInterceptor` y `PinVerifier` con sus tests (`DeviceApiMockWebServerTest`, `DeviceApiFactoryTimezoneTest`, `DeviceApiTelemetryFailureTest`, `PinVerifierTest`…);
  - Retrofit, OkHttp, serialization y BouncyCastle pasan a ser dependencias del módulo;
  - mover o ajustar las reglas de R8/ProGuard que apliquen.
- **Pruebas:**
  - tests con MockWebServer en verde y compuerta base;
  - **`:app:assembleRelease` con R8**;
  - **smoke test del APK release** en Waydroid o tablet: enrolamiento, sync y una venta en capacitación.
- **Criterios de aceptación:** el APK release funciona igual; no hay cambios de protocolo.
- **Punto de detención:** presentar resultados, incluido el smoke test del release, y esperar revisión.

## M3 — Codificador de payloads compartido

- **Estado:** No autorizada.
- **Alcance:**
  - en `:pos-sync-protocol`, un codificador de payloads con **tipos neutrales** (sin entidades Room);
  - en `:app`, `OutboxPayloadBuilder` conserva su firma con entidades y delega en el codificador, así que los casos de uso no cambian;
  - las fixtures golden de M1 pasan a validarse también desde `:pos-sync-protocol`;
  - el envelope es candidato a moverse aquí, sujeto a decisión (ver las incertidumbres en `DESKTOP_DECISIONS.md`).
- **Pruebas:** **los golden de M1 dan JSON idéntico byte por byte**; `OutboxPayloadBuilderTest` y la compuerta base en verde.
- **Criterios de aceptación:** cero diferencias en los golden; sin cambios en casos de uso, entidades, DAOs ni pipeline.
- **Punto de detención:** presentar resultados y esperar revisión.

---

## X0 — Bootstrap de `:desktopApp`

- **Estado:** Completada (2026-12-21). Independiente de M2a–M3 y X1–X6.
- **Alcance hecho:** módulo `mobile/pos/desktopApp` (Kotlin JVM + Compose Multiplatform 1.9.3, Material 3, bytecode Java 17). Una ventana "Pimienta POS Desktop" con título, subtítulo y un botón contador. Sin persistencia, casos de uso, hardware ni dependencias hacia `:app` o los módulos KMP.
- **Gradle:** `composeMultiplatform = "1.9.3"` y los plugins `kotlin-jvm` y `compose-multiplatform` en el catálogo, declarados con `apply false` en la raíz; `include(":desktopApp")`. Formatos nativos: `Deb` (Linux), `Msi` y `Exe` (Windows).
- **Comandos** (desde `mobile/pos`; en Windows, `gradlew.bat` en lugar de `./gradlew`):
  - ejecutar: `./gradlew :desktopApp:run`;
  - imagen de aplicación portable del SO actual: `./gradlew :desktopApp:createDistributable` (sale en `desktopApp/build/compose/binaries/main/app/PimientaPOS/`);
  - instalador del SO actual: `./gradlew :desktopApp:packageDistributionForCurrentOS`;
  - solo Linux: `./gradlew :desktopApp:packageDeb`; solo Windows: `gradlew.bat :desktopApp:packageMsi` o `:desktopApp:packageExe`.
- **Empaquetado cruzado:** no existe. jpackage solo genera instaladores para el SO en que corre, así que el MSI/EXE se construye en Windows y el `.deb` en Linux. El JDK que ejecuta Gradle (17 o superior, con `jpackage`) es el runtime que se incluye en el paquete.
- **Validación:** en Linux (X11) abrió la ventana desde `createDistributable`, sin avisos en consola; `packageDeb` generó `pimienta-pos-desktop_1.0.0_amd64.deb`; compuerta base de Mobile sin cambios (`:app` 219, `:pos-domain` 98, `:pos-hardware-api` 7). Windows no se probó desde este entorno.

## X1 — `:desktop-data`: persistencia de Desktop

- **Estado:** No autorizada.
- **Objetivo:** la base local de Desktop, con las reglas de la sección 6 de `DESKTOP_ARCHITECTURE.md`.
- **Alcance:**
  - módulo solo JVM con Room 2.7.2, `sqlite-bundled`, KSP `2.2.10-2.0.2` y `exportSchema` con su prueba de hash;
  - entidades y schema v1 propios que replican la semántica v21 necesaria;
  - DAOs suspend;
  - runner transaccional con `immediateTransaction`, `NonCancellable` y rechazo del anidamiento;
  - reset de capacitación;
  - fábrica con la ruta de datos del SO (`%APPDATA%/PimientaPOS` en Windows, `~/.local/share/pimienta-pos` en Lubuntu) y dos archivos, producción y capacitación.
- **Pruebas JVM:** base en archivo y reapertura; commit y rollback; excepción original; anidamiento rechazado; cancelación con `NonCancellable`; "comprobar y después escribir" concurrente; `Flow`; reset y prueba de la lista de tablas contra el schema; prueba de hash v1.
- **Criterios de aceptación:**
  - todo en JVM, sin tocar `:app`;
  - la compuerta base de Mobile sigue en verde;
  - el código del spike solo se usa como referencia, no se copia sin revisar.
- **Punto de detención:** presentar resultados y esperar revisión.

## X2 — Casos de uso de Desktop: turno y venta

- **Estado:** No autorizada. Requiere X1 y M3.
- **Alcance:**
  - abrir turno y confirmar venta, con reglas de `:pos-domain` y payloads del codificador compartido;
  - folio y secuencia dentro de la transacción;
  - print job según `SaleTicketPolicy`.
- **Pruebas:** atomicidad con un trigger temporal `RAISE(ABORT)` en cada última escritura; carrera de apertura de turno; payloads iguales a los golden de M1 para los mismos escenarios.
- **Punto de detención:** presentar resultados y esperar revisión.

## X3 — Casos de uso de Desktop: resto de operaciones

- **Estado:** No autorizada.
- **Alcance:** sangría, cancelación en efectivo, merma y reposición, conteo ciego, rechazo, aprobación de cierre (Corte Z) y PIN de manager.
- **Pruebas:** las mismas categorías que X2, más los cálculos de Corte Z contra `ShiftCloseCalculator`.
- **Punto de detención:** presentar resultados y esperar revisión.

## X4 — Sync de Desktop

- **Estado:** No autorizada. **Bloqueada** hasta que el backend confirme que Desktop puede enrolarse como dispositivo independiente.
- **Alcance:** enrolamiento, bootstrap, cambios, envío del outbox con backoff y reintentos, y telemetría, usando `:pos-sync-protocol`; token store de Desktop.
- **Pruebas:** MockWebServer (401/403 → re-enrolamiento, 409 de cursor, resultados por evento); idempotencia por `eventId`; golden del envelope.
- **Punto de detención:** presentar resultados y esperar revisión.

## X5 — Impresión de Desktop

- **Estado:** No autorizada.
- **Alcance:** procesador de print jobs de Desktop; `PrintTransport` USB raw y/o serie (COM); perfil `PrinterProfiles` POS-5890A con CP850; pulso de cajón.
- **Pruebas:** encoder y transporte simulado en JVM; prueba manual en la impresora real cuando haya hardware.
- **Punto de detención:** presentar resultados y esperar revisión.

## X6 — Demo headless y UI Compose Desktop

- **Estado:** No autorizada.
- **Alcance:**
  - primero, una demo headless (Fase 3 de `DESKTOP_ANALSYS.md`): bootstrap de capacitación, venta, fila de outbox, sync y bytes del ticket;
  - después, la UI Compose Desktop (Fase 4).
- **Pruebas:** flujo completo en JVM con fakes; tests de holders de Desktop.
- **Punto de detención:** presentar resultados. Después viene el **punto de decisión** sobre compartir holders y presentación, que implicaría volver suspend los `ScreenPorts` de Mobile. Requiere aprobación explícita.

---

## Pendientes fuera de las etapas

- Pruebas instrumentadas de Mobile pendientes, sobre todo `ShiftOpeningComposeTest` y `PosV21FixtureInstrumentedTest`. Se corren cuando el usuario tenga Waydroid o tablet, y antes de cualquier release de Mobile.
- La rama `spike/room-kmp` conserva el spike commiteado (`7a94c54`) como referencia para X1.
