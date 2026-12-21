# Handoff — POS Desktop

> **Para el agente que retoma el trabajo.** Este documento basta para continuar sin el historial de la conversación anterior.
> Estado verificado contra el repositorio el **2026-12-21**. Si algo no coincide con lo que ves, confía en el repositorio y reporta la diferencia.

## 0. Lo esencial en 10 líneas

1. Repositorio: `/home/alexis/homelab/projects/pimienta_alimentos/pimienta-alimentos`. El POS Android vive en `mobile/pos` (proyecto Gradle `pos`).
2. **POS Mobile está en producción y cobra ventas reales. No se arriesga para habilitar Desktop.**
3. Arquitectura aprobada: **híbrida B+C**. Se comparten dominio, protocolo y contratos de hardware; la persistencia va por plataforma. Mobile conserva Room Android, DAOs, transacciones y schema v21.
4. Room KMP compartido está **descartado** (ver `DESKTOP_DECISIONS.md`, DEC-003 y DEC-004).
5. **M0 y M1 completadas** (2026-12-21): docs en `1cf1e51`, golden del protocolo en `b587d50`. M1 espera revisión del usuario.
6. **No autorizado:** M2a, M2b, M3 y X1–X6. Pide aprobación antes de empezar cualquiera.
7. Bloqueo externo: confirmar que el backend permite enrolar Desktop como dispositivo independiente de la sede. Bloquea X4.
8. Rama de trabajo: `version2`. El spike Room KMP quedó commiteado en `spike/room-kmp` (`7a94c54`), solo como referencia. No borres ramas ni descartes cambios sin preguntar (sección 4).
9. Gradle necesita red y suficiente memoria; ver las limitaciones del entorno en la sección 10.
10. Commits atómicos según `.agents/skills/pimienta-git-commits/SKILL.md`.

## 1. Orden de lectura

1. **Este documento**, completo.
2. `AGENTS.md` (raíz) y `mobile/pos/AGENTS.md`, con las convenciones del repo y del POS.
3. `.agents/skills/pimienta-git-commits/SKILL.md`, antes de cualquier commit.
4. `DESKTOP_ROADMAP.md`: etapas, autorización y criterios de M0 y M1.
5. `DESKTOP_ARCHITECTURE.md`: módulos y dependencias permitidas y prohibidas.
6. `DESKTOP_DECISIONS.md`: por qué se eligió B+C y las restricciones no negociables.
7. `DESKTOP_ANALSYS.md`: roadmap histórico (Fases 0–5) y registro de avance (sección 10). Consulta por secciones; no hace falta leerlo entero para M0 y M1.
8. Para M1: `mobile/pos/app/src/main/java/io/github/alexistrejo/pimienta/pos/data/sync/OutboxPayloadBuilder.kt`, `PosSyncPipeline.kt` (función `toEnvelope`, línea 287) y `mobile/pos/app/src/test/java/io/github/alexistrejo/pimienta/pos/data/sync/OutboxPayloadBuilderTest.kt`.

## 2. Contexto del proyecto

- **Pimienta Alimentos:** software operativo de una empresa de alimentos. Monorepo con `backend/` (Spring Boot), `web/` (Angular) y `mobile/pos/` (POS Android Compose para cafeterías escolares).
- **POS Mobile:** las tablets abren turno, venden, cobran, imprimen tickets ESC/POS, sincronizan un outbox idempotente con la Device API y cierran turno (Corte Z). Tiene dos bases locales: `pimienta-pos-production.db` y `pimienta-pos-training.db`.
- **Objetivo de Desktop:** un POS de caja para PC (Windows y Lubuntu) en una sede nueva, con las mismas reglas e invariantes que la tablet, el mismo protocolo hacia el backend y hardware de PC (impresora POS-5890A por USB/COM, lector Shawty en USB-COM). Stack: Kotlin + Compose Desktop.

## 3. Estado real de la implementación

Clasificación usada: **[V]** implementado y verificado · **[D]** implementado, pendiente de prueba en dispositivo · **[A]** analizado y aprobado · **[P]** propuesto, no autorizado · **[E]** pendiente de confirmación externa.

