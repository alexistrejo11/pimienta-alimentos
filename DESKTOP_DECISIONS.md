# Registro de decisiones — POS Desktop

Cada decisión indica su estado: **Aprobada**, **Descartada**, **Reemplazada** o **Pendiente**. La fecha es la de la conversación en que se tomó.
Arquitectura resultante: [DESKTOP_ARCHITECTURE.md](DESKTOP_ARCHITECTURE.md). Etapas: [DESKTOP_ROADMAP.md](DESKTOP_ROADMAP.md).

---

## DEC-001 — Stack KMP + Compose Multiplatform Desktop

- **Estado:** Aprobada.
- **Decisión:** Desktop se construye en Kotlin y comparte módulos con Android. La UI es Compose Desktop. No se usan Electron, .NET ni JavaFX. Retrofit y OkHttp se quedan en JVM.
- **Matiz posterior (DEC-002):** "compartir" se limita a dominio, protocolo y contratos de hardware. La persistencia no se comparte.

## DEC-002 — Arquitectura híbrida B+C: núcleo compartido, infraestructura por plataforma

- **Estado:** Aprobada (2026-12-21).
- **Contexto.**
  - El spike de Room KMP demostró restricciones en DAOs, transacciones y limpieza (DEC-003).
  - El usuario fijó como prioridad máxima no degradar ni poner en riesgo Mobile.
  - Al revisar el código se vio que las reglas de negocio de los casos de uso **ya están** en `:pos-domain`. Lo que queda en `:app` `domain/usecase/` (~700 líneas) es sobre todo orquestación de persistencia.
  - En cambio, el protocolo de sync sigue en `:app` y debe ser idéntico en las dos plataformas.

### Alternativas evaluadas

Las cifras de líneas son estimaciones a partir de lo medido. El código de datos y orquestación de Mobile suma ~4,160 líneas.

| | A: Room KMP compartido | B: Room independiente | C: contratos y casos de uso compartidos | **Híbrido B+C (elegido)** |
|---|---|---|---|---|
| Cambios en Mobile | ~2,500–3,000 líneas: 100 métodos de DAO a suspend, ~20 consumidores, 15 transacciones, ports, mover Room | ~0 | ~1,500–2,000 líneas: casos de uso sobre puertos y adaptadores nuevos | ~300–500 líneas: mover archivos puros y los internos del payload builder |
| Código nuevo en Desktop | ~400 | ~3,000–3,500, incluido el protocolo | ~1,000, y exige persistencia bloqueante en Desktop (no Room JVM) | ~2,000–2,500 |
| Duplicación | Ninguna | Alta, **incluido el protocolo** | Baja | Orquestación (~1,200–1,500 líneas); protocolo y reglas no |
| Riesgo para Mobile | Alto: camino de cobro, transacciones, hash v21 | Ninguno | Medio-alto: camino crítico recableado | Bajo: verificable en JVM con fixtures golden |
| Pruebas | Casi cada PR exige dispositivo (no hay Robolectric en `:app`) | Fáciles en Desktop | Casos de uso con fakes; adaptadores con dispositivo | Casi todo en JVM |
| Futuro | Las necesidades de Desktop se vuelven migraciones de Mobile (schema común) | Todo se hace dos veces, protocolo incluido | Buena convergencia | Reglas y protocolo una vez; cada schema evoluciona solo |

### Por qué no C pura

Hay un conflicto entre suspend y bloqueante.
- Si los casos de uso compartidos son suspend, Mobile tendría que convertir puertos y transacciones; es el mismo costo de A.
- Si son bloqueantes, Desktop no puede usar Room JVM (solo admite DAOs suspend) sin `runBlocking`.
- Además, las transacciones de escritura intercalan lecturas y escrituras, por ejemplo en `ConfirmSale`. Unos puertos de grano grueso moverían la lógica a los adaptadores, que se duplicarían. Unos de grano fino requieren una abstracción transaccional común, que vuelve a traer el problema de A.

### Por qué no B pura

Duplicaría el protocolo: DTOs, payloads, políticas de error y sesión. Es justo lo que el backend necesita idéntico.

### Consecuencias

Se crea `:pos-sync-protocol` (M2a, M2b y M3). Desktop tiene `:desktop-data` y `:desktopApp`. Mobile conserva su persistencia y su orquestación.

## DEC-003 — No compartir Room entre Android y JVM (se descarta Room KMP compartido)

