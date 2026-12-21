# Roadmap — POS Desktop (arquitectura híbrida B+C)

> Estado: [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md) · Arquitectura: [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md) · Decisiones: [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md).

## Estado general

| Etapa | Estado | Notas |
|---|---|---|
| **M0** — Documentación de arquitectura | **Completada** | `1cf1e51` |
| **M1** — Fixtures golden del protocolo (17 golden) | **Completada** | `b587d50` (`OutboxPayloadGoldenTest`) |
| **X0** — Bootstrap de `:desktopApp` (Hello World) | **Completada** | `d85b730`, `56841f0` (Linux verificado; MSI/EXE configurado) |
| **X1** — `:desktop-data` (persistencia JVM) | **Completada** | Room JVM 2.7.2 + `BundledSQLiteDriver`, schema v1 con hash fijado, 17/17 tests JVM (Linux) |
| **X2** — Casos de uso Desktop: turno y venta | **Siguiente** | Paridad funcional progresiva usando `:pos-domain` y `:desktop-data` |
| **X3** — Casos de uso Desktop: resto de operaciones | Pendiente | Sangría, cancelación, merma/reposición, conteo ciego, Corte Z |
| **M2a / M2b / M3** — Extraer `:pos-sync-protocol` | Pendiente | Diferido hasta que se necesite para sync Desktop (X4) |
| **X4** — Sync de Desktop | Pendiente | Bloqueada por confirmación del backend sobre enrolamiento Desktop |
| **X5** — Impresión de Desktop | Pendiente | POS-5890A USB/COM + cajón usando `:pos-hardware-api` |
| **X6** — Demo headless y UI Compose Desktop | Pendiente | Después: punto de decisión sobre compartir holders/UI |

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

### X2 — Casos de uso de Desktop: turno y venta
- Abrir turno y confirmar venta reutilizando `:pos-domain`; folio y secuencia en la misma transacción; encolado de print job y outbox.
- Seguir el patrón de casos de uso de la sección 6 de `DESKTOP_ARCHITECTURE.md` (runner único por caso de uso, DAOs del receptor de `write`, sin atrapar excepciones ni hacer E/S dentro de la transacción).
- Pruebas de atomicidad (incluyendo fallo forzado en la última escritura) y carrera de apertura de turno.

### X3 — Casos de uso de Desktop: resto de operaciones
- Sangría, cancelación en efectivo, merma y reposición, conteo ciego, rechazo/aprobación de cierre (Corte Z) y verificación de PIN de manager.

### M2a / M2b / M3 — `:pos-sync-protocol` (cuando se prepare sync Desktop)
- **M2a:** políticas puras (`DeviceSequenceClock`, `DeviceSessionPolicy`, `PosSyncErrorPolicy`, `PosApiUserMessages`, `ProductEdit`).
- **M2b:** `ApiModels`, `DeviceApi`, `DeviceApiFactory`, `TraceIdInterceptor`, `PinVerifier` + verificación de `:app:assembleRelease` con R8.
- **M3:** codificador de payloads compartido con tipos neutrales, validado byte por byte contra los golden de M1.

### X4 — Sync de Desktop
- Enrolamiento, bootstrap, cambios, envío del outbox con backoff/reintentos y telemetría usando `:pos-sync-protocol`.
- **Bloqueo externo:** confirmación del backend sobre enrolamiento de Desktop como dispositivo independiente.

### X5 — Impresión de Desktop
- Procesador de print jobs de Desktop, `PrintTransport` USB/COM y perfil POS-5890A (CP850) + pulso de cajón.

### X6 — Demo headless y UI Compose Desktop
- Flujo completo headless en JVM y luego UI Compose Desktop. Al finalizar: decidir si conviene compartir holders/UI con Mobile.
