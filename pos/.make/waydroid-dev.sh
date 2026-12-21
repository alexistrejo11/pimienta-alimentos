#!/usr/bin/env bash
# Waydroid development helper for the Pimienta POS debug build.
# Called by the Makefile. Never changes persist.waydroid width/height or wm size.

set -euo pipefail

POS_DIR="${POS_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
PACKAGE="${PACKAGE:-io.github.alexistrejo.pimienta.pos}"
MAIN_ACTIVITY="${PACKAGE}/.MainActivity"
ADB_PORT="${ADB_PORT:-5555}"
DEFAULT_WAYDROID_IP="192.168.240.112"
APK_PATH="${POS_DIR}/app/build/outputs/apk/debug/app-debug.apk"
PORT="${PORT:-8080}"
RUN_DIR="${POS_DIR}/.make/run"
WESTON_LOG="/tmp/pimienta-weston.log"
SESSION_LOG="/tmp/pimienta-waydroid-session.log"

ADB=""
TARGET=""
STACK_OWNED=0

banner() {
    printf '\n==> %s\n' "$1"
}

info() {
    printf '%s\n' "$1"
}

die() {
    printf 'Error: %s\n' "$1" >&2
    exit 1
}

detect_adb() {
    if [[ -x "${HOME}/Android/Sdk/platform-tools/adb" ]]; then
        ADB="${HOME}/Android/Sdk/platform-tools/adb"
    elif command -v adb >/dev/null 2>&1; then
        ADB="$(command -v adb)"
    else
        die "No encontré adb. Instala platform-tools en ~/Android/Sdk o añade adb al PATH."
    fi
}

waydroid_status_text() {
    if command -v waydroid >/dev/null 2>&1; then
        waydroid status 2>/dev/null || true
    fi
}

waydroid_session_state() {
    waydroid_status_text | awk -F: '/^Session:/ { gsub(/[[:space:]]/, "", $2); print toupper($2); exit }'
}

waydroid_container_state() {
    waydroid_status_text | awk -F: '/^Container:/ { gsub(/[[:space:]]/, "", $2); print toupper($2); exit }'
}

waydroid_wayland_display() {
    waydroid_status_text | awk -F: '/^Wayland display:/ { gsub(/[[:space:]]/, "", $2); print $2; exit }'
}

weston_running() {
    pgrep -x weston >/dev/null 2>&1 || pgrep -f '/usr/bin/weston' >/dev/null 2>&1
}

runtime_dir() {
    printf '%s\n' "${XDG_RUNTIME_DIR:-/run/user/$(id -u)}"
}

pid_alive() {
    local pid="${1:-}"
    [[ -n "${pid}" ]] && kill -0 "${pid}" >/dev/null 2>&1
}

read_pidfile() {
    local file="$1"
    if [[ -f "${file}" ]]; then
        tr -d '[:space:]' < "${file}"
    fi
}

# Nested Weston on Mint/X11 listens on wayland-1, not the Waydroid default wayland-0.
detect_weston_wayland_display() {
    local runtime child envdisp sock base
    runtime="$(runtime_dir)"

    if [[ -n "${WAYLAND_DISPLAY:-}" && -S "${runtime}/${WAYLAND_DISPLAY}" ]]; then
        printf '%s\n' "${WAYLAND_DISPLAY}"
        return 0
    fi

    child="$(pgrep -n -f 'weston-desktop-shell' || true)"
    if [[ -n "${child}" && -r "/proc/${child}/environ" ]]; then
        envdisp="$(tr '\0' '\n' < "/proc/${child}/environ" | awk -F= '/^WAYLAND_DISPLAY=/ { print $2; exit }')"
        if [[ -n "${envdisp}" && -S "${runtime}/${envdisp}" ]]; then
            printf '%s\n' "${envdisp}"
            return 0
        fi
    fi

    for sock in "${runtime}"/wayland-*; do
        [[ -S "${sock}" ]] || continue
        base="$(basename "${sock}")"
        printf '%s\n' "${base}"
        return 0
    done

    return 1
}

wayland_socket_ready() {
    detect_weston_wayland_display >/dev/null 2>&1
}

