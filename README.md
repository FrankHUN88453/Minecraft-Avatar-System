# Minecraft - Avatar System

![Minecraft - Avatar System](docs/images/title.jpg)

**English** · [Magyar](docs/readme/README.hu.md) · [Deutsch](docs/readme/README.de.md) · [Español](docs/readme/README.es.md) · [Français](docs/readme/README.fr.md) · [Italiano](docs/readme/README.it.md) · [Polski](docs/readme/README.pl.md) · [Português](docs/readme/README.pt.md) · [Русский](docs/readme/README.ru.md) · [日本語](docs/readme/README.ja.md) · [简体中文](docs/readme/README.zh.md)

A Minecraft mod (1.20.1, Forge) that lets you play as your own VRChat avatar. Drop the avatar's Unity package into a folder, much like a shader pack, and wear it.

## What it contains

- **Avatars from `.unitypackage` files.** Unity is not needed, and your file is never changed.
- **The avatar's own radial menu**: clothes, colours, poses, dances, GoGo Loco. The menu can be edited.
- **Moving hair, ears and tails**, blinking, and a 3D preview with settings.
- **Multiplayer**: other players download your avatar automatically, with a progress bar.
- **Proximity voice chat**; the avatar's mouth follows your voice.
- **Mirrors**: a mirror pane and a wall mirror, with reflections of reflections.
- **VR** (optional, with Vivecraft): head, arms and fingers follow you, the hotbar lies on your left arm, and others see it too.
- **11 languages**, following the language of the game.

## The radial menu

Hold **R** to open the avatar's own radial menu. It shows the menus the avatar brings along, here clothing, accessories, body and colours, together with your avatars and a reset.

![The radial menu](docs/images/radial-menu.jpg)

## Requirements

- Minecraft 1.20.1 with Forge 47 or newer, Java 17
- At least 4 GB of memory for the game
- Only for VR: [Vivecraft](https://modrinth.com/mod/vivecraft) for 1.20.1 Forge (tested with 1.3.19) and SteamVR

## Installation

1. Download the mod's jar from [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) and put it into the `mods` folder.
2. Start the game once. A folder called `avatars` appears next to `mods`.
3. Put your avatar's `.unitypackage` into it and restart the game, or press **Refresh** in the menu. Reading a package takes about a minute, once.
4. Press **O**, choose the avatar and press **Wear**.

## Controls

- **O**: avatar menu and settings
- **R**: hold: radial menu
- **V**: mute or unmute the microphone

## Multiplayer

- The server and all players need the same version of the mod.
- Sharing your avatar is off until you switch it on in the settings. Many paid avatars may not be shared: check the licence first.
- Downloaded avatars are stored encrypted on other computers. That stops simple copying, not a determined attacker.
- The microphone is muted when you first install the mod. Speech is not recorded.

## Your avatar does not work?

So far this has been tested **only with my own avatars**. Yours may look wrong or fail to load.

If so, I can adjust the mod to it afterwards. Please [open an issue](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) with the avatar's name, what is wrong, a screenshot and `logs/latest.log`.

**Do not attach the avatar itself**: issues are public. Write that you would like to send it privately, and I will reply with how.

Send an avatar only if you made it or its licence allows you to pass it on.

## Known limits

- Shaders are approximated; particles are not shown.
- Adult add-ons (DPS, TPS, SPS) are left out on purpose.
- Only humanoid avatars in `.unitypackage` files work, not single `.fbx` or `.vrca` files.
- Not tested together with shader packs or large modpacks.

## Building it yourself

Install Java 17 and run `./gradlew build` (Windows: `gradlew build`). The jar ends up in `build/libs`.

Tests with real avatars are skipped unless `VRCAVATARS_TEST_DIR` points to a folder with the packages.

## Legal

All rights reserved for now: you may read and build the code for yourself; please ask before passing on modified versions.

A fan project, not affiliated with VRChat, Mojang, Microsoft or Vivecraft. No avatars are included.
