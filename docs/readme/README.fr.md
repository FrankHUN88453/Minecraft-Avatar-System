# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · [Español](README.es.md) · **Français** · [Italiano](README.it.md) · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Un mod Minecraft (1.20.1, Forge) pour jouer avec votre propre avatar VRChat. Placez le paquet Unity de l'avatar dans un dossier, comme un pack de shaders, et portez-le.

## Ce qu'il contient

- **Des avatars depuis des fichiers `.unitypackage`.** Unity n'est pas nécessaire et votre fichier n'est jamais modifié.
- **Le menu radial propre à l'avatar** : vêtements, couleurs, poses, danses, GoGo Loco. Le menu est modifiable.
- **Cheveux, oreilles et queues animés**, clignement et aperçu 3D avec réglages.
- **Multijoueur** : les autres téléchargent votre avatar automatiquement, avec une barre de progression.
- **Discussion vocale de proximité** ; la bouche de l'avatar suit votre voix.
- **Miroirs** : panneau de miroir et miroir mural, y compris miroir dans le miroir.
- **VR** (facultatif, avec Vivecraft) : tête, bras et doigts vous suivent, la barre d'objets est sur le bras gauche, et les autres le voient aussi.
- **11 langues**, selon la langue du jeu.

## Le menu radial

Maintenez **R** pour ouvrir le menu radial propre à l'avatar. Il montre les menus fournis avec l'avatar, ici vêtements, accessoires, corps et couleurs, ainsi que vos avatars et la réinitialisation.

![Le menu radial](../images/radial-menu.jpg)

## Prérequis

- Minecraft 1.20.1 avec Forge 47 ou plus récent, Java 17
- Au moins 4 Go de mémoire pour le jeu
- Pour la VR seulement : [Vivecraft](https://modrinth.com/mod/vivecraft) pour 1.20.1 Forge (testé avec 1.3.19) et SteamVR

## Installation

1. Téléchargez le jar du mod depuis [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) et placez-le dans le dossier `mods`.
2. Lancez le jeu une fois. Un dossier `avatars` apparaît à côté de `mods`.
3. Placez-y le `.unitypackage` de votre avatar et relancez le jeu, ou cliquez sur **Actualiser** dans le menu. La lecture prend environ une minute, une seule fois.
4. Appuyez sur **O**, choisissez l'avatar puis **Porter**.

## Commandes

- **O**: menu des avatars et réglages
- **R**: maintenir : menu radial
- **V**: couper ou activer le micro

## Multijoueur

- Le serveur et tous les joueurs doivent avoir la même version du mod.
- Le partage de votre avatar est désactivé tant que vous ne l'activez pas dans les réglages. Beaucoup d'avatars payants ne peuvent pas être partagés : vérifiez d'abord la licence.
- Les avatars téléchargés sont stockés chiffrés chez les autres. Cela empêche la copie simple, pas un attaquant déterminé.
- Après l'installation, le micro est coupé. La voix n'est pas enregistrée.

## Votre avatar ne fonctionne pas ?

Jusqu'ici, le mod n'a été testé **qu'avec mes propres avatars**. Le vôtre peut mal s'afficher ou ne pas se charger.

Dans ce cas, je peux adapter le mod ensuite. [Ouvrez un ticket](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) avec le nom de l'avatar, le problème, une capture et `logs/latest.log`.

**Ne joignez pas l'avatar lui-même** : les tickets sont publics. Écrivez que vous souhaitez l'envoyer en privé et je vous répondrai comment faire.

N'envoyez que des avatars que vous avez créés ou dont la licence autorise la transmission.

## Limites connues

- Les shaders sont approchés ; les particules ne sont pas affichées.
- Les modules pour adultes (DPS, TPS, SPS) sont volontairement exclus.
- Seuls les avatars humanoïdes en `.unitypackage` fonctionnent, pas les fichiers `.fbx` ou `.vrca` seuls.
- Non testé avec des packs de shaders ou de gros modpacks.

## Compiler soi-même

Installez Java 17 et lancez `./gradlew build` (Windows : `gradlew build`). Le jar se trouve dans `build/libs`.

Les tests avec de vrais avatars sont ignorés si `VRCAVATARS_TEST_DIR` n'indique pas un dossier contenant les paquets.

## Mentions légales

Tous droits réservés pour l'instant : vous pouvez lire le code et le compiler pour vous ; demandez avant de diffuser une version modifiée.

Projet de fan, sans lien avec VRChat, Mojang, Microsoft ou Vivecraft. Aucun avatar n'est inclus.
