# Entorno de desarrollo Android

El proyecto usa el Gradle Wrapper (`./gradlew`) y el plugin de Kotlin de
Gradle. No es necesario instalar `gradle` ni `kotlinc` globalmente. Android
Studio incluye un JDK compatible y Gradle compila Kotlin a través del plugin.

## Configuración recomendada

1. Instalar Android Studio estable.
2. Abrir este proyecto desde Android Studio.
3. Ir a `File > Settings > Build, Execution, Deployment > Build Tools > Gradle`.
4. En `Gradle JDK`, seleccionar `Embedded JDK (jbr)`.
5. Dejar `Gradle distribution` en `gradle-wrapper.properties` / Wrapper.
6. Sincronizar el proyecto y ejecutar la configuración `app`.

El JDK requerido debe ser el que soporte la versión de Android Gradle Plugin
del catálogo. No se debe fijar una ruta absoluta de Java en el repositorio,
porque cambiaría entre computadoras.

## Terminal

Para compilar fuera de Android Studio, exportar el JDK de Android Studio y
usar el wrapper:

```bash
export JAVA_HOME="$HOME/android-studio/jbr"
"$JAVA_HOME/bin/java" -version
./gradlew :app:assembleDebug
```

La ruta de `JAVA_HOME` varía según la instalación de Android Studio
(`~/android-studio/jbr`, `/opt/android-studio/jbr` u otra). También se puede
usar un JDK LTS ya instalado en el sistema. El proyecto no necesita
`KOTLIN_HOME`.

Si Gradle o Android Gradle Plugin reporta una versión no soportada, selecciona
`Embedded JDK (jbr)` en Android Studio o usa un JDK LTS compatible.

## Diagnóstico rápido

```bash
command -v java
java -version
echo "$JAVA_HOME"
./gradlew --version
```

Si Android Studio compila pero la terminal no, el problema es únicamente la
variable `JAVA_HOME` de esa sesión. Hay que cerrar y abrir la terminal después
de cambiar variables de entorno.

## Nota sobre el backend

En `SANDBOX` el POS clona la plantilla `pos-training-bootstrap.json` en una base
scratch desechable (`pimienta-pos-training.db`) sin red. El build debug arranca
en playground pinless con botón para reiniciar datos demo. En `PRODUCTION` el
cliente ya habla Device API (enrolamiento,
bootstrap/deltas y eventos). El mapeo histórico en
[../backend/backend-pos-mapping.md](../backend/backend-pos-mapping.md) es
referencia; el contrato canónico está en
[../../integration/01-contrato-implementado.md](../../integration/01-contrato-implementado.md).