# Start nested Weston. Does not set a custom size.
start_weston() {
    local i pid

    command -v weston >/dev/null 2>&1 || die "No encontré weston."
    [[ -n "${DISPLAY:-}" ]] || die "No hay DISPLAY X11 para abrir Weston anidado."

    mkdir -p "${RUN_DIR}"
    info "Iniciando Weston anidado..."
    weston >"${WESTON_LOG}" 2>&1 &
    pid=$!
    printf '%s\n' "${pid}" > "${RUN_DIR}/weston.pid"

    for i in $(seq 1 25); do
        sleep 0.4
        if weston_running && wayland_socket_ready; then
            info "Weston listo (pid ${pid})."
            return 0
        fi
    done

    die "Weston no arrancó. Revisa ${WESTON_LOG}"
}

bind_weston_wayland() {
    local display

    display="$(detect_weston_wayland_display)" || die "No encontré el socket Wayland de Weston."
    export XDG_RUNTIME_DIR="$(runtime_dir)"
    export WAYLAND_DISPLAY="${display}"
    info "Waydroid usará WAYLAND_DISPLAY=${WAYLAND_DISPLAY}"
}

detect_target() {
    local status ip

    if [[ -n "${ADB_TARGET:-}" ]]; then
        TARGET="${ADB_TARGET}"
        return
    fi

    if [[ -n "${WAYDROID_IP:-}" ]]; then
        TARGET="${WAYDROID_IP}:${ADB_PORT}"
        return
    fi

    status="$(waydroid_status_text)"
    ip="$(printf '%s\n' "${status}" | grep -Eo '([0-9]{1,3}\.){3}[0-9]{1,3}' | head -n 1 || true)"

    if [[ "${ip}" == "${DEFAULT_WAYDROID_IP}" ]]; then
        TARGET="${ip}:${ADB_PORT}"
        return
    fi

    if [[ -n "${ip}" ]]; then
        info "Waydroid reportó IP ${ip}; se usará esa dirección."
        TARGET="${ip}:${ADB_PORT}"
        return
    fi

    TARGET="${DEFAULT_WAYDROID_IP}:${ADB_PORT}"
}

adb_state() {
    "${ADB}" devices | awk -v serial="${TARGET}" '$1 == serial { print $2; exit }'
}

print_start_help() {
    cat <<EOF
Arranca el dispositivo sin tocar la resolución:

  make init

Si el contenedor está detenido:
  sudo waydroid container start

Al terminar:
  make stop
EOF
}

ensure_container() {
    local container

    command -v waydroid >/dev/null 2>&1 || die "No encontré el comando waydroid."
    container="$(waydroid_container_state)"

    if [[ "${container}" == "STOPPED" ]] || { [[ -z "${container}" ]] && ! pgrep -f 'waydroid container' >/dev/null 2>&1; }; then
        cat <<EOF
El contenedor de Waydroid no está en marcha.

  sudo waydroid container start

EOF
        print_start_help
        exit 1
    fi
}

ensure_adb() {
    local state attempt

    detect_adb
    detect_target

    banner "ADB"
    info "Usando ${ADB}"
    info "Destino ${TARGET}"

    "${ADB}" start-server >/dev/null

    state="$(adb_state)"
    if [[ "${state}" != "device" ]]; then
        info "Conectando ${TARGET}..."
        "${ADB}" connect "${TARGET}" || true
        sleep 1
        state="$(adb_state)"
    fi

    if [[ "${state}" == "offline" ]]; then
        info "El dispositivo está offline. Reintento adb connect..."
        "${ADB}" disconnect "${TARGET}" >/dev/null 2>&1 || true
        "${ADB}" connect "${TARGET}" || true
        for attempt in 1 2 3 4 5; do
            sleep 1
            state="$(adb_state)"
            [[ "${state}" == "device" ]] && break
        done
    fi

    state="$(adb_state)"
    case "${state}" in
        device)
            info "ADB listo: ${TARGET} (device)"
            ;;
        unauthorized)
            die "ADB está unauthorized en ${TARGET}. Acepta el diálogo RSA dentro de Waydroid y reintenta."
            ;;
        offline)
            die "ADB ve ${TARGET} offline. Revisa que la sesión de Waydroid esté RUNNING y que haya red del contenedor."
            ;;
        *)
            die "No hay conexión ADB con ${TARGET}. Estado: ${state:-sin dispositivo}. Prueba: ${ADB} connect ${TARGET}"
            ;;
    esac
}

adb_cmd() {
    "${ADB}" -s "${TARGET}" "$@"
}

