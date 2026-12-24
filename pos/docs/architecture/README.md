# Arquitectura técnica del POS

Esta documentación traduce las reglas de [producto](../product/README.md) a la arquitectura del POS. Define límites, responsabilidades y contratos generales.

## Documentos

- [Visión general](01-vision-general.md): estilo arquitectónico, componentes, dependencias y decisiones de alcance.
- [Cliente Android](02-cliente-android.md): capas, módulos, persistencia local, sincronización y periféricos.
- [Modelo de dominio](03-modelo-de-dominio.md): entidades conceptuales, relaciones, estados e invariantes.
- [Sincronización y API](04-sincronizacion-y-api.md): protocolo offline-first, eventos y endpoints.
- [Web Central y backlog](05-web-central-y-backlog.md): responsabilidades administrativas centralizadas y capacidades explícitamente fuera del POS móvil.
- [Cliente Desktop (Windows y Linux)](06-cliente-desktop.md): port Compose Desktop (`:desktopApp` + `:desktop-data`), módulos KMP compartidos, instancia única, cierre ordenado y empaquetado.

## Principios

1. Cobrar es una operación local y nunca espera a la red.
2. Una venta confirmada es un hecho contable inmutable.
3. Las tablets sincronizan hechos y movimientos; nunca sobrescriben saldos centrales calculados.
4. La UI lee exclusivamente del almacenamiento local.
5. El backend central consolida sedes y aplica idempotencia.
6. Periféricos, red y almacenamiento son detalles reemplazables alrededor del dominio.
7. El diseño prepara crecimiento sin implementar complejidad que el producto no utiliza.

## Dirección vigente

El proyecto `pos/` soporta **dos clientes offline-first** —Android nativo (`:app`, en producción) y Desktop JVM para Windows/Linux (`:desktopApp`)— bajo una **arquitectura híbrida B+C**: ambos comparten dominio (`:pos-domain`), contratos de hardware (`:pos-hardware-api`) y protocolo de sync (`:pos-sync-protocol`), mientras cada plataforma mantiene su propia persistencia Room (`:app` v21 en Android; `:desktop-data` v1 en JVM), schedulers y adaptadores de SO. El backend Spring Boot se organiza como monolito modular y los nombres de sede se alinean con `Headquarter`.
