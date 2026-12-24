# Arquitectura objetivo — POS Mobile + POS Desktop

> **Estado del documento:** arquitectura **aprobada** por el usuario el 2026-12-21 (híbrida B+C).
> **Implementada** salvo M3 (codificador de payloads compartido, pospuesto por DEC-014) y la decisión sobre compartir UI (pendiente, X6b.5). El estado real de cada módulo está en la tabla de la sección 2 y en [DESKTOP_HANDOFF.md](DESKTOP_HANDOFF.md).
> Las razones de cada decisión están en [DESKTOP_DECISIONS.md](DESKTOP_DECISIONS.md). Las etapas, en [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md).

## 1. Principio rector

**POS Mobile es el producto en producción y cobra ventas reales. POS Desktop es un port de POS Mobile a Desktop: su comportamiento funcional es una réplica de Mobile.**
No se degrada, complica ni pone en riesgo Mobile para conseguir compatibilidad multiplataforma, ni se introducen optimizaciones, nuevas reglas de negocio o cambios de comportamiento exclusivos de Desktop por preferencias arquitectónicas. Si se identifica una mejora, se documenta y se evalúa para ambos proyectos; las diferencias estrictamente técnicas de plataforma se conservan solo si no alteran el comportamiento funcional.

La arquitectura es un **núcleo compartido con infraestructura por plataforma**:

- **Se comparte** lo que es igual en ambas plataformas: modelos, `Money`, cálculos, reglas, políticas, validaciones y el **protocolo de sincronización** (DTOs, API, payloads del outbox y políticas de error y sesión).
- **No se comparte** la infraestructura cuando las necesidades difieren: persistencia (Room), transacciones, migraciones, workers y schedulers, secretos, hardware, updater y orquestación de los casos de uso.

No se mide el éxito por el porcentaje de código compartido. Lo que importa es que una regla de negocio o un detalle del protocolo existan **una sola vez**, y que la persistencia de Mobile no cambie.

## 2. Módulos

Todos viven en `pos/` (proyecto Gradle `pos`, `settings.gradle.kts`). Los nombres de paquete se conservan: `io.github.alexistrejo.pimienta.pos…`.

| Módulo | Responsabilidad | Targets | Estado real (2026-12-23) |
|---|---|---|---|
| `:pos-domain` | Modelos y DTOs de dominio, `Money`, cálculos (`SaleCalculator`, `ShiftCloseCalculator`), reglas (`SaleConfirmationRules`, `ShiftOperationRules.kt`), políticas (`SaleTicketPolicy`, `TrainingModePolicy`…), `Folios`, puertos (`LocalSettings`, `RuntimeModeStore`, `DeviceConfigStore`, `DeviceTokenStore`, `TaskScheduler`) | KMP: Android + JVM, código en `jvmSharedMain` | **Existe** y lo usa `:app` |
| `:pos-hardware-api` | Contratos de hardware (`BarcodeScanner`, `TicketPrinter`, `CashDrawer`, `PrintTransport`), `EscPosEncoder`, `PrinterProfiles` | KMP: Android + JVM | **Existe** y lo usa `:app` |
| `:pos-sync-protocol` | DTOs de la Device API (`ApiModels`), `DeviceApi`/`DeviceApiFactory`/`TraceIdInterceptor`, codificador de payloads del outbox con tipos neutrales, políticas puras de sync y sesión (`DeviceSequenceClock`, `DeviceSessionPolicy`, `PosSyncErrorPolicy`, `PosApiUserMessages`, `ProductEdit`), `PinVerifier`, fixtures golden del protocolo | KMP: Android + JVM (mismo patrón que `:pos-domain`), **sin KSP ni Room** | **Existe y lo usan `:app` y `:desktopApp`.** `PinVerifier` (DEC-013), M2a (`DeviceSequenceClock`, `ProductEdit`) y M2b (cliente HTTP, `DeviceSession`, políticas, `ProductEditCalls`). **M3 pospuesto:** el codificador de payloads sigue por plataforma (`OutboxPayloadBuilder` en Mobile, `DesktopOutboxPayloads` en Desktop), protegido por los golden de M1 |
| `:app` | APK Android: UI Compose, holders de `presentation/`, Room Android (`PosDatabase` v21, DAOs bloqueantes, entidades, `Migrations.kt` V1→V21), `runInTransaction`, `clearAllTables`, casos de uso (`domain/usecase/`), `PosQueries`, `PosSyncPipeline`, `ProvisioningRepository`, `PrintJobProcessor`, WorkManager, USB/BT/HID, Keystore, updater de APK | Android | **Existe. En producción** |
| `:desktop-data` | Persistencia propia de Desktop: Room JVM 2.7.2 + `BundledSQLiteDriver`, DAOs suspend, entidades y schema **independientes** (v1 propio y exportado), runner transaccional, compuerta de escrituras para el cierre (`DesktopWriteGate`), reset de capacitación | JVM | **Existe** (X1, más consultas de X6b sin cambio de schema y cierre ordenado) |
| `:desktopApp` | Aplicación Desktop: `main()`, instancia única, contenedor y ciclo de vida, casos de uso de Desktop, loop de sync, loop de impresión, adaptadores de hardware de PC, token store y prefs de archivo, holders y UI Compose Desktop | JVM Desktop | **Existe y está completo** (X0–X6b.4). Paquetes: `app/` (contenedor, repositorio, puertos, lock), `usecase/`, `sync/`, `printing/`, `hardware/`, `session/`, `presentation/`, `ui/` |

