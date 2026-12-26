#!/usr/bin/env bash
# Installs Pimienta POS Desktop on Debian, Ubuntu, or Linux Mint (amd64).
# The .deb already bundles a private JVM; this script only adds OS packages and the Debian package.
#
# Usage:
#   sudo bash install.sh
#   sudo bash install.sh ./pimienta-pos-desktop-1.0.0-amd64.deb
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
  echo "Ejecuta este instalador con sudo: sudo bash install.sh" >&2
  exit 1
fi

if [ ! -f /etc/os-release ]; then
  echo "No se pudo detectar la distribución Linux." >&2
  exit 1
fi

# shellcheck disable=SC1091
. /etc/os-release
case "${ID:-}:${ID_LIKE:-}" in
  debian:*|ubuntu:*|linuxmint:*|*:debian*|*:ubuntu*) ;;
  *)
    echo "Este instalador solo soporta Debian, Ubuntu y Linux Mint." >&2
    exit 1
    ;;
esac

ARCH="$(dpkg --print-architecture)"
if [ "$ARCH" != "amd64" ]; then
  echo "Este paquete es amd64; esta máquina es ${ARCH}." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEB_PATH="${1:-}"
if [ -z "$DEB_PATH" ]; then
  DEB_PATH="$(find "$SCRIPT_DIR" -maxdepth 1 -type f \( -name 'pimienta-pos-desktop-*-amd64.deb' -o -name 'pimienta-pos-desktop_*_amd64.deb' \) | sort | tail -n 1)"
fi
if [ -z "$DEB_PATH" ] || [ ! -f "$DEB_PATH" ]; then
  echo "No se encontró el .deb. Pásalo como argumento o déjalo junto a install.sh." >&2
  exit 1
fi

export DEBIAN_FRONTEND=noninteractive
apt-get update
# libsecret-tools talks to the session keyring; CUPS is the spooler path; gnome-keyring unlocks secrets on Mint/GNOME.
apt-get install -y libsecret-tools cups gnome-keyring

apt-get install -y "$DEB_PATH"

TARGET_USER="${SUDO_USER:-}"
if [ -n "$TARGET_USER" ] && [ "$TARGET_USER" != "root" ]; then
  # Direct USB/serial printing needs write access to /dev/usb/lp* and /dev/ttyUSB*.
  usermod -aG lp,dialout "$TARGET_USER" || true
  echo "Usuario ${TARGET_USER} añadido a los grupos lp y dialout. Cierra sesión y vuelve a entrar para imprimir por puerto."
fi

echo "Pimienta POS Desktop quedó instalado. Ábrelo desde el menú (PimientaPOS) o con: /opt/pimienta-pos-desktop/bin/PimientaPOS"
echo "La JVM va dentro del paquete; no hace falta instalar Java en esta caja."