- **Estado:** Aprobada (2026-12-21). Reemplaza el plan anterior de crear `:pos-data` con Room KMP.
- **Evidencia del spike** (rama `spike/room-kmp`, commit `7a94c54`, 2026-12-21):
  1. Room 2.7.2 **rechaza DAOs bloqueantes** en source sets que apuntan a plataformas no Android. Error de KSP: `Only suspend functions are allowed in DAOs declared in source sets targeting non-Android platforms.` Mobile tiene 106 métodos de DAO, 100 de ellos bloqueantes.
  2. `RoomDatabase.runInTransaction` y `clearAllTables()` **no existen** en el target JVM. Mobile usa `runInTransaction` en 15 sitios y `clearAllTables()` en el reset de capacitación (`PosDatabaseProvider.resetTrainingDatabase`, en `data/local/RuntimeMode.kt`).
  3. En Room KMP una transacción anidada es un `SAVEPOINT`: si falla la interior, solo se revierte la parte interior. En Android una falla interior revierte todo. Es una diferencia semántica real.
  4. Un módulo con Android y JVM a la vez exige KSP 2.3.x, porque KSP 2.2.10-2.0.2 falla con `ClassCastException` sobre el plugin `com.android.kotlin.multiplatform.library`. Implicaría tocar la toolchain de Mobile.
- **Decisión:** Mobile conserva Room Android tal como está. Desktop usa Room JVM en su propio módulo.

## DEC-004 — No adaptar Mobile a las limitaciones de Room JVM

- **Estado:** Aprobada (2026-12-21).
- **Decisión:** no se convierten los DAOs de Mobile a suspend, no se reemplaza `runInTransaction` por `immediateTransaction` y no se reemplaza `clearAllTables()`, todo para satisfacer a Desktop.
- **Motivo.**
  - Son cambios en el camino de cobro con equivalencia solo demostrable en dispositivo.
  - El análisis encontró riesgos nuevos: cancelación de corrutinas durante una escritura, corrutinas que escapan de la transacción y diferencias de anidamiento.
  - El beneficio para Mobile es nulo.
- **Excepción posible, no autorizada:** volver suspend los `ScreenPorts` si se decide compartir holders después de X6. Es de bajo riesgo porque los holders ya llaman con `withContext(io)`, pero requiere una decisión propia.

## DEC-005 — Protocolo de sync compartido y verificado byte por byte

- **Estado:** Aprobada como dirección (2026-12-21). Implementación por etapas: M1 autorizada; M2a, M2b y M3 **no autorizadas**.
- **Decisión.**
  - Las piezas puras del protocolo se mueven a `:pos-sync-protocol` sin cambiar paquetes.
  - El JSON de los payloads se genera con un codificador compartido que recibe tipos neutrales.
  - En Mobile, `OutboxPayloadBuilder` conserva su firma con entidades y delega, así que los casos de uso no cambian.
- **Garantía:** las fixtures golden de M1 exigen JSON **idéntico byte por byte** antes y después de M3.

## DEC-006 — Schema de Desktop independiente

- **Estado:** Aprobada (2026-12-21).
- **Decisión:** Desktop define sus propias entidades y su schema (v1, exportado, con prueba de hash). Replica la semántica de las tablas v21 que necesite.
- **Descartado:** compartir las clases de entidad de Mobile.
  - Mover entidades fuera de `:app` pone en riesgo el identity hash v21, porque el orden de campos determina el `createSql`.
  - También acoplaría la evolución de los dos schemas.

## DEC-007 — Persistencia de Desktop: Room JVM + BundledSQLiteDriver

- **Estado:** Aprobada e implementada en X1 (`pos/desktop-data/`, 2026-12-21).
- **Decisión:** Room 2.7.2 en un módulo solo JVM, `sqlite-bundled`, DAOs suspend y el runner transaccional descrito en la sección 6 de `DESKTOP_ARCHITECTURE.md`.
- **Evidencia de X1:** 17 pruebas JVM en verde (`./gradlew :desktop-data:test`) sobre base en archivo: reapertura, runner y DAOs ligados a la misma base, reset de capacitación sobre las 21 tablas sin tocar producción, venta atómica, rollback por excepción y por `RAISE(ABORT)`, rechazo de anidamiento, "comprobar e insertar" concurrente, `NonCancellable`, colector `Flow` activo que recibe la escritura y el reset, hash v1 fijado y rutas.
- **Evidencia previa (spike):** 16 de 16 pruebas JVM en verde sobre base en archivo:
  - commit y rollback conjuntos;
  - lectura de las propias escrituras dentro de la transacción;
  - propagación de la excepción original;
  - serialización de "comprobar y después insertar" con 8 corrutinas;
  - `Flow` sin estados intermedios;
  - invalidación tras `DELETE` crudo;
  - savepoint anidado;
  - `inTransaction()`;
  - `NonCancellable`.

