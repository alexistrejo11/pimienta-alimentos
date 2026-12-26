# Pimienta POS Desktop — instalación en Linux

Este paquete instala **Pimienta POS Desktop** en una caja Linux. Úsalo solo la **primera vez**. Después, las versiones nuevas se actualizan desde la app: **Panel Manager → Estado → Buscar actualización**.

## Requisitos

- Debian, Ubuntu o Linux Mint
- Arquitectura **amd64** (PC de 64 bits, no ARM)
- Usuario con `sudo`
- Internet, para instalar dependencias del sistema
- No hace falta instalar Java: la JVM va dentro del `.deb`

## Contenido

| Archivo | Para qué sirve |
|---|---|
| `pimienta-pos-desktop-*-amd64.deb` | El programa |
| `install.sh` | Instala dependencias, el paquete y permisos de impresora |
| `README.md` | Estas instrucciones |

## Instalar

1. Descomprime el zip.
2. Entra a la carpeta descomprimida.
3. Ejecuta:

```bash
chmod +x install.sh
sudo bash install.sh
```

El script:

- instala `libsecret-tools`, CUPS y `gnome-keyring` si faltan
- instala Pimienta POS Desktop
- añade tu usuario a los grupos `lp` y `dialout` para imprimir por puerto USB o serial

Si el script te pide cerrar sesión, hazlo y vuelve a entrar. Así quedan activos los grupos de impresora.

## Abrir la app

Desde el menú de aplicaciones (**PimientaPOS**) o con:

```bash
/opt/pimienta-pos-desktop/bin/PimientaPOS
```

## Actualizar después

No vuelvas a descargar este zip para cada versión nueva, salvo que reinstales la caja.

1. Abre Pimienta POS.
2. Entra al **Panel Manager → Estado**.
3. Pulsa **Buscar actualización**.
4. Si hay una versión nueva, pulsa **Actualizar**.
5. Cuando termine, **cierra y vuelve a abrir** Pimienta POS.

La actualización pide la contraseña de administrador de la caja.