| Elemento | Estado | Evidencia |
|---|---|---|
| Fase 1: refactor Android (Trabajos 1–5: `:pos-domain`, `:pos-hardware-api`, puertos, casos de uso, holders UDF) | [V], con instrumentados pendientes | `DESKTOP_ANALSYS.md` §10. Validado a mano por el usuario en tablet según ese documento |
| `:pos-domain` (KMP Android + JVM, `jvmSharedMain`) | [V] | Existe en `mobile/pos/pos-domain/`, incluido en `settings.gradle.kts` |
| `:pos-hardware-api` | [V] | Existe en `mobile/pos/pos-hardware-api/` |
| Stage A: `AccessHolder` (apertura de turno fuera de `MainActivity`) | [V] en JVM; [D] el test instrumentado | Commits `2a7da4f` y `07eea5a`. `:app:testDebugUnitTest` dio 194 tests y 0 fallos (incluye `AccessHolderTest`, 9). El usuario lo probó a mano sin problemas. `ShiftOpeningComposeTest` sin ejecutar |
| Stage B: protección del schema v21 | [V] en JVM; [D] el test instrumentado | Commits `985cf82` y `4fe5b57`. `:app:test`, `:app:assembleDebug` y `:app:compileDebugAndroidTestKotlin` en verde, con 202 tests. `PosV21FixtureInstrumentedTest` sin ejecutar |
| Stage C: spike Room KMP | [V], en rama desechable y sin commit | Sección 6 |
| Arquitectura híbrida B+C | [A] | `DESKTOP_DECISIONS.md`, DEC-002 |
| M0 (documentación) | [V] | Commit `1cf1e51` |
| M1 (golden del protocolo) | [V], pendiente de revisión | Commit `b587d50`: `OutboxPayloadGoldenTest` (17) y `app/src/test/resources/golden/outbox/` |
| M2a, M2b, M3, X1–X6 | [P], **no autorizadas** | `DESKTOP_ROADMAP.md` |
| Enrolamiento de Desktop como dispositivo independiente | [E] | Bloquea X4 |
| `:desktopApp` (bootstrap X0) | [V] en Linux; Windows sin probar | Ventana Hello World; comandos en `DESKTOP_ROADMAP.md`, X0 |
| `:pos-sync-protocol`, `:desktop-data` | [P], **no existen** | — |

### Archivos de Stage A (commit `2a7da4f`, más `07eea5a`)

Rutas bajo `mobile/pos/app/src/`:
- `main/java/io/github/alexistrejo/pimienta/pos/presentation/AccessHolder.kt` (nuevo): `AccessStage`, `shiftAuthorizers`, `allowedShiftAssignees`, `AccessUiState`, `AccessHolder` y el snapshot JSON (no guarda `busy`).
- `main/.../presentation/ScreenPorts.kt`: puerto `ShiftOpeningOperations` y campo `ScreenPorts.shiftOpening`.
- `main/.../app/AndroidScreenPorts.kt`: `shiftOpening = repository`.
- `main/.../domain/PosRepository.kt`: implementa `ShiftOpeningOperations`.
- `main/.../MainActivity.kt`: `Access(...)` usa el holder con `rememberSaveable` + `Saver`.
- `test/.../presentation/AccessHolderTest.kt` (nuevo, 9 tests); `test/.../domain/ShiftOpeningPolicyTest.kt` (solo un import).
- `androidTest/.../ShiftOpeningComposeTest.kt`: usa `ScreenPorts`. En `07eea5a` la expectativa pasa de `500L` a `50_000L`, porque `Money.fromInput("500")` da 50,000 centavos.

### Archivos de Stage B (commits `985cf82` y `4fe5b57`)

- `mobile/pos/app/src/main/java/io/github/alexistrejo/pimienta/pos/data/local/PosDatabase.kt`: solo `exportSchema = true`. La versión sigue en 21.
- `mobile/pos/app/build.gradle.kts`:
  - `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`;
  - entradas de tests `schemas` y `src/androidTest/assets/fixtures`;
  - `testImplementation(libs.sqlite.jdbc)`.
- `mobile/pos/gradle/libs.versions.toml`: `sqliteJdbc = "3.49.1.0"`, solo para tests.
- `mobile/pos/app/schemas/io.github.alexistrejo.pimienta.pos.data.local.PosDatabase/21.json`: `identityHash` = `1c12ae8839f6149404b63720eed89235` (hash legacy `89e06b6f52ac1e9c8fda2e33d5aec032`).
- `mobile/pos/tools/db-fixtures/generate_v21_fixture.py`: generador determinista y anonimizado. Construye la base desde los `createSql` de `21.json` y se niega a correr si el hash difiere.
- `mobile/pos/app/src/androidTest/assets/fixtures/pos-v21-fixture.db`: SHA-256 `3d1ff00115f3497dad3ae4562dba398872bf5161b95a0468f483d9e9dbc68249`. Contiene 2 turnos, 5 ventas, 10 eventos de outbox (4 pendientes) y 6 print jobs (3 pendientes). Los hashes de PIN son `fixture-not-a-real-pin-hash`.
- `mobile/pos/app/src/test/java/io/github/alexistrejo/pimienta/pos/data/local/RoomSchemaBaselineTest.kt` (3 tests): hash en `21.json`, hash en el `PosDatabase_Impl` generado y que solo exista `21.json`.
- `mobile/pos/app/src/test/java/io/github/alexistrejo/pimienta/pos/data/local/PosV21FixtureTest.kt` (5 tests, con sqlite-jdbc).
- `mobile/pos/app/src/androidTest/java/io/github/alexistrejo/pimienta/pos/data/local/PosV21FixtureInstrumentedTest.kt`: **sin ejecutar**.

