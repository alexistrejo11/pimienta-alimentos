# Entorno de desarrollo Android

El POS se puede compilar y probar en Linux **sin Android Studio**. Studio es
pesado y aquí el objetivo de desarrollo local es instalar y abrir la app en un
dispositivo de prueba. En Linux esa prueba se hace con el Android SDK en línea
de comandos, Gradle Wrapper, ADB y Waydroid. El `Makefile` de `mobile/pos`
automatiza el arranque del dispositivo y el equivalente al Play de Studio.

Android Studio queda como opción para quien ya lo tenga. En Linux el flujo
canónico es el de esta guía.

Agentes: si el host es Linux, usa este flujo. Trabaja desde `mobile/pos`. No
pidas instalar Android Studio para compilar, instalar o abrir el POS.

## Por qué existe este flujo

Linux Mint de este entorno corre en X11 (Cinnamon). Waydroid necesita un
compositor Wayland. Por eso el `Makefile` abre **Weston anidado** dentro de la
sesión X11, conecta Waydroid a ese compositor y muestra Android en una ventana.

La terminal normal de Mint **no** tiene `WAYLAND_DISPLAY`. Weston, en este
equipo, escucha en `wayland-1`. Si Waydroid arranca sin esa variable, asume
`wayland-0`, el socket no existe y la UI no aparece. El helper
`.make/waydroid-dev.sh` detecta el socket real de Weston y exporta
`WAYLAND_DISPLAY` antes de `waydroid session start` y `waydroid show-full-ui`.

Si la sesión de Waydroid sigue `RUNNING` pero Weston ya se cerró, ADB todavía
responde y `am start` falla con
`android.view.Surface$OutOfResourcesException: DEAD_OBJECT`. `make play` y
`make run` detectan ese estado y reinician el stack antes de abrir el POS.

## Requisitos del host Linux

Sistema de referencia de este flujo: **Linux Mint 22.3**, sesión **X11**,
`DISPLAY=:0`.

| Requisito | Para qué | En este equipo |
| --- | --- | --- |
| `make`, `bash` | Targets del `Makefile` | GNU Make 4.3 |
| JDK | Compilar con AGP | CI usa JDK 17. En local hay un JDK LTS compatible; Gradle Wrapper no necesita `gradle` ni `kotlinc` globales |
| Android SDK | Compilar e instalar | `~/Android/Sdk` vía `ANDROID_HOME` o `local.properties` (`sdk.dir`) |
| `platforms;android-37` | `compileSdk` / `targetSdk` 37 | `~/Android/Sdk/platforms/android-37.0` |
| build-tools | AAPT2 y empaquetado | `~/Android/Sdk/build-tools/36.0.0` |
| platform-tools | `adb` | `~/Android/Sdk/platform-tools/adb` |
| Weston | Compositor Wayland anidado sobre X11 | Weston 13 |
| Waydroid | Android de prueba | Waydroid 1.6.3, contenedor `waydroid-container` |
| kernel binder | Contenedor Android | módulo `binder_linux` y `/dev/binderfs` |
| `python3` | CLI de Waydroid | el del sistema |

`sdkmanager` no es obligatorio si el SDK ya está instalado. Sirve para bajar
platform-tools, la plataforma 37 y build-tools sin abrir Studio.

`aapt2` lo aporta el SDK/AGP durante el build. Si el daemon de AAPT2 o la
configuration cache de Gradle se corrompen, usar `make repair-build`.

No fijar una ruta absoluta de Java en el repositorio. `JAVA_HOME` puede venir
de SDKMAN, del JDK del sistema u otra instalación local.

### SDK mínimo

`mobile/pos/local.properties` no se versiona. Debe apuntar al SDK:

```properties
sdk.dir=/home/<usuario>/Android/Sdk
```