start_waydroid_session() {
    local i session pid

    bind_weston_wayland
    info "Iniciando sesión de Waydroid en ${WAYLAND_DISPLAY}..."
    waydroid session start >"${SESSION_LOG}" 2>&1 &
    pid=$!
    mkdir -p "${RUN_DIR}"
    printf '%s\n' "${pid}" > "${RUN_DIR}/session.pid"

    for i in $(seq 1 30); do
        sleep 1
        session="$(waydroid_session_state)"
        if [[ "${session}" == "RUNNING" ]]; then
            info "Sesión de Waydroid iniciada (pid ${pid})."
            return 0
        fi
    done

    cat "${SESSION_LOG}" >&2 || true
    die "La sesión de Waydroid no llegó a RUNNING. Revisa ${SESSION_LOG}"
}

wait_android_boot() {
    local i boot

    detect_adb
    detect_target
    "${ADB}" start-server >/dev/null

    for i in $(seq 1 60); do
        "${ADB}" connect "${TARGET}" >/dev/null 2>&1 || true
        boot="$("${ADB}" -s "${TARGET}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
        if [[ "${boot}" == "1" ]]; then
            info "Android ya arrancó."
            return 0
        fi
        sleep 1
    done

    die "Android no terminó de arrancar. Revisa waydroid status y adb devices."
}

show_full_ui() {
    local i out

    bind_weston_wayland
    for i in $(seq 1 20); do
        out="$(waydroid show-full-ui 2>&1 || true)"
        printf '%s\n' "${out}"
        if ! grep -q 'Failed to get service waydroidplatform' <<<"${out}"; then
            info "UI completa solicitada en ${WAYLAND_DISPLAY}."
            return 0
        fi
        info "Android todavía no expone la UI; reintento ${i}/20..."
        sleep 1
    done

    die "Waydroid no mostró la UI. El servicio waydroidplatform no respondió."
}

# True when Weston, its Wayland socket, and the Waydroid session are all alive.
device_healthy() {
    local session socket_name session_display

    weston_running || return 1
    wayland_socket_ready || return 1
    session="$(waydroid_session_state)"
    [[ "${session}" == "RUNNING" ]] || return 1

    socket_name="$(detect_weston_wayland_display || true)"
    session_display="$(waydroid_wayland_display || true)"
    if [[ -n "${session_display}" && -n "${socket_name}" && "${session_display}" != "${socket_name}" ]]; then
        return 1
    fi
    return 0
}

stop_stack() {
    local weston_pid session_pid

    banner "Detener Weston y sesión Waydroid"
    mkdir -p "${RUN_DIR}"

    if [[ "$(waydroid_session_state)" == "RUNNING" ]]; then
        info "Deteniendo sesión de Waydroid..."
        waydroid session stop >/dev/null 2>&1 || true
        sleep 1
    fi

    session_pid="$(read_pidfile "${RUN_DIR}/session.pid")"
    if pid_alive "${session_pid}"; then
        kill "${session_pid}" >/dev/null 2>&1 || true
    fi
    rm -f "${RUN_DIR}/session.pid"

    weston_pid="$(read_pidfile "${RUN_DIR}/weston.pid")"
    if pid_alive "${weston_pid}"; then
        info "Deteniendo Weston pid ${weston_pid}..."
        kill "${weston_pid}" >/dev/null 2>&1 || true
        sleep 0.5
        pid_alive "${weston_pid}" && kill -9 "${weston_pid}" >/dev/null 2>&1 || true
    elif weston_running; then
        info "Deteniendo Weston que quedó abierto..."
        pkill -x weston >/dev/null 2>&1 || true
        pkill -f '/usr/bin/weston' >/dev/null 2>&1 || true
    fi
    rm -f "${RUN_DIR}/weston.pid" "${RUN_DIR}/session.pid"

    info "Dispositivo detenido."
}

# Stop the stack once if this command started or holds it.
stop_owned_stack() {
    if [[ "${STACK_OWNED}" != "1" ]]; then
        return 0
    fi
    STACK_OWNED=0
    stop_stack
}

own_stack() {
    STACK_OWNED=1
    trap 'printf "\n"; stop_owned_stack; exit 0' INT TERM HUP
    trap 'stop_owned_stack' EXIT
}

