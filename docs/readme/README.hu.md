# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · **Magyar** · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Minecraft mod (1.20.1, Forge), amellyel a saját VRChat avatároddal játszhatsz. Tedd az avatár Unity csomagját egy mappába, mint egy shader packot, és vedd fel.

## Mit tartalmaz

- **Avatárok `.unitypackage` fájlból.** Unity nem kell hozzá, és a fájlodat sosem módosítja.
- **Az avatár saját körmenüje**: ruhák, színek, pózok, táncok, GoGo Loco. A menü szerkeszthető.
- **Mozgó haj, fül és farok**, pislogás, 3D előnézet beállításokkal.
- **Többjátékos mód**: a többiek automatikusan letöltik az avatárodat, csík mutatja, hol tart.
- **Közelségi hangcsevegés**; az avatár szája a hangodat követi.
- **Tükrök**: tükörlap és falitükör, tükör a tükörben is.
- **VR** (nem kötelező, Vivecrafttal): a fej, a karok és az ujjak követnek, a hotbar a bal karodon van, és ezt mások is látják.
- **11 nyelv**, a játék nyelvét követi.

## A körmenü

Tartsd nyomva az **R** gombot az avatár saját körmenüjéhez. Azokat a menüket mutatja, amelyeket az avatár magával hoz, itt a ruhákat, kiegészítőket, a testet és a színeket, mellettük az avatárjaidat és az alaphelyzetet.

![A körmenü](../images/radial-menu.jpg)

## Követelmények

- Minecraft 1.20.1, Forge 47 vagy újabb, Java 17
- Legalább 4 GB memória a játéknak
- Csak VR-hez: [Vivecraft](https://modrinth.com/mod/vivecraft) 1.20.1-hez, Forge (1.3.19-cel próbálva) és SteamVR

## Telepítés

1. Töltsd le a mod jar fájlját a [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) oldalról, és tedd a `mods` mappába.
2. Indítsd el egyszer a játékot. A `mods` mellett megjelenik az `avatars` mappa.
3. Tedd bele az avatárod `.unitypackage` fájlját, és indítsd újra a játékot, vagy nyomd meg a menüben a **Frissítés** gombot. Egy csomag beolvasása egyszer kb. egy perc.
4. Nyomd meg az **O** gombot, válaszd ki az avatárt, majd **Felvétel**.

## Irányítás

- **O**: avatár menü és beállítások
- **R**: nyomva tartva: körmenü
- **V**: mikrofon némítása, feloldása

## Többjátékos mód

- A szerveren és minden játékosnál ugyanaz a verzió kell.
- Az avatárod megosztása ki van kapcsolva, amíg a beállításokban be nem kapcsolod. Sok fizetős avatárt nem szabad megosztani: előbb nézd meg a licencét.
- A letöltött avatárok titkosítva vannak mások gépén. Ez az egyszerű másolás ellen véd, elszánt támadó ellen nem.
- Telepítés után a mikrofon némítva van. A beszédet semmi nem rögzíti.

## Nem működik az avatárod?

A modot eddig **csak a saját avatárjaimmal** teszteltem. A tiéd hibásan jelenhet meg, vagy be sem töltődik.

Ilyenkor utólag hozzá tudom hangolni. [Nyiss egy hibajegyet](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) az avatár nevével, a hiba leírásával, egy képpel és a `logs/latest.log` fájllal.

**Magát az avatárt ne csatold**: a hibajegyek nyilvánosak. Írd meg, hogy privátban szeretnéd elküldeni, és válaszolok, hogyan.

Csak olyan avatárt küldj, amit te készítettél, vagy amelynek a licence engedi a továbbadást.

## Ismert korlátok

- A shaderek közelítések, a részecskék nem jelennek meg.
- A felnőtt kiegészítők (DPS, TPS, SPS) szándékosan kimaradnak.
- Csak humanoid avatár működik `.unitypackage` fájlból, önálló `.fbx` vagy `.vrca` nem.
- Shader packokkal és nagy modcsomagokkal nincs tesztelve.

## Fordítás saját kezűleg

Telepítsd a Java 17-et, és futtasd: `./gradlew build` (Windowson `gradlew build`). A jar a `build/libs` mappába kerül.

A valódi avatáros tesztek kimaradnak, ha a `VRCAVATARS_TEST_DIR` nem mutat a csomagok mappájára.

## Jogi tudnivalók

Egyelőre minden jog fenntartva: a kódot elolvashatod és magadnak lefordíthatod; módosított változat továbbadása előtt kérdezz.

Rajongói projekt, nincs kapcsolatban a VRChattel, a Mojanggal, a Microsofttal vagy a Vivecrafttal. Avatárt nem tartalmaz.