`:pos-data-spike` existe **solo** en la rama de referencia `spike/room-kmp` (commit `7a94c54`). **No forma parte de la arquitectura** y no debe mergearse.

Módulos de planes anteriores que **ya no son objetivo**: `:pos-data` (Room KMP compartido entre Android y JVM) queda descartado. `:pos-ui-shared` queda **diferido** al punto de decisión posterior a X6.

## 3. Grafo de dependencias

```text
                 :app (Android)                         :desktopApp (JVM)
                   │   │   │                               │   │   │   │
                   │   │   └──────────┐       ┌────────────┘   │   │   └──► :desktop-data
                   │   │              ▼       ▼                │   │            │
                   │   │        :pos-sync-protocol             │   │            │
                   │   │              │                        │   │            │
                   │   └──────────────┼─────────┐  ┌───────────┘   │            │
                   │                  ▼         ▼  ▼               │            │
                   │              :pos-domain  :pos-hardware-api ◄─┘            │
                   │                  ▲             │                           │
                   └──────────────────┴─────────────┴───────────────────────────┘
```

### Dependencias permitidas

| Módulo | Puede depender de |
|---|---|
| `:pos-domain` | Kotlin stdlib, `kotlinx-serialization-json` |
| `:pos-hardware-api` | `:pos-domain`, `kotlinx-coroutines` |
| `:pos-sync-protocol` | `:pos-domain`, `kotlinx-serialization`, Retrofit, OkHttp y su converter (desde M2b), BouncyCastle (por `PinVerifier`, desde M2b) |
| `:app` | Todos los módulos compartidos, Android, Room Android, WorkManager y lo que ya usa hoy |
| `:desktop-data` | `:pos-domain`, Room runtime 2.7.2, `androidx.sqlite:sqlite-bundled`, `kotlinx-coroutines`. Opcionalmente `:pos-sync-protocol` si un tipo neutral lo exige |
| `:desktopApp` | `:pos-domain`, `:pos-sync-protocol`, `:pos-hardware-api`, `:desktop-data`, Compose Desktop, librerías de puertos serie y USB |

### Dependencias prohibidas

- Ningún módulo depende de `:app`. Ningún módulo de Desktop depende de Android ni de `:app`, y `:app` no depende de ningún módulo de Desktop.
- `:pos-domain`, `:pos-sync-protocol` y `:pos-hardware-api` **no** dependen de Room, de entidades Room, de `android.*`/`androidx.*`, de Compose ni de WorkManager.
- No hay entidades, DAOs ni `RoomDatabase` compartidos entre `:app` y `:desktop-data`.
- `:pos-sync-protocol` no conoce tablas ni entidades. Recibe tipos neutrales y devuelve JSON o DTOs.
- La UI de cualquier plataforma no abre Room, no llama a la Device API y no instancia workers. Habla con holders y puertos.

## 4. Límites entre capas

| Capa | Dónde | Qué contiene | Qué NO contiene |
|---|---|---|---|
| Dominio | `:pos-domain` | Reglas puras, cálculos, validaciones, modelos, puertos de plataforma | I/O, persistencia, HTTP, UI |
| Protocolo | `:pos-sync-protocol` | Forma exacta de lo que viaja al backend: DTOs, endpoints, JSON de payloads, políticas de error, sesión y secuencia | Cuándo o cómo se persiste; colas; loops; workers |
| Persistencia | `:app` (Room Android) / `:desktop-data` (Room JVM) | Entidades, DAOs, transacciones, migraciones, reset | Reglas de negocio nuevas; formato de payloads |
| Orquestación | `:app` `domain/usecase/` + `PosSyncPipeline` / `:desktopApp` | Leer estado, aplicar reglas compartidas, escribir en la transacción local, encolar outbox, avanzar folio y secuencia | Reglas que deban valer en ambas plataformas: esas se suben a `:pos-domain` |
| Hardware | `:pos-hardware-api` (contratos) + adaptadores por plataforma | Contratos, encoder ESC/POS, perfiles | Transportes concretos (USB Android, COM de PC) |
| Presentación | `:app` (`ui/`, `presentation/`) / `:desktopApp` | Holders UDF (`StateFlow` + eventos), pantallas | Acceso directo a Room o a la API |

