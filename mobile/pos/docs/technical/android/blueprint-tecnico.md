# Blueprint técnico

## Estado actual

El POS es una aplicación Android nativa en producción, escrita en Kotlin y Jetpack Compose:

- un único módulo Gradle, `:app`;
- `minSdk 26`;
- catálogo de versiones en `gradle/libs.versions.toml`;
- persistencia Room, sincronización Device API e integración de impresión;
- caja local-first usada para cobrar ventas.

## Estructura de paquetes

Se conserva un único módulo y se usan paquetes explícitos:

```text
app/src/main/java/io/github/alexistrejo/pimienta/pos/
├── app/
│   ├── PosApplication.kt
│   ├── AppContainer.kt
│   └── navigation/
├── core/
│   ├── model/
│   ├── money/
│   ├── time/
│   └── result/
├── data/
│   ├── local/
│   │   ├── db/
│   │   ├── entity/
│   │   ├── dao/
│   │   └── transaction/
│   ├── repository/
│   ├── seed/
│   ├── sync/
│   └── remote/
├── domain/
│   ├── sale/
│   ├── shift/
│   ├── inventory/
│   ├── auth/
│   └── printing/
├── hardware/
│   ├── scanner/
│   └── printer/
├── feature/
│   ├── access/
│   ├── shift/
│   ├── sale/
│   ├── manager/
│   └── status/
└── ui/
    ├── theme/
    ├── components/
    └── state/
```

La estructura no obliga a crear carpetas vacías. Cada paquete aparece cuando exista una clase real que le corresponda.

## Responsabilidad de cada límite

- `feature`: Compose, ViewModels, eventos de usuario y estado de pantalla.
- `domain`: reglas de negocio y casos de uso sin referencias a Compose, Room, HTTP o Android.
- `data/local`: persistencia Room, DAOs y transacciones.
- `data/repository`: puente entre dominio y almacenamiento; combina local y remoto.
- `data/sync`: Outbox, cursores, workers y políticas de reintento.
- `hardware`: implementación de contratos para lector e impresora; no decide reglas de venta.
- `app`: composición de dependencias manual, navegación y configuración de aplicación.

## Inyección de dependencias

El POS usa un `AppContainer` manual y explícito. Es suficiente para crear base de datos, repositorios, casos de uso y adaptadores sin añadir un framework de DI.

Hilt u otro framework solo se evaluará si el grafo de dependencias o las pruebas dejan de ser mantenibles. No se añade por anticipación.

## Dependencias

Las versiones se resuelven en `libs.versions.toml` y deben ser compatibles con el AGP/Kotlin existentes. No se deben copiar números de versión obsoletos a código o documentación.

### Base local

- `lifecycle-viewmodel-compose` y estado lifecycle-aware para ViewModels Compose.
- `navigation-compose` solo si la navegación real ya supera una actividad/panel controlable manualmente.
- Room runtime, KTX y compilador mediante KSP para base local.
- `kotlinx-coroutines-test` para reglas y casos de uso asíncronos.
- Room testing para verificar transacciones y queries relevantes.

### Trabajo durable

- WorkManager KTX para reanudar impresión y sincronización durables.

Las tablas `outbox_event` y `print_job` acompañan la venta confirmada. Así ningún hecho histórico requiere una migración artificial para poder sincronizarse.

### Backend

- cliente HTTP y serialización JSON contra el contrato de Spring Boot;
- autenticación/credenciales de dispositivo mediante APIs de Android Keystore, sin dependencia adicional si no se necesita;
- no se añade SDK de Mercado Pago.

### Periféricos

- Fase 3A: contratos, fakes, encoder ESC/POS, perfiles, estados y worker de
  impresión, sin depender de un modelo físico.
- Fase 3B: APIs Android para USB, red TCP/IP o Bluetooth serial únicamente según
  el hardware validado.
- El transporte se implementa separado del protocolo: por ejemplo,
  `TcpPrintTransport` puede enviar ESC/POS por RAW TCP y un transporte USB puede
  enviar los mismos bytes por endpoints bulk.
- La detección USB puede identificar VID/PID e interfaces, pero no garantiza que
  el equipo entienda ESC/POS. La configuración debe confirmar el perfil mediante
  una prueba de impresión.
- SDK de fabricante solo si la prueba con hardware demuestra que aporta una
  integración estable y el transporte/protocolo común no es suficiente.
- No se agrega una dependencia Bluetooth genérica sin conocer el lector real.

## Reglas de construcción

1. Ninguna pantalla consulta directamente una API.
2. Ningún composable escribe directamente en Room.
3. La confirmación de venta vive en un caso de uso y una transacción local.
4. Todas las cantidades monetarias usan representación exacta, nunca `Float` o `Double`.
5. Todo hecho confirmado crea una fila de auditoría/Outbox dentro de la misma transacción cuando aplique.
6. Las dependencias nuevas requieren una necesidad de fase y una prueba asociada.
7. Los ejemplos y datos seed no se empaquetan en builds de producción.

## Extracción futura de módulos

La extracción de módulos KMP (Android + JVM) comenzó con `:pos-domain` (reglas puras, modelos DTO y puertos) y `:pos-hardware-api` (contratos de periféricos y encoder ESC/POS). El resto de la extracción (`:pos-data`, `:pos-ui-shared`) corresponde a la Fase 2 del plan de soporte Desktop.