# Stay in the foreground so Weston and Waydroid live with this terminal.
# Ctrl+C or closing the command stops the stack.
hold_attached() {
    banner "Terminal adjunta"
    info "Waydroid y el POS siguen vivos mientras este comando esté en ejecución."
    info "Ctrl+C para apagar Weston y la sesión."

    while weston_running; do
        sleep 1
    done
}

# Bring Weston + Waydroid + UI up. Restart the stack when the compositor is gone.
bootstrap_device() {
    local force_restart="${1:-0}"

    banner "Init del dispositivo"
    info "No se cambia la resolución."
    ensure_container

    if [[ "${force_restart}" == "1" ]] || ! device_healthy; then
        if [[ "${force_restart}" == "1" ]]; then
            info "Reinicio solicitado por make init."
        else
            info "Weston o el socket Wayland no están vivos. Reinicio el stack."
        fi
        stop_stack
        start_weston
        start_waydroid_session
    else
        info "Weston y la sesión Waydroid siguen vivos; se reutilizan."
        bind_weston_wayland
    fi

    wait_android_boot
    ensure_adb
    show_full_ui
}

install_apk() {
    [[ -f "${APK_PATH}" ]] || die "No está ${APK_PATH}. Ejecuta make play para compilar."
    banner "Instalar APK debug"
    info "${APK_PATH}"
    adb_cmd install -r "${APK_PATH}"
}

launch_once() {
    local out
    adb_cmd shell am force-stop "${PACKAGE}" >/dev/null 2>&1 || true
    out="$(adb_cmd shell am start -W -n "${MAIN_ACTIVITY}" 2>&1 || true)"
    printf '%s\n' "${out}"
    if grep -q 'Status: ok' <<<"${out}"; then
        return 0
    fi
    return 1
}

# Launch the POS. If the compositor surface is dead, rebuild the UI and retry.
launch_app() {
    banner "Abrir ${PACKAGE}"
    if launch_once; then
        info "App lanzada: ${MAIN_ACTIVITY}"
        return
    fi

    info "La superficie de Waydroid está muerta. Reinicio UI y reintento..."
    bootstrap_device 1
    if launch_once; then
        info "App lanzada: ${MAIN_ACTIVITY}"
        return
    fi

    info "am start falló; reintento con monkey."
    adb_cmd shell monkey -p "${PACKAGE}" -c android.intent.category.LAUNCHER 1
}

assemble_debug() {
    banner "Compilar debug"
    if ! (cd "${POS_DIR}" && ./gradlew :app:assembleDebug); then
        cat <<EOF

La compilación falló. Si el error menciona AAPT2 o configuration-cache:
  make repair-build
  make play
EOF
        exit 1
    fi
}

cmd_help() {
    cat <<EOF
Pimienta POS — flujo diario en Waydroid

  make init          Prende el dispositivo y se queda adjunto a esta terminal
  make play          Compila, instala, abre el POS y se queda adjunto
  make run           Reinstala el último APK, abre el POS y se queda adjunto
  make stop          Apaga Weston y la sesión si otra terminal los dejó vivos
  make logs          Sigue logcat del paquete y AndroidRuntime
  make reverse       adb reverse del puerto local. Ejemplo: make reverse PORT=8080
  make status        Muestra waydroid status y adb devices
  make stop-gradle   Detiene los daemons de Gradle
  make clean-aapt2   Mata AAPT2 y borra configuration-cache; no vacía ~/.gradle/caches
  make repair-build  clean-aapt2 y ./gradlew :app:clean
  make check-ui      Revisa Weston y la sesión, sin abrir la UI

Variables:
  WAYDROID_IP   IP de Waydroid (por defecto se detecta o 192.168.240.112)
  ADB_TARGET    Serial completo, por ejemplo 192.168.240.112:5555
  ADB_PORT      Puerto ADB (5555)
  PORT          Puerto para make reverse (8080)
  PACKAGE       applicationId debug: ${PACKAGE}

Este Makefile no modifica persist.waydroid.width/height ni wm size.
EOF
}

cmd_status() {
    detect_adb
    detect_target

    banner "Weston"
    if weston_running; then
        info "Weston: en ejecución"
        if wayland_socket_ready; then
            info "Socket: $(detect_weston_wayland_display)"
        else
            info "Socket Wayland: ausente"
        fi
    else
        info "Weston: detenido"
    fi

    banner "Waydroid"
    if command -v waydroid >/dev/null 2>&1; then
        waydroid status || true
    else
        info "waydroid no está en PATH."
    fi

    banner "ADB"
    info "Binario: ${ADB}"
    info "Destino previsto: ${TARGET}"
    "${ADB}" devices -l
}