## 5. Qué se comparte y qué es específico de cada plataforma

| Área | Compartido | Mobile (`:app`) | Desktop |
|---|---|---|---|
| Reglas, `Money`, cálculos y políticas | `:pos-domain` | — | — |
| Protocolo de sync | `:pos-sync-protocol`: DTOs, `DeviceApi`, `DeviceSession`, políticas, `PinVerifier` | `OutboxPayloadBuilder` propio (delegará en el codificador compartido si se hace M3) | `DesktopOutboxPayloads` propio, idéntico byte por byte a los golden de M1 |
| Persistencia | Nada | Room Android v21, DAOs bloqueantes, `runInTransaction`, `clearAllTables`, migraciones con `SupportSQLiteDatabase` | Room JVM, schema propio v1, DAOs suspend, `useWriterConnection { immediateTransaction { } }` |
| Casos de uso | Las reglas que usan (`:pos-domain`) | `domain/usecase/` actuales, sin cambios | Casos de uso propios en `:desktopApp` |
| Loop de sync | Políticas, DTOs, API y payloads | `PosSyncPipeline` y `ProvisioningRepository` actuales, sin cambios | Pipeline propio |
| Impresión | `EscPosEncoder`, perfiles, contratos | `PrintJobProcessor`, USB y Bluetooth | Procesador propio, USB/COM |
| Scheduler | Puerto `TaskScheduler` | WorkManager | Loops de corrutinas |
| Secretos y prefs | Puertos `DeviceTokenStore`, `LocalSettings`, `DeviceConfigStore` | Keystore, SharedPreferences | Almacén de SO o archivo cifrado |
| UI y holders | Nada todavía (decisión en X6b.5) | Compose Android + `presentation/` | Copia adaptada en `:desktopApp`; casi idéntica a Mobile salvo dispositivos, estado, tema y fuentes |
| Ciclo de vida del proceso | — | Lo gestiona Android (un proceso, WorkManager sobrevive) | `DesktopInstanceLock` y `DesktopAppContainer.shutdown()` (sección 6) |

## 6. Reglas de persistencia de Desktop (`:desktop-data`)

Implementadas en X1 (`pos/desktop-data/`), a partir de lo aprendido en el spike de Room KMP (rama `spike/room-kmp`).

1. Room 2.7.2 en un módulo **solo JVM**, con `androidx.sqlite:sqlite-bundled` 2.5.1 y `setQueryCoroutineContext(Dispatchers.IO)` (`DesktopPosDatabase.open`). WAL, un escritor y hasta 4 lectores; esperar la conexión de escritura falla con `SQLiteException` a los 30 s.
2. DAOs: métodos `suspend`, o `Flow` para lecturas reactivas. Room KMP prohíbe DAOs bloqueantes fuera de Android.
3. Transacciones: `DesktopTransactionRunner.write(block: suspend DesktopPosDatabase.() -> T): T`, que:
   - usa `useWriterConnection { it.immediateTransaction { … } }`. Nunca `deferredTransaction`, porque pierde las carreras de "comprobar y después escribir";
   - corre bajo `withContext(NonCancellable)`;
   - rechaza el anidamiento con `inTransaction()`. En Room KMP una transacción anidada es un `SAVEPOINT`, y eso difiere de la semántica de Android;
   - entrega como receptor del bloque la misma base que protege (`runner.database`), para que los DAOs usados pertenezcan a esa transacción.
