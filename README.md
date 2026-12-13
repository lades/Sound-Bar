# Sound Bar

**Français** · [English](#sound-bar-in-english)

Une appli Android qui fait de la **BUSY Bar** une radio : les radios du monde entier,
vos favoris, la musique du téléphone, tout ce que joue le téléphone, et le micro pour
les annonces (« À table ! », précédé d'un ding-dong de gare de province).

https://github.com/user-attachments/assets/02739b26-0c39-4438-91f4-f1b71547c20e

*Sur une vraie BusyBar : radio, volume, messages, micro, son du téléphone et fonds animés.*

*On a real BusyBar: radio, volume, messages, microphone, phone sound and animated backgrounds.*

<p align="center">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/1.jpg" width="190" alt="Radios">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/2.jpg" width="190" alt="Messages">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/3.jpg" width="190" alt="Micro">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/4.jpg" width="190" alt="Musique">
</p>

## Ce qu'elle fait

| Onglet | Rôle |
|---|---|
| **Radios** | Recherche dans l'annuaire mondial libre [Radio Browser](https://www.radio-browser.info) (plus de 50 000 radios), par nom et par pays ; les plus écoutées d'abord. Touchez une radio : elle part sur la barre. |
| **Favoris** | Le cœur d'une radio l'ajoute ici ; flèches pour l'ordre ; ajout d'une radio par l'adresse de son flux (MP3, AAC, HLS, listes .pls / .m3u). |
| **Messages** | 22 messages animés à envoyer sur la barre, façon Barroque : poubelles, tri, à table, vaisselle, lessive, au lit, devoirs, silence (appel en cours), télétravail de X, X en déplacement (retour tel jour), anniversaire de X, on part dans 5 minutes, douche libre, sortir le chien, arroser les plantes, fermer les fenêtres, colis, café, je pense à toi, bravo X, pluie (le linge), message libre. Chacun a son animation de 16x16 LED, son petit air, la couleur de son texte et de son témoin lumineux ; durée au choix, de 15 secondes à « jusqu'à effacement ». |
| **Micro** | **Annonce** : touché pour parler, touché pour diffuser (une minute au plus), ding-dong facultatif ; la radio en cours s'efface le temps du message puis reprend. **Direct** : le micro en continu, pour un interphone. |
| **Musique** | Des morceaux ou tout un dossier du téléphone (aléatoire, en boucle, morceau suivant). **Tout le son du téléphone** (Android 10+) : Spotify, YouTube, podcasts… par la capture d'Android. |

Le bandeau du bas montre ce qui joue, le débit vers la barre, le décalage, le volume
de la barre (sans son petit bip) et le bouton d'arrêt. Le nom de la radio et le titre
en cours défilent sur l'écran de la barre, au moment où le son y arrive.

## Fonds animés et molette

Pendant la musique (radio, morceaux, son du téléphone), l'écran de la barre joue un fond
animé en boucle : **feu de cheminée**, **lampe à lave**, **égaliseur**, **ondes**,
**aurore boréale**, **plasma**, **disque et notes**, **voyage stellaire**, ou rien.
Chacun a cinq variantes : la hauteur des flammes, les couleurs, la vitesse des étoiles.
Le bouton papier peint du bandeau ouvre le panneau des fonds, avec leurs aperçus.

La **molette** de la barre a trois fonctions ; **OK** passe de l'une à l'autre, et une
indication s'affiche une seconde ou deux sur la barre :

| Fonction | La molette… |
|---|---|
| Volume (au départ) | règle le volume de la barre, 3 % par cran |
| Réglage | attise ou calme le feu, change les couleurs, accélère les étoiles |
| Fond | passe au fond suivant ou précédent |

**Retour** (ou le curseur) rend l'écran à la barre ; la musique continue, et le panneau
des fonds propose de le réafficher. Le panneau a aussi sa propre molette (−, OK, +).

Si le titre est affiché, il passe par-dessus le fond à chaque changement, sur un voile
sombre, le temps de défiler ; sans fond, il reste affiché comme avant.

Comment ça marche :

- les fonds sont calculés sur le téléphone image par image (`backdrops/Backdrops.kt`), en
  boucle exacte : le feu, par exemple, ne dépend que des dernières braises, qui reviennent
  en boucle. La barre les rejoue seule (élément `animation`, en boucle) : rien ne transite
  pendant la musique ;
- chaque image ne porte que les pixels qui ont changé, compressés « façon QOI », comme le
  lit le firmware (`lib/anim_file`) ; les couleurs sont ramenées à une palette de 24 à
  48 teintes, rangées chacune dans sa case de la table du décodeur. Un fond pèse ainsi de
  9 à 120 Ko : il est envoyé une fois, puis gardé sur la barre ;
- la molette et OK arrivent par le flux d'état `/api/status/ws` (des protobuf, d'après
  [busybar-protobuf](https://github.com/busy-app/busybar-protobuf)) : tant que Sound Bar
  occupe l'écran, le firmware garde la molette, OK et Start pour lui et se contente de les
  signaler. Hors de notre écran, on ne répond pas : la barre fait ce qu'elle fait d'habitude ;
- ce flux transporte aussi l'image de l'écran (environ 10 images par seconde) : si le son
  hache, Réglages → « Utiliser la molette et le bouton OK » se coupe ;
- les fonds demandent un firmware récent (API 27.14 ou plus) ; sinon, le titre seul,
  comme avant ;
- après un message (onglet Messages), l'écran est redessiné quand il a fini.

La planche de tous les fonds est publiée avec chaque APK :
`releases/latest/download/fonds.png`.

## Langues

L'interface parle 20 langues : anglais, chinois (simplifié), hindi, espagnol, français, arabe,
bengali, portugais, russe, ourdou, indonésien, allemand, japonais, marathi, télougou, turc,
tamoul, vietnamien, coréen et italien. Celle du téléphone est choisie d'office, l'anglais sinon ;
Réglages → Langue pour en changer. L'arabe et l'ourdou s'affichent de droite à gauche.

Les polices de la barre ne dessinent que l'ASCII : les textes qui partent vers la barre perdent
leurs accents (*ü* devient *ue* en allemand, *ı* devient *i* en turc), le russe est translittéré,
et les langues sans alphabet latin envoient leurs messages en anglais.

Une langue, c'est un fichier : `app/src/main/assets/i18n/<code>.json`. `python3 tools/check_i18n.py`
vérifie qu'il ne manque ni clé ni paramètre.

## Les animations

Dessinées en code, LED par LED (`events/PixelArt.kt`), et envoyées à la barre au format natif
`.anim` « bicycle1 » des firmwares 1.3 et suivants (en-tête, section `default`, images BGR888),
écrit d'après `lib/anim_file/anim_file_format.h` et `scripts/seq2anim.py` du firmware. Sur un
firmware plus ancien, la première image part en PNG. La planche de toutes les animations est
publiée avec chaque APK : `releases/latest/download/animations.png`.

## Comment ça marche

La BUSY Bar ne lit pas de flux audio, ni le MP3 : seulement des fichiers `.snd`
(PCM 16 bits, mono, 44,1 kHz). Le téléphone fait donc le travail :

1. il décode le son (ExoPlayer pour les radios et les fichiers, le micro ou la capture
   d'Android pour le reste), le ramène en mono 44,1 kHz ;
2. il le découpe en **tranches** de quelques secondes et envoie chacune à la barre
   (`/api/assets/upload`) pendant que la précédente joue, en tournant sur cinq fichiers ;
3. il lance chaque tranche (`/api/audio/play`) à l'heure où la précédente se termine,
   un peu en avance pour compenser le temps de réponse de la barre.

Conséquences :

- **quelques secondes de décalage** (longueur d'une tranche + envoi + marge) ;
- le son demande **environ 88 Ko/s** en continu vers la barre : Réglages → « Mesurer
  le débit » dit si le Wi-Fi suit ;
- un **petit blanc** peut s'entendre entre deux tranches : c'est le point à régler
  avec « Anticipation » (voir plus bas).

Un service de premier plan (notification « Diffusion vers la BusyBar ») garde la
diffusion vivante écran éteint, avec un verrou Wi-Fi haute performance. Le téléphone
doit rester sur le même réseau que la barre : sortez de chez vous, la radio s'arrête.

## Installation

1. Sur la BusyBar : Wi-Fi configuré, adresse IP fixe si possible (bail réservé sur la
   box), et **accès à l'API HTTP en Wi-Fi activé** (avec un code si vous le souhaitez).
   L'interface web de la barre (`http://adresse-de-la-barre`) permet tout cela.
2. Sur le téléphone, ouvrir
   `https://github.com/lades/Sound-Bar/releases/latest/download/SoundBar.apk`,
   télécharger, puis autoriser l'installation depuis le navigateur quand Android le demande.
3. Ouvrir Sound Bar : les réglages s'ouvrent d'eux-mêmes. Saisir l'adresse IP de la barre
   et le mot de passe de l'API (envoyé dans l'en-tête `X-API-Token`), toucher **Tester**, puis **Mesurer le débit**.

## Réglages du son

| Réglage | Défaut | Effet |
|---|---|---|
| Longueur des tranches | 5 s | Plus long : moins de blancs, plus de décalage. |
| Marge au démarrage | 2 s | Réserve contre les hoquets du Wi-Fi. |
| Anticipation | 80 ms | Un blanc entre deux tranches : augmenter. La fin des tranches est mangée : baisser. « Mesurer le débit » donne le temps de réponse de la barre, bon point de départ. |
| Afficher la radio et le titre | non | Le nom de la radio, puis « radio - titre » si la radio envoie ses titres, en texte défilant qui reste jusqu'au titre suivant (accents retirés : les polices de la barre sont en ASCII). « Tester l'affichage » montre la réponse de la barre. Coupé par défaut : en Wi-Fi, le firmware 1.2.4 bloque toute l'API au deuxième appel d'affichage ([busybar-firmware#1103](https://github.com/busy-app/busybar-firmware/issues/1103)). |
| Écouter aussi sur le téléphone | non | Le téléphone joue alors en avance sur la barre. |

## Compiler

Chaque envoi sur `main` déclenche GitHub Actions (`.github/workflows/build.yml`) :
l'APK est compilé et publié dans la release **latest** du dépôt ; chaque nouvelle
version (`versionName`) reçoit en plus son tag `vX.Y.Z` et sa release. En local :
`./gradlew assembleRelease` (JDK 17, SDK Android 35), APK dans
`app/build/outputs/apk/release/`.

Avec `-Psideload` (ce que fait GitHub Actions), l'APK est signé avec une clé fixe rangée
dans le dépôt (`app/soundbar-sideload.p12`), pour qu'une nouvelle version s'installe
par-dessus l'ancienne. Elle n'a aucune valeur de sécurité. Sans cette option, la release
sort non signée, comme l'attend F-Droid.

Android 8 minimum ; la capture du son du téléphone demande Android 10.

## F-Droid

Le dépôt contient ce que demande F-Droid : licence libre, fiche de l'appli
(`fastlane/metadata/android`, en anglais et en français : descriptions, icône, bannière,
captures d'écran, nouveautés par version), tags de version, et le fichier de compilation à proposer au dépôt
`fdroiddata` : `fdroid/com.canett.soundbar.yml`. Le contrôle `.github/workflows/fdroid.yml`
compile l'appli avec les outils de F-Droid à chaque envoi.

F-Droid signe les APK de sa propre clé : une version installée depuis GitHub doit être
désinstallée avant de passer à celle de F-Droid (et inversement).

## Essayé sur une vraie BusyBar

La vidéo en tête de page (13 décembre 2026) montre, sur une vraie barre en Wi-Fi :

- la radio en continu, avec son nom qui défile sur l'écran ;
- la **molette** reçue par le flux d'état : le volume monte et descend de 3 % par cran,
  et l'indication « Volume 65 % » s'affiche sur la barre ;
- les **fonds animés** compressés (égaliseur, plasma et ses couleurs), choisis depuis l'appli ;
- un **message** (« Sortez les poubelles ») avec son animation, son texte et son témoin
  lumineux ; à la fin, l'écran revient de lui-même : le titre sur un voile sombre, puis le fond ;
- le **son du téléphone**, capturé par Android.

La bande-son de la vidéo montre aussi un creux bref (10 à 30 ms) toutes les 5 secondes
pendant la radio : c'est le passage d'une tranche à la suivante. Le réglage « Anticipation »
sert à le combler : l'augmenter de 20 à 30 ms.

## Ce qui reste à vérifier

- le réglage d'anticipation qui fait disparaître ce creux ;
- le débit réel d'envoi vers la barre (« Mesurer le débit ») ;
- les autres fonctions de la molette (réglage et choix du fond depuis la barre), et le
  bouton Retour ;
- le défilement « radio - titre » pour les radios qui envoient leurs titres ;
- la transparence du voile sous le titre : la vidéo ne permet pas de dire si le fond se
  devine dessous ;
- la capture du son du téléphone quand le volume du téléphone est baissé (selon les
  modèles, la capture peut suivre le volume) ;
- les radios HLS (`.m3u8`) et les flux AAC+ à 22 ou 24 kHz (rééchantillonnés en 44,1 kHz).

## Confidentialité

Rien n'est collecté. L'appli ne parle qu'à l'annuaire Radio Browser (recherche, et un
« clic » anonyme par radio lancée, comme l'annuaire le demande), aux radios elles-mêmes,
et à votre BusyBar sur le réseau local. Le micro ne sert que lorsque vous le demandez.

## Licence

MIT (voir `LICENSE`).

## Merci

- [Radio Browser](https://www.radio-browser.info), annuaire de radios libre et collaboratif ;
- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) pour le décodage ;
- [Coil](https://coil-kt.github.io/coil/) pour les logos des radios ;
- [OkHttp](https://square.github.io/okhttp/) pour le flux de la molette ;
- les applis de la boutique BUSY qui ont inspiré les fonds, toutes sous licence MIT :
  [Fireplace](https://github.com/ymolodtsov/fireplace) de Yury Molodtsov (@ymolodtsov),
  pour le feu qu'on attise à la molette ; [Lava Lamp](https://github.com/filipesilva/busybar-lava-lamp)
  de Filipe Silva (@filipesilva), pour la lampe à lave ; [Chaosbox](https://github.com/vladisl0th/busybar-chaosbox)
  de @vladisl0th, pour l'idée de scènes calculées d'avance et changées à la molette, et pour
  son encodeur `.anim` qui a confirmé la lecture des masques et du QOI. Les fonds de Sound Bar
  sont redessinés en code : ni code ni image n'en sont copiés ;
- [busybar-protobuf](https://github.com/busy-app/busybar-protobuf) (BUSY App, MIT) pour le
  format du flux d'état, et les notes de Pranav Karra ([busybar-catabus](https://github.com/Pranav-Karra-3301/busybar-catabus))
  sur la lecture de la molette en Wi-Fi.

---

# Sound Bar in English

[Français](#sound-bar) · **English**

An Android app that turns the **BUSY Bar** into a radio: stations from all over the world,
your favourites, the phone's music, everything the phone plays, and the microphone for
announcements ("Dinner's ready!", after a ding-dong worthy of a small country railway station).

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="190" alt="Radios">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="190" alt="Messages">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="190" alt="Microphone">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="190" alt="Music">
</p>

## What it does

| Tab | Role |
|---|---|
| **Radios** | Searches the free worldwide directory [Radio Browser](https://www.radio-browser.info) (more than 50,000 stations), by name and country; the most listened-to first. Tap a station and it plays on the bar. |
| **Favorites** | A station's heart adds it here; arrows set the order; add a station by its stream address (MP3, AAC, HLS, .pls / .m3u playlists). |
| **Messages** | 22 animated messages to send to the bar, in the manner of Barroque: bins, recycling, dinner, dishes, laundry, bedtime, homework, quiet (on a call), X working from home, X away (back on a given day), X's birthday, leaving in 5 minutes, shower's free, walk the dog, water the plants, close the windows, parcel, coffee, thinking of you, well done X, rain (the washing), free text. Each has its own 16x16 LED animation, its little tune, the colour of its text and of its indicator light; duration from 15 seconds to "until cleared". |
| **Mic** | **Announcement**: tap to talk, tap to broadcast (one minute at most), optional ding-dong; the current radio steps aside for the message, then resumes. **Live**: the microphone non-stop, as an intercom. |
| **Music** | Tracks or a whole folder from the phone (shuffle, loop, next track). **All phone sound** (Android 10+): Spotify, YouTube, podcasts… through Android's audio capture. |

The bottom panel shows what is playing, the speed towards the bar, the delay, the bar's
volume (without its little beep) and the stop button. The station name and the current
title scroll across the bar's screen, at the moment the sound reaches it.

## Animated backgrounds and the wheel

During music (radio, tracks, phone sound), the bar's screen plays a looping animated
background: **fireplace**, **lava lamp**, **equalizer**, **waves**, **northern lights**,
**plasma**, **record and notes**, **starfield**, or nothing. Each comes in five variants:
the height of the flames, the colours, the speed of the stars. The wallpaper button in the
bottom panel opens the backgrounds panel, with their previews.

The bar's **wheel** has three functions; **OK** moves from one to the next, and a hint
shows on the bar for a second or two:

| Function | The wheel… |
|---|---|
| Volume (at start) | sets the bar's volume, 3 % per notch |
| Setting | stokes or calms the fire, changes the colours, speeds up the stars |
| Background | moves to the next or previous background |

**Back** (or the slider) hands the screen back to the bar; the music goes on, and the
backgrounds panel offers to show it again. The panel also has its own wheel (−, OK, +).

If the title is shown, it passes over the background each time it changes, on a dark veil,
for as long as it takes to scroll; without a background, it stays on screen as before.

How it works:

- the backgrounds are computed on the phone frame by frame (`backdrops/Backdrops.kt`), as
  exact loops: the fire, for instance, depends only on the latest embers, which come round
  in a loop. The bar replays them by itself (an `animation` element, looped): nothing
  travels while the music plays;
- each frame only carries the pixels that changed, compressed "QOI style", the way the
  firmware reads them (`lib/anim_file`); colours are reduced to a palette of 24 to 48 shades,
  each stored in its own slot of the decoder's table. A background thus weighs 9 to 120 KB:
  it is sent once, then kept on the bar;
- the wheel and OK arrive through the status stream `/api/status/ws` (protobuf messages,
  following [busybar-protobuf](https://github.com/busy-app/busybar-protobuf)): while
  Sound Bar holds the screen, the firmware keeps the wheel, OK and Start to itself and only
  reports them. Outside our screen we do not react: the bar does what it usually does;
- this stream also carries the screen image (about 10 frames per second): if the sound
  stutters, Settings → "Use the BusyBar's wheel and OK button" turns it off;
- the backgrounds need a recent firmware (API 27.14 or later); otherwise, the title alone,
  as before;
- after a message (Messages tab), the screen is redrawn once it has finished.

The contact sheet of all backgrounds is published with every APK:
`releases/latest/download/fonds.png`.

## Languages

The interface speaks 20 languages: English, Chinese (simplified), Hindi, Spanish, French,
Arabic, Bengali, Portuguese, Russian, Urdu, Indonesian, German, Japanese, Marathi, Telugu,
Turkish, Tamil, Vietnamese, Korean and Italian. The phone's language is picked
automatically, English otherwise; Settings → Language to change it. Arabic and Urdu are
shown right to left.

The bar's fonts only draw ASCII: texts sent to the bar lose their accents (*ü* becomes *ue*
in German, *ı* becomes *i* in Turkish), Russian is transliterated, and languages without
a Latin alphabet send their messages in English.

A language is one file: `app/src/main/assets/i18n/<code>.json`. `python3 tools/check_i18n.py`
checks that no key or parameter is missing.

## The animations

Drawn in code, LED by LED (`events/PixelArt.kt`), and sent to the bar in the native
`.anim` "bicycle1" format of firmware 1.3 and later (header, `default` section, BGR888
frames), written from the firmware's `lib/anim_file/anim_file_format.h` and
`scripts/seq2anim.py`. On older firmware, the first frame goes as a PNG. The contact sheet
of all animations is published with every APK: `releases/latest/download/animations.png`.

## How it works

The BUSY Bar does not read audio streams, nor MP3: only `.snd` files
(16-bit PCM, mono, 44.1 kHz). So the phone does the work:

1. it decodes the sound (ExoPlayer for stations and files, the microphone or Android's
   capture for the rest) and brings it down to mono 44.1 kHz;
2. it cuts it into **chunks** of a few seconds and sends each one to the bar
   (`/api/assets/upload`) while the previous one plays, rotating over five files;
3. it starts each chunk (`/api/audio/play`) when the previous one ends, slightly early to
   make up for the bar's response time.

Consequences:

- **a few seconds of delay** (one chunk's length + upload + margin);
- the sound needs **about 88 KB/s** towards the bar, continuously: Settings → "Measure
  speed" tells whether the Wi-Fi keeps up;
- a **short gap** may be heard between two chunks: that is what "Head start between chunks"
  is for (see below).

A foreground service (notification "Streaming to the BusyBar") keeps the stream alive with
the screen off, with a high-performance Wi-Fi lock. The phone must stay on the same network
as the bar: leave the house, and the radio stops.

## Installation

1. On the BusyBar: Wi-Fi set up, a fixed IP address if possible (reserved lease on the
   router), and **HTTP API access over Wi-Fi turned on** (with a password if you wish).
   The bar's web interface (`http://bar-address`) does all of this.
2. On the phone, open
   `https://github.com/lades/Sound-Bar/releases/latest/download/SoundBar.apk`,
   download it, then allow installation from the browser when Android asks.
3. Open Sound Bar: the settings open by themselves. Enter the bar's IP address and the API
   password (sent in the `X-API-Token` header), tap **Test**, then **Measure speed**.

## Sound settings

| Setting | Default | Effect |
|---|---|---|
| Chunk length | 5 s | Longer: fewer gaps, more delay. |
| Start-up margin | 2 s | A reserve against Wi-Fi hiccups. |
| Head start between chunks | 80 ms | A gap between two chunks: raise it. The end of each chunk gets cut off: lower it. "Measure speed" gives the bar's response time, a good starting point. |
| Show the station and title on the bar | off | The station name, then "station - title" if the station sends its titles, as scrolling text that stays until the next title (accents removed: the bar's fonts are ASCII). "Test the display" shows the bar's answer. Off by default: over Wi-Fi, firmware 1.2.4 freezes the whole API on the second display call ([busybar-firmware#1103](https://github.com/busy-app/busybar-firmware/issues/1103)). |
| Also play on the phone | off | The phone then plays ahead of the bar. |

## Building

Every push to `main` triggers GitHub Actions (`.github/workflows/build.yml`): the APK is
built and published in the repository's **latest** release; each new version
(`versionName`) also gets its `vX.Y.Z` tag and its own release. Locally:
`./gradlew assembleRelease` (JDK 17, Android SDK 35), APK in
`app/build/outputs/apk/release/`.

With `-Psideload` (what GitHub Actions does), the APK is signed with a fixed key kept in
the repository (`app/soundbar-sideload.p12`), so that a new version installs over the old
one. It has no security value. Without that option, the release comes out unsigned, as
F-Droid expects.

Android 8 minimum; capturing the phone's sound needs Android 10.

## F-Droid

The repository holds what F-Droid asks for: a free licence, the app's store listing
(`fastlane/metadata/android`, in English and French: descriptions, icon, banner,
screenshots, what's new per version), version tags, and the build file to propose to the `fdroiddata` repository:
`fdroid/com.canett.soundbar.yml`. The `.github/workflows/fdroid.yml` check builds the app
with F-Droid's tools on every push.

F-Droid signs APKs with its own key: a version installed from GitHub must be uninstalled
before switching to F-Droid's (and the other way round).

## Tried on a real BusyBar

The video at the top of this page (13 December 2026) shows, on a real bar over Wi-Fi:

- the radio playing continuously, with its name scrolling across the screen;
- the **wheel** received through the status stream: the volume goes up and down 3 % per
  notch, and the hint "Volume 65 %" shows on the bar;
- the compressed **animated backgrounds** (equalizer, plasma and its colours), picked in the app;
- a **message** ("Take the bins out") with its animation, its text and its indicator
  light; when it ends, the screen comes back by itself: the title on a dark veil, then the
  background;
- the **phone's sound**, captured by Android.

The video's soundtrack also shows a brief dip (10 to 30 ms) every 5 seconds during the
radio: that is the switch from one chunk to the next. The "Head start between chunks"
setting is there to close it: raise it by 20 to 30 ms.

## Still to check

- the head-start value that makes this dip disappear;
- the real upload speed to the bar ("Measure speed");
- the wheel's other functions (setting and choice of background from the bar), and the
  Back button;
- "station - title" scrolling for stations that send their titles;
- the transparency of the veil under the title: the video does not show whether the
  background can be seen through it;
- capturing the phone's sound when the phone's volume is turned down (depending on the
  model, the capture may follow the volume);
- HLS stations (`.m3u8`) and AAC+ streams at 22 or 24 kHz (resampled to 44.1 kHz).

## Privacy

Nothing is collected. The app only talks to the Radio Browser directory (searches, and one
anonymous "click" per station started, as the directory asks), to the stations themselves,
and to your BusyBar on the local network. The microphone is only used when you ask for it.

## Licence

MIT (see `LICENSE`).

## Thanks

- [Radio Browser](https://www.radio-browser.info), a free and collaborative radio directory;
- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) for decoding;
- [Coil](https://coil-kt.github.io/coil/) for the station logos;
- [OkHttp](https://square.github.io/okhttp/) for the wheel's stream;
- the BUSY store apps that inspired the backgrounds, all under the MIT licence:
  [Fireplace](https://github.com/ymolodtsov/fireplace) by Yury Molodtsov (@ymolodtsov),
  for the fire you stoke with the wheel; [Lava Lamp](https://github.com/filipesilva/busybar-lava-lamp)
  by Filipe Silva (@filipesilva), for the lava lamp; [Chaosbox](https://github.com/vladisl0th/busybar-chaosbox)
  by @vladisl0th, for the idea of scenes computed in advance and switched with the wheel, and
  for its `.anim` encoder, which confirmed how masks and QOI are read. Sound Bar's
  backgrounds are drawn anew in code: neither code nor images were copied from them;
- [busybar-protobuf](https://github.com/busy-app/busybar-protobuf) (BUSY App, MIT) for the
  status stream format, and Pranav Karra's notes ([busybar-catabus](https://github.com/Pranav-Karra-3301/busybar-catabus))
  on reading the wheel over Wi-Fi.
