# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Italiano](README.it.md) · **Polski** · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Mod do Minecrafta (1.20.1, Forge), dzięki któremu grasz jako własny awatar z VRChat. Włóż paczkę Unity awatara do folderu, jak shader pack, i załóż go.

## Co zawiera

- **Awatary z plików `.unitypackage`.** Unity nie jest potrzebne, a twój plik nigdy nie jest zmieniany.
- **Własne menu kołowe awatara**: ubrania, kolory, pozy, tańce, GoGo Loco. Menu można edytować.
- **Ruchome włosy, uszy i ogony**, mruganie oraz podgląd 3D z ustawieniami.
- **Gra wieloosobowa**: inni pobierają twój awatar automatycznie, z paskiem postępu.
- **Czat głosowy w pobliżu**; usta awatara podążają za głosem.
- **Lustra**: szyba lustrzana i lustro ścienne, także lustro w lustrze.
- **VR** (opcjonalnie, z Vivecraft): głowa, ręce i palce podążają za tobą, pasek szybkiego wyboru jest na lewej ręce, a inni też to widzą.
- **11 języków**, zgodnie z językiem gry.

## Menu kołowe

Przytrzymaj **R**, aby otworzyć własne menu kołowe awatara. Pokazuje menu dołączone do awatara, tutaj ubrania, dodatki, ciało i kolory, a także twoje awatary i przywracanie ustawień.

![Menu kołowe](../images/radial-menu.jpg)

## Wymagania

- Minecraft 1.20.1 z Forge 47 lub nowszym, Java 17
- Co najmniej 4 GB pamięci dla gry
- Tylko do VR: [Vivecraft](https://modrinth.com/mod/vivecraft) dla 1.20.1 Forge (testowany z 1.3.19) i SteamVR

## Instalacja

1. Pobierz plik jar moda z [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) i włóż go do folderu `mods`.
2. Uruchom grę raz. Obok `mods` pojawi się folder `avatars`.
3. Włóż tam `.unitypackage` swojego awatara i uruchom grę ponownie lub naciśnij **Odśwież** w menu. Odczyt trwa około minuty, tylko raz.
4. Naciśnij **O**, wybierz awatar i **Załóż**.

## Sterowanie

- **O**: menu awatarów i ustawienia
- **R**: przytrzymaj: menu kołowe
- **V**: wycisz lub włącz mikrofon

## Gra wieloosobowa

- Serwer i wszyscy gracze potrzebują tej samej wersji moda.
- Udostępnianie awatara jest wyłączone, dopóki nie włączysz go w ustawieniach. Wielu płatnych awatarów nie wolno udostępniać: najpierw sprawdź licencję.
- Pobrane awatary są na innych komputerach zaszyfrowane. Chroni to przed prostym kopiowaniem, nie przed zdeterminowanym atakującym.
- Po instalacji mikrofon jest wyciszony. Mowa nie jest nagrywana.

## Twój awatar nie działa?

Mod był dotąd testowany **tylko z moimi własnymi awatarami**. Twój może wyglądać źle albo się nie wczytać.

W takim razie mogę później dostosować moda. [Otwórz zgłoszenie](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) z nazwą awatara, opisem problemu, zrzutem ekranu i `logs/latest.log`.

**Nie dołączaj samego awatara**: zgłoszenia są publiczne. Napisz, że chcesz wysłać go prywatnie, a odpowiem, jak to zrobić.

Wysyłaj tylko awatary, które sam zrobiłeś lub których licencja pozwala na przekazanie.

## Znane ograniczenia

- Shadery są przybliżone, cząsteczki nie są wyświetlane.
- Dodatki dla dorosłych (DPS, TPS, SPS) są celowo pominięte.
- Działają tylko humanoidalne awatary z `.unitypackage`, nie pojedyncze pliki `.fbx` ani `.vrca`.
- Nie testowano z shader packami ani dużymi modpackami.

## Samodzielne budowanie

Zainstaluj Javę 17 i uruchom `./gradlew build` (Windows: `gradlew build`). Plik jar znajdziesz w `build/libs`.

Testy z prawdziwymi awatarami są pomijane, jeśli `VRCAVATARS_TEST_DIR` nie wskazuje folderu z paczkami.

## Informacje prawne

Na razie wszelkie prawa zastrzeżone: możesz czytać kod i zbudować go dla siebie; zapytaj przed udostępnieniem zmienionych wersji.

Projekt fanowski, niezwiązany z VRChat, Mojang, Microsoft ani Vivecraft. Nie zawiera awatarów.
