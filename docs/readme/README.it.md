# Minecraft - Avatar System

![Minecraft - Avatar System](../images/title.jpg)

[English](../../README.md) · [Magyar](README.hu.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · **Italiano** · [Polski](README.pl.md) · [Português](README.pt.md) · [Русский](README.ru.md) · [日本語](README.ja.md) · [简体中文](README.zh.md)

Una mod per Minecraft (1.20.1, Forge) per giocare con il tuo avatar VRChat. Metti il pacchetto Unity dell'avatar in una cartella, come uno shader pack, e indossalo.

## Cosa contiene

- **Avatar da file `.unitypackage`.** Unity non serve e il tuo file non viene mai modificato.
- **Il menu radiale dell'avatar**: vestiti, colori, pose, balli, GoGo Loco. Il menu è modificabile.
- **Capelli, orecchie e code in movimento**, battito delle palpebre e anteprima 3D con impostazioni.
- **Multigiocatore**: gli altri scaricano il tuo avatar automaticamente, con barra di avanzamento.
- **Chat vocale di prossimità**; la bocca dell'avatar segue la tua voce.
- **Specchi**: pannello a specchio e specchio da parete, anche specchio nello specchio.
- **VR** (facoltativa, con Vivecraft): testa, braccia e dita ti seguono, la barra rapida è sul braccio sinistro e anche gli altri lo vedono.
- **11 lingue**, secondo la lingua del gioco.

## Il menu radiale

Tieni premuto **R** per aprire il menu radiale dell'avatar. Mostra i menu inclusi nell'avatar, qui vestiti, accessori, corpo e colori, insieme ai tuoi avatar e al ripristino.

![Il menu radiale](../images/radial-menu.jpg)

## Requisiti

- Minecraft 1.20.1 con Forge 47 o successivo, Java 17
- Almeno 4 GB di memoria per il gioco
- Solo per la VR: [Vivecraft](https://modrinth.com/mod/vivecraft) per 1.20.1 Forge (provato con 1.3.19) e SteamVR

## Installazione

1. Scarica il jar della mod da [Releases](https://github.com/FrankHUN88453/Minecraft-Avatar-System/releases) e mettilo nella cartella `mods`.
2. Avvia il gioco una volta. Accanto a `mods` compare la cartella `avatars`.
3. Mettici il `.unitypackage` del tuo avatar e riavvia il gioco, oppure premi **Aggiorna** nel menu. La lettura richiede circa un minuto, una sola volta.
4. Premi **O**, scegli l'avatar e premi **Indossa**.

## Comandi

- **O**: menu avatar e impostazioni
- **R**: tieni premuto: menu radiale
- **V**: disattiva o attiva il microfono

## Multigiocatore

- Il server e tutti i giocatori devono avere la stessa versione della mod.
- La condivisione dell'avatar è disattivata finché non la attivi nelle impostazioni. Molti avatar a pagamento non si possono condividere: controlla prima la licenza.
- Gli avatar scaricati sono salvati cifrati sugli altri computer. Impedisce la copia semplice, non un attaccante determinato.
- Dopo l'installazione il microfono è disattivato. La voce non viene registrata.

## Il tuo avatar non funziona?

Finora la mod è stata provata **solo con i miei avatar**. Il tuo potrebbe apparire sbagliato o non caricarsi.

In tal caso posso adattare la mod in seguito. [Apri una segnalazione](https://github.com/FrankHUN88453/Minecraft-Avatar-System/issues) con il nome dell'avatar, il problema, uno screenshot e `logs/latest.log`.

**Non allegare l'avatar**: le segnalazioni sono pubbliche. Scrivi che vuoi inviarlo in privato e ti risponderò come fare.

Invia solo avatar creati da te o la cui licenza ne consenta la cessione.

## Limiti noti

- Gli shader sono approssimati; le particelle non vengono mostrate.
- I componenti per adulti (DPS, TPS, SPS) sono esclusi di proposito.
- Funzionano solo avatar umanoidi in `.unitypackage`, non singoli file `.fbx` o `.vrca`.
- Non provata con shader pack o grandi modpack.

## Compilarla da soli

Installa Java 17 ed esegui `./gradlew build` (Windows: `gradlew build`). Il jar si trova in `build/libs`.

I test con avatar reali vengono saltati se `VRCAVATARS_TEST_DIR` non indica una cartella con i pacchetti.

## Note legali

Per ora tutti i diritti sono riservati: puoi leggere il codice e compilarlo per te; chiedi prima di distribuire versioni modificate.

Progetto amatoriale, non affiliato a VRChat, Mojang, Microsoft o Vivecraft. Non include avatar.
