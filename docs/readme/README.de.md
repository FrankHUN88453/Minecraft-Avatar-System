# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · **Deutsch** · [Español](README.es.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Eine Minecraft-Mod (1.20.1, Forge), mit der du als dein eigener VRChat-Avatar spielst. Lege das Unity-Paket des Avatars in einen Ordner, wie ein Shaderpack, und ziehe ihn an.

## Was sie enthält

- **Avatare aus `.unitypackage`-Dateien.** Unity ist nicht nötig, und deine Datei wird nie verändert.
- **Das eigene Radialmenü des Avatars**: Kleidung, Farben, Posen, Tänze, GoGo Loco. Das Menü ist bearbeitbar.
- **Bewegte Haare, Ohren und Schweife**, Blinzeln und eine 3D-Vorschau mit Einstellungen.
- **Mehrspieler**: Andere laden deinen Avatar automatisch, mit Fortschrittsbalken.
- **Sprachchat in der Nähe**; der Mund des Avatars folgt deiner Stimme.
- **Spiegel**: Spiegelscheibe und Wandspiegel, auch Spiegel im Spiegel.
- **VR** (optional, mit Vivecraft): Kopf, Arme und Finger folgen dir, die Schnellleiste liegt auf dem linken Arm, und andere sehen es auch.
- **11 Sprachen**, passend zur Spielsprache.

## Das Radialmenü

Halte **R** gedrückt, um das eigene Radialmenü des Avatars zu öffnen. Es zeigt die Menüs, die der Avatar mitbringt, hier Kleidung, Zubehör, Körper und Farben, dazu deine Avatare und das Zurücksetzen.

![Das Radialmenü](../images/radial-menu.jpg)

## Voraussetzungen

- Minecraft 1.20.1 mit Forge 47 oder neuer, Java 17
- Mindestens 4 GB Speicher für das Spiel
- Nur für VR: [Vivecraft](https://modrinth.com/mod/vivecraft) für 1.20.1 Forge (getestet mit 1.3.19) und SteamVR

## Installation

1. Lade die Jar der Mod unter [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) herunter und lege sie in den Ordner `mods`.
2. Starte das Spiel einmal. Neben `mods` erscheint der Ordner `avatars`.
3. Lege die `.unitypackage` deines Avatars hinein und starte neu oder drücke im Menü **Aktualisieren**. Das Einlesen dauert einmalig etwa eine Minute.
4. Drücke **O**, wähle den Avatar und dann **Anziehen**.

## Steuerung

- **O**: Avatar-Menü und Einstellungen
- **R**: gedrückt halten: Radialmenü
- **V**: Mikrofon stummschalten oder einschalten

## Mehrspieler

- Server und alle Spieler brauchen dieselbe Version der Mod.
- Das Teilen deines Avatars ist aus, bis du es in den Einstellungen einschaltest. Viele gekaufte Avatare dürfen nicht geteilt werden: Prüfe zuerst die Lizenz.
- Geladene Avatare liegen verschlüsselt auf anderen Rechnern. Das verhindert einfaches Kopieren, keinen entschlossenen Angreifer.
- Nach der Installation ist das Mikrofon stumm. Sprache wird nicht aufgezeichnet.

## Dein Avatar funktioniert nicht?

Bisher wurde die Mod **nur mit meinen eigenen Avataren** getestet. Deiner kann falsch aussehen oder nicht laden.

Dann kann ich die Mod nachträglich anpassen. Bitte [eröffne ein Issue](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) mit dem Namen des Avatars, dem Problem, einem Screenshot und `logs/latest.log`.

**Hänge den Avatar selbst nicht an**: Issues sind öffentlich. Schreib, dass du ihn privat schicken möchtest, und ich antworte, wie das geht.

Schicke nur Avatare, die du selbst gemacht hast oder deren Lizenz die Weitergabe erlaubt.

## Bekannte Grenzen

- Shader werden angenähert, Partikel nicht angezeigt.
- Zusätze für Erwachsene (DPS, TPS, SPS) sind absichtlich nicht dabei.
- Nur humanoide Avatare aus `.unitypackage`-Dateien funktionieren, keine einzelnen `.fbx` oder `.vrca`.
- Nicht mit Shaderpacks oder großen Modpacks getestet.

## Selbst bauen

Installiere Java 17 und führe `./gradlew build` aus (Windows: `gradlew build`). Die Jar liegt danach in `build/libs`.

Tests mit echten Avataren werden übersprungen, solange `VRCAVATARS_TEST_DIR` nicht auf einen Ordner mit den Paketen zeigt.

## Rechtliches

Vorerst alle Rechte vorbehalten: Du darfst den Code lesen und für dich bauen; frag bitte, bevor du geänderte Versionen weitergibst.

Ein Fanprojekt ohne Verbindung zu VRChat, Mojang, Microsoft oder Vivecraft. Avatare sind nicht enthalten.