## DEC-008 — Reset de capacitación en Desktop con DELETE transaccional

- **Estado:** Aprobada como dirección (2026-12-21).
- **Decisión:** borrar las filas de todas las tablas en una `immediateTransaction` sobre la instancia viva, con una prueba que compare la lista de tablas contra el schema exportado. Implementada en X1: el borrado solo es accesible mediante `DesktopDatabaseProvider.resetTrainingDatabase()`.
- **Descartado:** borrar y recrear el archivo. Rompe los `Flow` suscritos a la instancia en caché y es riesgoso con conexiones abiertas.
- Mobile conserva `clearAllTables()`.

## DEC-009 — KSP de Mobile sin cambios

- **Estado:** Aprobada (2026-12-21).
- **Decisión:** Mobile sigue con KSP `2.2.10-2.0.2`. `:desktop-data`, solo JVM, funciona con esa misma versión según el spike.
- **Dato verificado, sin aplicar:** KSP **2.3.16** sí funciona con AGP 9.3.2 + Kotlin 2.2.10 + Room 2.7.2 en un módulo Android + JVM, y en `:app` genera el mismo hash v21. Se probó con un init script temporal, sin tocar el catálogo. Queda solo como referencia.

## DEC-010 — Mantener la protección del schema v21

- **Estado:** Aprobada e implementada (commits `985cf82` y `4fe5b57` en `version2`).
- **Decisión.**
  - Se mantienen `exportSchema = true`, `app/schemas/…/21.json`, `RoomSchemaBaselineTest`, `PosV21FixtureTest` y `PosV21FixtureInstrumentedTest`.
  - Cualquier cambio de hash o la aparición de `22.json` es una decisión revisada, nunca un efecto de un refactor.

## DEC-011 — Planes reemplazados

- **Reemplazado:** el plan original D1–D7, que proponía `:pos-data` con Room compartido.
- **Reemplazado:** el plan revisado D0–D12, que proponía DAOs suspend en Mobile, un `TransactionRunner` con puente `withTransaction` y luego mover Room.
- **Motivo:** ambos alteraban la persistencia de Mobile (DEC-003, DEC-004).
- **Lo que se conserva de esos análisis:** las reglas transaccionales y el patrón de pruebas con `RAISE(ABORT)`, ahora aplicados a Desktop.

## DEC-012 — POS Desktop es un port de Mobile (réplica funcional)

- **Estado:** Aprobada (2026-12-21).
- **Decisión:** POS Desktop es un port de POS Mobile a Desktop y reproduce su comportamiento funcional. No se introducen optimizaciones, reglas de negocio nuevas ni cambios de comportamiento exclusivos de Desktop por preferencias arquitectónicas.
- **Mejoras futuras:** si se identifica una mejora, se documenta como propuesta y se evalúa para ambos proyectos.
- **Diferencias permitidas:** solo las estrictamente técnicas exigidas por la plataforma (por ejemplo, DAOs `suspend`, `NonCancellable` o recuperación de resultado tras cancelación con `operationId`/`findConfirmed()`), siempre que no alteren las reglas de negocio.

## DEC-013 — Extracción parcial de `:pos-sync-protocol` solo con `PinVerifier`

- **Estado:** Aprobada e implementada (2026-12-21).
- **Decisión:** para desbloquear X3b sin duplicar lógica de seguridad ni acoplar Desktop a `:app`, se crea `:pos-sync-protocol` (KMP Android + JVM, con `bouncycastle-provider`) conteniendo únicamente `PinVerifier` en su paquete original (`io.github.alexistrejo.pimienta.pos.data.sync`). El resto de M2a, M2b y M3 sigue sin autorizar.
- **Verificación:** `:pos-sync-protocol:jvmTest` (4/4), `:app:testDebugUnitTest` (219/219), `:desktop-data:test` (17/17) y `:desktopApp:test` (54/54). **Corrección (2026-12-21):** la verificación inicial de `:app:assembleRelease` no ejecutó R8, porque `release` tiene `isMinifyEnabled = false`. R8 se verificó después en M2b, activando la minificación temporalmente (ver incertidumbres).

