# Sound Bar

Une appli Android qui fait de la **BUSY Bar** une radio : les radios du monde entier,
vos favoris, la musique du téléphone, tout ce que joue le téléphone, et le micro pour
les annonces (« À table ! », précédé d'un ding-dong de gare de province).

https://github.com/user-attachments/assets/02739b26-0c39-4438-91f4-f1b71547c20e

*Sur une vraie BusyBar : radio, volume, messages, micro, son du téléphone et fonds animés.*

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
   `https://github.com/<compte>/<dépôt>/releases/latest/download/SoundBar.apk`,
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

## F-Droid

Le dépôt contient ce que demande F-Droid : licence libre, fiche de l'appli
(`fastlane/metadata/android`, en anglais et en français : descriptions, icône, bannière,
nouveautés par version), tags de version, et le fichier de compilation à proposer au dépôt
`fdroiddata` : `fdroid/com.canett.soundbar.yml`. Le contrôle `.github/workflows/fdroid.yml`
compile l'appli avec les outils de F-Droid à chaque envoi.

F-Droid signe les APK de sa propre clé : une version installée depuis GitHub doit être
désinstallée avant de passer à celle de F-Droid (et inversement).

Android 8 minimum ; la capture du son du téléphone demande Android 10.

## Ce qui reste à vérifier sur l'appareil

Écrit d'après l'API locale de la barre telle que la décrit la bibliothèque officielle
`busylib` ; pas encore essayé sur une vraie BusyBar :

- le **blanc entre deux tranches** et la bonne valeur d'anticipation ;
- le débit réel d'envoi vers la barre en Wi-Fi ;
- le texte défilant (`/api/display/draw`, police `normal`, priorité 50 : conforme à la spécification OpenAPI 27.16 de l'API) ;
- la capture du son du téléphone quand le volume du téléphone est baissé (selon les
  modèles, la capture peut suivre le volume) ;
- les radios HLS (`.m3u8`) et les flux AAC+ à 22 ou 24 kHz (rééchantillonnés en 44,1 kHz) ;
- les fonds animés compressés (masques et pixels « QOI » relus par un test qui reproduit
  le décodeur du firmware, mais pas encore vus sur une vraie barre), le voile
  semi-transparent sous le titre, et la réception de la molette en Wi-Fi.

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