4. Folio y `nextEventSequence` se leen y avanzan **dentro** de la misma transacción que inserta la venta o el evento.
5. Reset de capacitación: solo existe como `DesktopDatabaseProvider.resetTrainingDatabase()`. Hace `DELETE FROM` de cada tabla de `DesktopPosDatabase.ALL_TABLES` dentro de una sola `immediateTransaction`, sobre la instancia viva, y refresca las invalidaciones. El borrado es privado del provider y no se puede invocar sobre producción. No se borra el archivo con la base abierta.
6. Schema independiente v1: `exportSchema = true` y `DesktopSchemaBaselineTest`, con el mismo patrón que `RoomSchemaBaselineTest` de Mobile: hash de identidad fijado como constante (en el JSON exportado y en `DesktopPosDatabase_Impl`), solo `1.json` exportado y `ALL_TABLES` igual a las 21 tablas del schema. Replica la semántica de las tablas v21, pero se versiona por separado.
7. Rutas (`DesktopDataPaths`): `%APPDATA%\PimientaPOS` en Windows (si falta, `user.home\AppData\Roaming\PimientaPOS`); en Linux `$XDG_DATA_HOME/pimienta-pos` o, si no está definida, `~/.local/share/pimienta-pos`. Archivos `pimienta-pos-production.db` y `pimienta-pos-training.db`; `DesktopDatabaseProvider` mantiene una instancia viva por modo.
8. KSP: Room compila en un módulo **solo JVM** con el KSP actual del proyecto (`2.2.10-2.0.2`). No hace falta subir KSP para Desktop. KSP 2.3.16 solo sería necesario si algún día existiera un módulo Room con targets Android **y** JVM, y eso está descartado.
9. Cierre (DEC-015): `DesktopDatabaseProvider` tiene una sola `DesktopWriteGate` que comparten todos sus runners (ambos modos) y el reset de capacitación. `closeGracefully(timeout)` cierra la compuerta (las escrituras nuevas fallan con `DesktopDatabaseClosingException` antes de abrir la transacción), espera las que están en curso, cierra las bases y desde entonces `database()` tampoco reabre. Si se agota el tiempo, SQLite revierte la transacción pendiente completa: nunca queda escrita a medias.
10. Instancia única (DEC-015): solo un proceso usa una carpeta de datos. `DesktopInstanceLock` toma un `FileLock` sobre `instance.lock` antes de que el contenedor abra nada. En el mismo proceso se rechaza con un registro en memoria y no abriendo un segundo canal, porque en Linux cerrar cualquier descriptor del archivo suelta los locks POSIX del proceso.

### Patrón obligatorio para los casos de uso (X2 en adelante)

```kotlin
// El modo se resuelve una sola vez, al obtener el runner.
val runner = provider.transactionRunner()
runner.write {
    val shift = operationsDao().activeShift()         // DAOs del receptor = misma base
    operationsDao().insertSale(sale)
    syncAndPrintDao().insertOutboxEvent(event)
}
```

- Los casos de uso reciben un `DesktopTransactionRunner` (o lo piden una vez al provider) y leen y escriben solo a través de `runner.database` o del receptor de `write`. No llaman a `provider.database()` dentro del bloque.
- Dentro de `write` no se atrapan excepciones para continuar: cada escritura de DAO es un `SAVEPOINT` y atraparla deja un commit parcial. Se dejan propagar.
- Dentro de `write` no hay E/S (impresora, red, UI) ni corrutinas lanzadas en otro scope; la impresión lee el print job después del commit.
- Los IDs (`saleId`, `eventId`) se generan antes de `write`. Si quien llama recibe `CancellationException`, el commit pudo completarse: se vuelve a leer el estado, nunca se repite a ciegas.

## 7. Protección contra la deriva entre plataformas

La orquestación se duplica a propósito. Para que eso no rompa el protocolo:

1. **Fixtures golden del protocolo (M1).** Son JSON exactos de cada payload y del envelope, generados con el código actual de Mobile.
   - Las valida Mobile en M1 y M3.
   - Desktop las valida en X2–X4, con los mismos escenarios.
2. **Codificador único (M3).** Las dos plataformas producen los payloads con el mismo código de `:pos-sync-protocol`.
3. **Invariantes escritos y probados en cada plataforma:**
   - venta, líneas, pago, descuento, movimientos, outbox, secuencia, print job y folio en **una** transacción;
   - "comprobar y después escribir" con lock de escritura desde el `BEGIN` (abrir turno, doble toque de sangría, cancelación);
   - si algo falla, no queda nada escrito, incluidos secuencia y folio. Se verifica con un trigger temporal `RAISE(ABORT)` sobre la última tabla escrita;
   - `eventId` es la clave de idempotencia;
   - capacitación no sincroniza a producción.
4. **Las reglas nuevas van a `:pos-domain`**, nunca a una sola plataforma, si deben valer en ambas.

## 8. Principios contra el acoplamiento accidental

- Un tipo de Room (`*Entity`, `*Dao`, `PosDatabase`) no puede aparecer en la firma pública de un módulo compartido.
- Un módulo compartido no importa `android.*`, `androidx.*` ni `R`. Hoy se verifica con `rg`; conviene agregar una prueba o un lint cuando exista `:pos-sync-protocol`.
- Mover un archivo a un módulo compartido no cambia su paquete ni su comportamiento. Si hace falta cambiar comportamiento, va en un PR distinto.
- Si una abstracción solo sirve a Desktop, vive en Desktop.
- Cambiar el protocolo, el outbox o el schema v21 de Mobile es una decisión explícita del usuario, nunca un efecto secundario de esta arquitectura.