Limitaciones conocidas de Stage B:
- La fixture representa una instalación v21 nueva, no una base migrada.
- No hay un test completo de migración v1→v21.
- Los payloads del outbox de la fixture son ilustrativos.

## 4. Git y working tree (verificado el 2026-12-21)

- **Rama de trabajo:** `version2`. Contiene los 4 commits de Stages A y B y, desde M0/M1, los commits de documentación y golden:
  - `07eea5a` `fix(pos): expect 50000 centavos in shift opening compose test`
  - `2a7da4f` `refactor(pos): move shift opening flow into AccessHolder`
  - `985cf82` `chore(pos): export room v21 schema for integrity checks`
  - `4fe5b57` `test(pos): add anonymized v21 fixture and schema baseline guards`
- **`spike/room-kmp`:** `version2@4fe5b57` + `7a94c54` `test(pos): add room kmp persistence spike` (módulo `:pos-data-spike`, `include` en `settings.gradle.kts` y `sqlite-bundled` en el catálogo). Referencia para X1; no se mergea. No borrar la rama.
- La `version2` local va por delante de `origin/version2` y **no se ha hecho push**. No hagas push sin pedido del usuario.
- **`main`** apunta a `83686e6` (`version 2.5.0: add Sorbo Café sede page`). No se trabaja en `main`.
- **Cambios ajenos sin commit en el working tree (no tocar ni commitear):** `.agents/skills/pimienta-git-commits/SKILL.md` (cambio previo del usuario) y `web/MENU_ESM_K.csv`, `web/plantilla.html`, `web/public/sorbo.jpeg`, `web/public/sorbo.png`.
- `mobile/pos/pos-data-spike/build/` puede quedar en disco en `version2`; está ignorado por `.gitignore` y Gradle no lo incluye.

Además, en `/tmp/ksp-override.init.gradle.kts` hay un init script temporal del spike, que fuerza KSP 2.3.16. **No lo uses** para el trabajo normal.

## 5. Versiones verificadas (de `mobile/pos/gradle/libs.versions.toml` y del entorno)

| Herramienta / dependencia | Versión |
|---|---|
| AGP | 9.3.2 |
| Kotlin (catálogo) | 2.2.10 |
| KSP | 2.2.10-2.0.2 |
| Room | 2.7.2 (con `room-ktx` y `room-testing`) |
| Compose BOM | 2026.02.01 |
| Retrofit | 3.0.0 · OkHttp 5.1.0 · MockWebServer 5.1.0 |
| kotlinx.serialization | 1.8.1 · coroutines 1.9.0 |
| BouncyCastle | 1.80 |
| WorkManager | 2.10.2 |
| sqlite-jdbc (solo tests) | 3.49.1.0 |
| sqlite-bundled | 2.5.1 (**solo en el spike, sin commit**) |
| Gradle wrapper | 9.7.1 |
| JDK local | OpenJDK 25 (Temurin 25+36) |
| Python | 3.12.3 (generador de fixtures) |
| Android | compileSdk 37, minSdk 26, JVM target 11 |

`gradle.properties`: `org.gradle.jvmargs=-Xmx2048m`, `org.gradle.configuration-cache=true`, `android.disallowKotlinSourceSets=false`, `kotlin.mpp.applyDefaultHierarchyTemplate=false`.

## 6. Resultados del spike Room KMP (Stage C, rama `spike/room-kmp`, sin commit)

Ejecutado el 2026-12-21. Todo fue experimental y **no** se aplicó a producción.

- **Restricciones confirmadas:**
  - Room 2.7.2 no admite DAOs bloqueantes fuera de Android;
  - `runInTransaction` y `clearAllTables()` no existen en JVM;
  - en `androidMain` siguen disponibles `runInTransaction`, `clearAllTables` y `openHelper`.
