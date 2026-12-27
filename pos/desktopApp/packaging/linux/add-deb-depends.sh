#!/usr/bin/env bash
# Adds Linux runtime packages that Compose Desktop / jpackage does not declare.
# Usage: add-deb-depends.sh path/to/package.deb
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "Usage: $0 path/to/package.deb" >&2
  exit 1
fi

DEB_PATH="$1"
if [ ! -f "$DEB_PATH" ]; then
  echo "Debian package not found: $DEB_PATH" >&2
  exit 1
fi

# secret-tool stores device tokens; CUPS lists spooler printers; gnome-keyring unlocks secrets on Mint/GNOME.
EXTRA_DEPENDS=(libsecret-tools cups gnome-keyring)

WORKDIR="$(mktemp -d)"
trap 'rm -rf "$WORKDIR"' EXIT

dpkg-deb -R "$DEB_PATH" "$WORKDIR/pkg"
CONTROL="$WORKDIR/pkg/DEBIAN/control"
if [ ! -f "$CONTROL" ]; then
  echo "Missing DEBIAN/control in $DEB_PATH" >&2
  exit 1
fi

python3 - "$CONTROL" "${EXTRA_DEPENDS[@]}" <<'PY'
import pathlib
import sys

control_path = pathlib.Path(sys.argv[1])
extra = sys.argv[2:]
text = control_path.read_text(encoding="utf-8")
lines = text.splitlines()
depends_index = next((i for i, line in enumerate(lines) if line.startswith("Depends:")), None)
current = []
if depends_index is not None:
    current = [part.strip() for part in lines[depends_index].split(":", 1)[1].split(",") if part.strip()]

# Keep the jpackage dependency names and append only the packages that are still missing.
seen = {item.split()[0] for item in current}
for package in extra:
    if package not in seen:
        current.append(package)
        seen.add(package)

depends_line = "Depends: " + ", ".join(current)
if depends_index is None:
    lines.append(depends_line)
else:
    lines[depends_index] = depends_line
control_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
PY

dpkg-deb -b "$WORKDIR/pkg" "$DEB_PATH" >/dev/null
echo "Updated Depends in $DEB_PATH"
dpkg-deb -f "$DEB_PATH" Depends
