# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · **Español** · [Français](README.fr.md) · [Italiano](README.it.md) · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Un mod de Minecraft (1.20.1, Forge) para jugar con tu propio avatar de VRChat. Pon el paquete de Unity del avatar en una carpeta, como un shader pack, y úsalo.

## Qué contiene

- **Avatares desde archivos `.unitypackage`.** No hace falta Unity y tu archivo nunca se modifica.
- **El menú radial propio del avatar**: ropa, colores, poses, bailes, GoGo Loco. El menú se puede editar.
- **Pelo, orejas y colas con movimiento**, parpadeo y vista previa 3D con ajustes.
- **Multijugador**: los demás descargan tu avatar automáticamente, con barra de progreso.
- **Chat de voz por proximidad**; la boca del avatar sigue tu voz.
- **Espejos**: panel de espejo y espejo de pared, también espejo en espejo.
- **VR** (opcional, con Vivecraft): cabeza, brazos y dedos te siguen, la barra rápida está en tu brazo izquierdo y los demás también lo ven.
- **11 idiomas**, según el idioma del juego.

## El menú radial

Mantén pulsada **R** para abrir el menú radial propio del avatar. Muestra los menús que trae el avatar, aquí ropa, accesorios, cuerpo y colores, junto con tus avatares y el restablecimiento.

![El menú radial](../images/radial-menu.jpg)

## Requisitos

- Minecraft 1.20.1 con Forge 47 o posterior, Java 17
- Al menos 4 GB de memoria para el juego
- Solo para VR: [Vivecraft](https://modrinth.com/mod/vivecraft) para 1.20.1 Forge (probado con 1.3.19) y SteamVR

## Instalación

1. Descarga el jar del mod desde [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) y ponlo en la carpeta `mods`.
2. Inicia el juego una vez. Junto a `mods` aparece la carpeta `avatars`.
3. Pon dentro el `.unitypackage` de tu avatar y reinicia el juego, o pulsa **Actualizar** en el menú. Leer un paquete tarda cerca de un minuto, una sola vez.
4. Pulsa **O**, elige el avatar y pulsa **Usar**.

## Controles

- **O**: menú de avatares y ajustes
- **R**: mantener: menú radial
- **V**: silenciar o activar el micrófono

## Multijugador

- El servidor y todos los jugadores necesitan la misma versión del mod.
- Compartir tu avatar está desactivado hasta que lo actives en los ajustes. Muchos avatares de pago no se pueden compartir: revisa antes la licencia.
- Los avatares descargados se guardan cifrados en otros equipos. Evita la copia sencilla, no a un atacante decidido.
- Tras instalar el mod, el micrófono está silenciado. La voz no se graba.

## ¿Tu avatar no funciona?

Hasta ahora solo se ha probado **con mis propios avatares**. El tuyo puede verse mal o no cargar.

En ese caso puedo adaptar el mod después. [Abre una incidencia](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) con el nombre del avatar, qué falla, una captura y `logs/latest.log`.

**No adjuntes el avatar**: las incidencias son públicas. Escribe que quieres enviarlo en privado y te responderé cómo.

Envía solo avatares hechos por ti o cuya licencia permita cederlos.

## Límites conocidos

- Los shaders son aproximados; las partículas no se muestran.
- Los complementos para adultos (DPS, TPS, SPS) se excluyen a propósito.
- Solo funcionan avatares humanoides en `.unitypackage`, no archivos `.fbx` o `.vrca` sueltos.
- No se ha probado con shader packs ni modpacks grandes.

## Compilarlo tú mismo

Instala Java 17 y ejecuta `./gradlew build` (Windows: `gradlew build`). El jar queda en `build/libs`.

Las pruebas con avatares reales se omiten si `VRCAVATARS_TEST_DIR` no apunta a una carpeta con los paquetes.

## Aviso legal

De momento, todos los derechos reservados: puedes leer el código y compilarlo para ti; pregunta antes de distribuir versiones modificadas.

Proyecto de aficionados sin relación con VRChat, Mojang, Microsoft ni Vivecraft. No incluye avatares.