- **KSP:**
  - 2.2.10-2.0.2 funciona en un módulo **solo JVM**: compiló y pasaron las primeras 3 pruebas;
  - con el plugin `com.android.kotlin.multiplatform.library` falla con `ClassCastException` y no crea `kspAndroid`;
  - 2.3.16, fijado solo en el módulo del spike, crea `kspAndroid` y `kspJvm` y compila `androidMain`;
  - con un init script temporal, `:app` compilado con KSP 2.3.16 generó el **mismo** hash v21 y pasaron `RoomSchemaBaselineTest` (3 de 3) y `PosV21FixtureTest` (5 de 5);
  - no se verificaron la suite completa, `assembleRelease` ni las pruebas instrumentadas con 2.3.16.
- **`SpikeRoomJvmTest`**, 16 de 16 en verde, con `BundledSQLiteDriver` y base en archivo:
  - DAO suspend;
  - reapertura;
  - commit y rollback conjuntos de venta + outbox;
  - valor de retorno;
  - savepoint anidado;
  - `Flow` sin estados parciales;
  - 8 transacciones concurrentes de "comprobar y después insertar" que dejan una sola fila;
  - reset con `DELETE` y con archivo;
  - lectura de las propias escrituras;
  - excepción original sin envoltura;
  - `inTransaction()`;
  - `DELETE` crudo que invalida `Flow`;
  - cancelación a mitad de transacción, que terminó completa sin commit parcial (detalle de implementación, no contrato);
  - `NonCancellable`.
- El comando del spike, válido solo en esa rama con sus cambios presentes, fue `./gradlew :pos-data-spike:jvmTest :pos-data-spike:compileAndroidMain`.
- **Uso actual:** referencia técnica para X1. Las conclusiones están en `DESKTOP_ARCHITECTURE.md` §6.

## 7. Pruebas: ejecutadas y pendientes

| Prueba | Resultado | Cuándo |
|---|---|---|
| `:app:testDebugUnitTest` (Stage A) | 194 tests, 0 fallos | 2026-12-21 |
| `:app:test` + `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` (Stage B) | 202 tests en verde; compilación OK | 2026-12-21 |
| `:pos-domain:jvmTest` | 98 tests | Último dato registrado en `DESKTOP_ANALSYS.md` §10 (Trabajos 4–5); no se reejecutó en Stages A y B |
| `:pos-hardware-api:jvmTest` | 7 tests | Igual que el anterior |
| Spike: `SpikeRoomJvmTest` | 16 de 16 | 2026-12-21 |
| Spike: `:app` con KSP 2.3.16 (`RoomSchemaBaselineTest`, `PosV21FixtureTest`) | 3 de 3 y 5 de 5 | 2026-12-21 |
| M1: `OutboxPayloadGoldenTest` | 17 de 17; un golden alterado falla | 2026-12-21 |
| Compuerta base tras M1 (`:pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test`) | `:app` 219, `:pos-domain` 98, `:pos-hardware-api` 7; 0 fallos | 2026-12-21 |
| **Instrumentados** (`:app:connectedDebugAndroidTest`, incluidos `ShiftOpeningComposeTest` y `PosV21FixtureInstrumentedTest`) | **No ejecutados** | Sin dispositivo ni Waydroid |
| `:app:assembleRelease` local | **No verificado** en estas etapas | CI lo construye en su job de release |

`app/build/` se limpió con `:app:clean` en M1; ya no contiene código del spike.

## 8. Comandos relevantes

Todos desde `mobile/pos`:

```bash
# Compuerta base (igual que CI)
./gradlew :pos-domain:jvmTest :pos-hardware-api:jvmTest :app:test --no-daemon

# Guardas del schema v21
./gradlew :app:testDebugUnitTest --tests '*RoomSchemaBaselineTest' --tests '*PosV21FixtureTest' --no-daemon

# Golden del protocolo (M1)
./gradlew :app:testDebugUnitTest --tests '*OutboxPayloadGolden*' --no-daemon

# Compilación
./gradlew :app:assembleDebug :app:compileDebugAndroidTestKotlin --no-daemon

# Instrumentados (requiere Waydroid o tablet)
make play          # en otra terminal; queda adjunto
./gradlew :app:connectedDebugAndroidTest

# Si falta memoria (máquina de ~7 GB, otros procesos ocupan RAM)
./gradlew --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=768m" \
  -Pkotlin.compiler.execution.strategy=in-process <tareas>

# Resultados reales (no confíes en una salida truncada)
ls app/build/test-results/testDebugUnitTest/   # XML con tests/failures/errors
```

Regenerar la fixture v21, solo si se pide; el SHA debe salir igual: `python3 tools/db-fixtures/generate_v21_fixture.py`.

## 9. Restricciones que no deben romperse