También vale exportar:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
```

El `Makefile` busca `adb` primero en `~/Android/Sdk/platform-tools/adb` y
después en el `PATH`.

### Waydroid, una sola vez

Waydroid no viene en los repos base de Mint. Instalación habitual:

```bash
curl -s https://repo.waydro.id | sudo bash
sudo apt install waydroid weston make
sudo waydroid init
sudo systemctl enable --now waydroid-container
```

Comprobar:

```bash
systemctl is-active waydroid-container
waydroid status
ls /dev/binderfs
```

La IP habitual del contenedor es `192.168.240.112`. ADB se conecta a
`192.168.240.112:5555`. Si la IP cambia, `waydroid status` la muestra cuando la
sesión está `RUNNING`. Se puede forzar con `WAYDROID_IP` o `ADB_TARGET`.

La primera conexión ADB puede pedir aceptar la huella RSA dentro de Android.

## Compilar sin dispositivo

Desde `mobile/pos`:

```bash
./gradlew :app:assembleDebug
./gradlew :app:test
```

El APK debug queda en `app/build/outputs/apk/debug/app-debug.apk`.
`applicationId` de debug: `io.github.alexistrejo.pimienta.pos` (sin sufijo
`.debug`). Actividad de arranque: `.MainActivity`.

## Flujo diario en Linux

Desde `mobile/pos`, en una terminal normal de Mint/X11:

```bash
make init    # prende Weston, sesión Waydroid, ADB y la UI
make play    # init si hace falta, compila, instala y abre el POS
make run     # init si hace falta, reinstala el último APK y abre el POS
make stop    # apaga Weston y la sesión
```

`make ui` es alias de `make init`.

`make init` siempre reinicia el stack: detiene Weston/sesión previos, abre
Weston anidado, arranca `waydroid session start` contra el socket de Weston,
espera `sys.boot_completed=1`, conecta ADB y ejecuta `waydroid show-full-ui`.

`make play` reutiliza el dispositivo si Weston, el socket Wayland y la sesión
siguen vivos. Si el compositor murió, reinicia el stack. Después compila,
instala con `adb install -r` y lanza la app. `make run` hace lo mismo **sin**
llamar a Gradle; exige que el APK debug ya exista.

`make init`, `make play` y `make run` quedan **adjuntos a la terminal**. El
comando no retorna: Weston y la sesión viven mientras esa ejecución sigue
abierta. Ctrl+C apaga Weston y la sesión.

Atajos:

| Comando | Efecto |
| --- | --- |
| `make help` | Lista targets y variables |
| `make status` | Weston, socket, `waydroid status`, `adb devices` |
| `make check-ui` | Diagnóstico de UI; no arranca el dispositivo |
| `make logs` | `logcat` del paquete y `AndroidRuntime` |
| `make reverse PORT=8080` | El POS ve el backend local en `127.0.0.1:8080` |
| `make stop-gradle` | `./gradlew --stop` |
| `make repair-build` | Limpia AAPT2/configuration-cache y `./gradlew :app:clean` |

Variables:

```bash
make play WAYDROID_IP=192.168.240.112
make play ADB_TARGET=192.168.240.112:5555
make reverse PORT=8080
```

PIDs de runtime viven en `.make/run/` y no se versionan.

## Ciclo de vida del dispositivo

- `make init`, `make play` y `make run` se quedan en primer plano, adjuntos a
  la terminal que los lanzó.
- Mientras ese comando sigue corriendo, Weston y la sesión Waydroid siguen
  vivos.
- Ctrl+C, o cerrar esa ejecución, apaga Weston y la sesión.
- `make stop` apaga el stack desde otra terminal si hiciera falta.
- El servicio `waydroid-container` puede seguir activo; es el contenedor del
  sistema, no la ventana de prueba.
- `make logs` y `make reverse` conviene correrlos en otra terminal mientras
  `make play` sigue adjunto.

No hace falta abrir otra terminal para Weston ni entrar a la terminal interna
de Weston.

## Restricciones

- No cambiar `persist.waydroid.width`, `persist.waydroid.height` ni `wm size`
  desde el `Makefile` ni a mano durante este flujo. Eso ya rompió la UI de
  Waydroid en este equipo.
- No asumir que `WAYLAND_DISPLAY=wayland-0`. En Mint/X11 con Weston anidado el
  socket suele ser `wayland-1`.
- No tratar `Session: RUNNING` como UI lista. Hace falta Weston vivo y su
  socket Wayland.
- El contenedor Waydroid se arranca con el servicio del sistema. Make no
  ejecuta `sudo waydroid container start` por su cuenta.

## Diagnóstico

```bash
make status
waydroid status
ls /run/user/$(id -u)/wayland-*
command -v java
java -version
echo "$JAVA_HOME"
echo "$ANDROID_HOME"
./gradlew --version
```

Fallos frecuentes:

| Síntoma | Causa habitual | Qué hacer |
| --- | --- | --- |
| Waydroid busca `wayland-0` | La terminal no exportó el socket de Weston | `make init` |
| `DEAD_OBJECT` al abrir la app | Sesión `RUNNING` sin compositor | `make init` o `make play` |
| ADB `offline` | Sesión detenida o red del contenedor caída | `make status`, luego `make init` |
| ADB `unauthorized` | Falta aceptar RSA en Android | Aceptar el diálogo y repetir |
| Gradle no encuentra el SDK | Falta `local.properties` o `ANDROID_HOME` | Apuntar a `~/Android/Sdk` |
| Error AAPT2 / configuration-cache | Caché local corrupta | `make repair-build` |

Logs de arranque: `/tmp/pimienta-weston.log`,
`/tmp/pimienta-waydroid-session.log`.

## Android Studio (opcional)

Si alguien usa Studio: abrir `mobile/pos`, Gradle JDK compatible con AGP,
wrapper del repo, y ejecutar `app`. El `Makefile` no depende de Studio.

## Nota sobre el backend

En `SANDBOX` el POS clona la plantilla `pos-training-bootstrap.json` en una base
scratch desechable (`pimienta-pos-training.db`) sin red. El build debug arranca
en playground pinless con botón para reiniciar datos demo. En `PRODUCTION` el
cliente ya habla Device API (enrolamiento,
bootstrap/deltas y eventos). El mapeo histórico en
[../backend/backend-pos-mapping.md](../backend/backend-pos-mapping.md) es
referencia; el contrato canónico está en
[../../integration/01-contrato-implementado.md](../../integration/01-contrato-implementado.md).

Si el backend local debe verse desde Waydroid: `make reverse PORT=8080`.