## DEC-014 — Enrolamiento de Desktop, almacenamiento de tokens y orden de M2/M3 antes de X4

- **Estado:** Aprobada (2026-12-21).
- **Enrolamiento:** el backend acepta Desktop como dispositivo independiente de la sede. `DeviceEnrollRequest` no distingue plataforma, `pos_devices` guarda `last_device_sequence` por dispositivo y `visible_code` (`T{n}`) por sede. Verificado en `DeviceAuthUseCasesImpl.enroll`, `V13__pos_devices.sql` y `PosDevice.java`.
- **Tokens en Desktop:** se usa el almacén seguro del sistema operativo (DPAPI en Windows y libsecret en Linux). Mobile sigue con Android Keystore; no se cambia.
- **Orden:** M2a y M2b antes de X4. M3 se pospone: X4 usa `DesktopOutboxPayloads`, ya validado por los golden de M1, y no se modifica el outbox de Mobile.

---

## Restricciones no negociables para proteger Mobile

1. No modificar el schema v21, las entidades, los índices ni los defaults. No generar migraciones por refactorizaciones.
2. No alterar los DAOs actuales ni las transacciones (`runInTransaction`) que protegen operaciones críticas.
3. No alterar el protocolo de sync, el formato de payloads, el envelope, la idempotencia por `eventId` ni el outbox.
4. No cambiar comportamiento funcional de Mobile por necesidades exclusivas de Desktop.
5. No introducir abstracciones en Mobile sin un beneficio concreto y demostrado.
6. Mover código a módulos compartidos sin cambiar paquete ni comportamiento. Los cambios de comportamiento van aparte.
7. No usar datos personales ni comerciales reales sin anonimizar en fixtures o tests.
8. No usar `runBlocking` ni wrappers bloqueantes para forzar APIs.

## Incertidumbres y supuestos pendientes

| Tema | Estado | Qué hace falta |
|---|---|---|
| El backend permite enrolar Desktop como dispositivo independiente de la sede, con su propio `publicId` y su propia secuencia | **Verificado en código (2026-12-21).** `DeviceEnrollRequest` no distingue plataforma; `DeviceAuthUseCasesImpl.enroll` acepta cualquier `devicePublicId` nuevo; `pos_devices` (V13) guarda `last_device_sequence` por dispositivo. No bloquea X4 | Confirmar en un enrolamiento real de prueba antes del despliegue |
| Código visible y folios de Desktop únicos frente a las tablets de la misma sede | **Verificado en código.** `nextVisibleCode` asigna `T{n+1}` por sede, y el índice único `(headquarter_id, visible_code)` aplica a dispositivos no revocados | Ninguna para X4 |
| Pruebas instrumentadas de Stage A y Stage B (`ShiftOpeningComposeTest`, `PosV21FixtureInstrumentedTest`) y los demás `androidTest` | **Pendientes de dispositivo** | Waydroid (`make play`) o tablet, y luego `./gradlew :app:connectedDebugAndroidTest` |
| Reglas de R8/ProGuard al mover clases de Retrofit y serialization a otro módulo (M2b) | **Verificado con minificación temporal (2026-12-21).** R8 conserva la interfaz `DeviceApi`, sus métodos anotados, los `$$serializer` de los modelos y las reglas de consumidor de Retrofit y kotlinx.serialization. `release` sigue con `isMinifyEnabled = false`, así que R8 no corre en el APK entregado | Decidir si se activa R8 en release (cambio de build aparte) y probar el APK minificado en un dispositivo |
| Envelope (`OutboxEventEntity.toEnvelope` en `PosSyncPipeline.kt:287`): compartirlo en M3 o después | Abierto | Decidir al planear M3; M1 ya captura su golden |
| Ubicación final de `PinVerifier` (`:pos-sync-protocol` frente a `:pos-domain`) | **Resuelto:** `:pos-sync-protocol` (DEC-013) | Ninguna |
| Librería nativa de `sqlite-bundled` en el hardware real de sede (Windows x64 / Lubuntu, arquitectura exacta) | No verificado (X1 solo se probó en JVM Linux) | Probar en la PC real de la sede antes del primer empaquetado de Desktop |
| Compartir holders y presentación con Desktop | Diferido | Punto de decisión después de X6 |