Ver `DESKTOP_DECISIONS.md`, sección "Restricciones no negociables". Resumen:
- no tocar el schema v21, las entidades, los DAOs, `runInTransaction`, las migraciones, el protocolo, el envelope ni el outbox de Mobile;
- no cambiar el comportamiento de Mobile por Desktop;
- no usar datos reales sin anonimizar;
- no usar `runBlocking` ni wrappers bloqueantes;
- no trabajar en `main` ni hacer push o commits sin pedido;
- no borrar ramas.

Convenciones:
- comentarios en Kotlin cortos y en inglés, que digan qué hace cada bloque (`mobile/pos/AGENTS.md`);
- no inventar reglas de producto que contradigan `mobile/pos/docs/product/`;
- skill de UI: `mobile/pos/.agents/skills/pimienta-pos-ui/SKILL.md`;
- no cambiar la resolución de Waydroid;
- commits: `type(scope): subject` en inglés, con scope `pos`, atómicos.

## 10. Limitaciones conocidas del entorno

- El sandbox de comandos falla al iniciar. Los comandos de Gradle y git necesitan ejecutarse sin sandbox (permiso `all`).
- La caché de Gradle está en `/tmp/cursor-sandbox-cache/...`. `--offline` falla, así que los builds necesitan red.
- La memoria es limitada (unos 7 GB y a veces solo ~1 GB libre). El daemon de Gradle ha muerto por falta de memoria; usa `--no-daemon` y las banderas de la sección 8.
- Si se encadena `| tail` o `| grep`, se pierde el código de salida de Gradle. Verifica los XML de resultados.
- No hay dispositivo Android ni emulador. No hay Robolectric en `:app`, así que todo lo que toque Room Android solo se verifica con instrumentados.
- La revisión automática de comandos puede bloquear builds o ediciones de configuración si parecen fuera de alcance. No hay que esquivarla con otra vía: hay que solicitar la aprobación del usuario.

## 11. Riesgos técnicos

| Riesgo | Mitigación |
|---|---|
| Deriva del protocolo entre Mobile y Desktop | Golden de M1, codificador único en M3, validación de los golden desde Desktop |
| Deriva de invariantes en la orquestación duplicada | Invariantes escritos (`DESKTOP_ARCHITECTURE.md` §7) y probados en cada plataforma |
| R8 rompe Retrofit o serialization al mover clases (M2b) | `assembleRelease` y smoke test del APK release en M2b |
| Instrumentados de Mobile nunca ejecutados | Correrlos antes de cualquier release de Mobile |
| Nativos de `sqlite-bundled` en el hardware de sede | Probar en la PC real durante X1 o la Fase 3 |
| Que el backend no acepte Desktop como dispositivo independiente | Bloqueo explícito de X4; confirmar antes |
| Mezclar cambios del spike con trabajo real | Apartarlos antes de M1 (sección 4) |

## 12. Preguntas pendientes para el usuario

1. ~~Apartar el spike~~: commiteado en `spike/room-kmp` (`7a94c54`); la rama se conserva.
2. ~~Commitear los documentos~~: commiteados en `version2` (`1cf1e51`).
3. Confirmación del backend: ¿Desktop puede enrolarse como dispositivo independiente de la sede, con su propio `publicId` y su propia secuencia? Bloquea X4.
4. ¿Cuándo habrá Waydroid o tablet para correr los instrumentados pendientes?

## 13. Instrucciones operativas para el agente que retoma

1. Lee los documentos en el orden de la sección 1.
2. Verifica el estado con `git branch --show-current`, `git status --short` y `git log --oneline -5 version2`. Si difiere de la sección 4, repórtalo antes de actuar.
3. **M0:** revisa la coherencia de los documentos contra el repo y corrige solo documentación. Pregunta al usuario las preguntas 1 y 2 de la sección 12 si bloquean.
4. **M1:**
   - aparta los cambios del spike con la confirmación del usuario;
   - trabaja sobre `version2` y ejecuta `:app:clean`;
   - crea el test y los golden según `DESKTOP_ROADMAP.md`, sin tocar `src/main`;
   - corre las pruebas y verifica los XML;
   - comprueba que un golden alterado hace fallar el test, y reviértelo.
5. **Detente** después de M1 y presenta:
   - archivos creados;
   - casos cubiertos;
   - resultados de las pruebas con sus conteos;
   - confirmación de que no hubo cambios de producción (`git diff --stat`);
   - riesgos.
6. No inicies M2a, M2b, M3 ni X1–X6, aunque parezcan triviales. No hagas commits ni push salvo que el usuario lo pida.
7. Al terminar, actualiza el registro de avance (`DESKTOP_ANALSYS.md` §10) y este handoff con el estado real.