cmd_init() {
    own_stack
    bootstrap_device 1
    banner "Listo"
    info "Dispositivo prendido."
    hold_attached
}

cmd_play() {
    own_stack
    info "Paquete debug: ${PACKAGE} (sin sufijo .debug)"
    bootstrap_device 0
    assemble_debug
    install_apk
    launch_app
    banner "Listo"
    info "App abierta. make logs en otra terminal si quieres logcat."
    hold_attached
}

cmd_run() {
    own_stack
    info "Paquete debug: ${PACKAGE} (sin sufijo .debug)"
    bootstrap_device 0
    install_apk
    launch_app
    banner "Listo"
    hold_attached
}

cmd_stop() {
    stop_stack
}

cmd_logs() {
    bootstrap_device 0
    banner "logcat ${PACKAGE}"
    info "Ctrl+C para salir."
    adb_cmd logcat -v time | grep --line-buffered -E "${PACKAGE}|AndroidRuntime"
}

cmd_reverse() {
    bootstrap_device 0
    banner "adb reverse tcp:${PORT}"
    adb_cmd reverse "tcp:${PORT}" "tcp:${PORT}"
    adb_cmd reverse --list
    info "La app puede usar 127.0.0.1:${PORT} dentro de Waydroid para el backend local."
}

cmd_stop_gradle() {
    banner "Detener daemons de Gradle"
    (cd "${POS_DIR}" && ./gradlew --stop)
}

cmd_clean_aapt2() {
    banner "Reparar AAPT2 / configuration-cache"
    (cd "${POS_DIR}" && ./gradlew --stop) || true

    if pgrep -u "${USER}" -x aapt2 >/dev/null 2>&1 || pgrep -u "${USER}" -f '/aapt2' >/dev/null 2>&1; then
        info "Deteniendo procesos aapt2 del usuario..."
        pkill -u "${USER}" -x aapt2 >/dev/null 2>&1 || true
        pkill -u "${USER}" -f '/aapt2' >/dev/null 2>&1 || true
    else
        info "No hay procesos aapt2 activos."
    fi

    if [[ -d "${POS_DIR}/.gradle/configuration-cache" ]]; then
        info "Borrando .gradle/configuration-cache"
        rm -rf "${POS_DIR}/.gradle/configuration-cache"
    fi

    if [[ -d "${HOME}/.gradle/caches" ]]; then
        info "Buscando binarios aapt2 en transformaciones de Gradle..."
        find "${HOME}/.gradle/caches" -type f -name 'aapt2' -delete 2>/dev/null || true
    fi

    info "Cachés pesadas de Gradle se conservan. Vuelve a correr: make play"
}

cmd_repair_build() {
    cmd_clean_aapt2
    banner "Limpiar salidas de :app"
    (cd "${POS_DIR}" && ./gradlew :app:clean)
    info "Reparación lista. Ejecuta: make play"
}

cmd_check_ui() {
    banner "Comprobar UI de Waydroid"
    info "No se modifica persist.waydroid.width/height ni wm size."

    if weston_running; then
        info "Weston: en ejecución"
    else
        info "Weston: no está abierto"
    fi

    if wayland_socket_ready; then
        info "Socket de Weston: $(detect_weston_wayland_display)"
    else
        info "Todavía no hay socket Wayland de Weston."
    fi

    if command -v waydroid >/dev/null 2>&1; then
        waydroid status || true
    else
        die "No encontré waydroid."
    fi

    if device_healthy; then
        info "Listo para make play / make run."
        return
    fi

    print_start_help
    exit 1
}

main() {
    local command="${1:-help}"
    case "${command}" in
        help) cmd_help ;;
        init|ui) cmd_init ;;
        play) cmd_play ;;
        run) cmd_run ;;
        stop) cmd_stop ;;
        logs) cmd_logs ;;
        reverse) cmd_reverse ;;
        status) cmd_status ;;
        stop-gradle) cmd_stop_gradle ;;
        clean-aapt2) cmd_clean_aapt2 ;;
        repair-build) cmd_repair_build ;;
        check-ui) cmd_check_ui ;;
        *) die "Comando desconocido: ${command}. Usa make help." ;;
    esac
}

main "$@"
