# Parabol voor macOS en Windows (desktop)

De desktopversie van Parabol, gebouwd met Electron. Parabol bevat geen content: je speelt af van je eigen aanbieder (Xtream Codes API of een M3U-afspeellijst). Vanaf **v2.2.0** heeft hij dezelfde opzet en functies als de Android-app v2.2.0.

## Nieuw in v2.9.0

- **Nieuw ontwerp**, gelijk aan de Android-app: de zender die je het laatst keek speelt zonder geluid achter Home, met daaronder wat er nu op je favorieten is.
- **Live tv**: de zender speelt door achter de tv-gids, met de groepen als knoppen erboven.
- **Nieuw logo** en oranje als accentkleur in plaats van geel.
- **Instellingen › Beeld op de achtergrond** zet het beeld achter de menu's uit.

## Nieuw in v2.8.0

- **Opnemen is verwijderd**, op de computer en in de Android-app, zodat beide versies gelijk blijven. Opnames die al gemaakt zijn, blijven in de map Films/Parabol (Video's/Parabol op Windows) staan.
- Op Windows sluit Parabol nu gewoon af als je het venster sluit; er staat geen icoon meer in het systeemvak.

## Nieuw in v2.7.0

- **M3U-afspeellijsten**: naast Xtream kun je bij een account nu ook de link van een M3U-afspeellijst plakken. Zenders, films en series uit de lijst komen in dezelfde schermen, met groepen zoals in de lijst. Staat er een tv-gids (XMLTV, ook .gz) in de lijst, of vul je die link zelf in, dan zie je ook de tv-gids.
- Groepen worden alleen nog als land gebundeld bij een echte landcode of taalcode (NL, UK, EN …).

## Nieuw in v2.6.3

- **Tv-gids leesbaar**: veel aanbieders leveren dubbele of overlappende programma's aan, waardoor blokken en titels in de tv-gids over elkaar heen vielen. Parabol toont nu per tijdvak één programma: dubbele worden weggelaten en een overlappend programma begint waar het vorige eindigt.

## Nieuw in v2.6.1

De eerste keer laden is weer even snel als vóór 2.6.0, en de opgeslagen lijsten worden alleen nog bijgewerkt als er iets veranderd is.

## Nieuw in v2.6.0

- **Sneller starten**: Parabol onthoudt zenders, films en series op het toestel en toont ze bij het starten meteen.
- **Alleen ophalen wat ontbreekt**: bij het starten haalt Parabol alleen groepen op die nieuw zijn of die je net hebt aangezet in Groepen beheren. Groepen die al geladen zijn, worden niet opnieuw opgehaald.
- **Instellingen › Vernieuwen** haalt alle zichtbare groepen opnieuw op, bijvoorbeeld voor nieuwe films in een bestaande groep.
- Bij weinig groepen tegelijk vraagt Parabol per groep op; bij veel groepen in één keer, omdat dat dan sneller is.

## Nieuw in v2.5.2

Ingebouwd demo-account: log in met server-URL `demo`, gebruikersnaam `demo` en wachtwoord `demo` om Parabol te proberen zonder abonnement. Verzonnen zenders en tv-gids; de video's zijn de open films van de [Blender Foundation](https://www.blender.org) (CC BY 3.0). Desktop en Android hebben nu hetzelfde versienummer.

## Nieuw in v2.4.1

Accountkeuze toont alleen de accountnaam; de naam is verplicht. Ondertiteling die in de film zelf zit (tekst-ondertitels zoals SRT/ASS in .mkv) kies je in de speler bovenin; ondertitels als beeld (PGS/DVD) worden getoond maar zijn niet te gebruiken.

## Nieuw in v2.4.0

Parabol start altijd op de accountkeuze, ook met één account. De instelling "Tijdcorrectie tv-gids" is verwijderd.

## Nieuw in v2.3.0: accountkeuze

Met meerdere accounts opent Parabol op **"Wie kijkt er?"**: kies een account en je komt op Home; Esc brengt je terug naar de keuze. Bij inloggen en toevoegen geef je het account een eigen naam, los van de gebruikersnaam. Wisselen kan ook via je accountnaam rechtsboven op Home.

## Nieuw in v2.2.4: geluid loopt gelijk bij HEVC-films en na verder kijken

Bij omgezette films (vooral HEVC/H.265 in .mkv) liep het geluid seconden achter wanneer de film niet vanaf het begin startte, bijvoorbeeld bij verder kijken of spoelen. Door een afrondingsverschil van een fractie van een milliseconde sprong het beeld naar een eerder beginpunt dan het geluid. Beide starten nu altijd op hetzelfde punt. De handmatige geluidsknop uit v2.2.3 is weer weg. Onder de titel staat nog wel het formaat van de film en hoe hij wordt afgespeeld.

## Nieuw in v2.2.2: geluid loopt gelijk

Bij omgezette films (mkv, AC3/DTS-geluid) kon het geluid een paar seconden voor of achter lopen. Dat gebeurde bij bestanden waarin geluid en beeld niet precies op hetzelfde moment beginnen (komt vaak voor) en na spoelen of verder kijken. Parabol knipt beeld en geluid nu op hetzelfde punt en legt het begin van het geluid exact gelijk met het eerste beeld.

## Nieuw in v2.2.1: films in elk formaat

Films en series zijn vaak .mkv-bestanden of hebben geluid in AC3, E-AC3, DTS of TrueHD. De ingebouwde speler van de desktop-app kon die niet afspelen ("mogelijk ondersteunt deze speler het formaat niet"). Parabol onderzoekt nu eerst elk bestand en zet wat niet direct afspeelbaar is tijdens het kijken om (beeld meestal ongewijzigd, geluid naar AAC). Bij zo'n film zie je een eigen afspeelbalk: spoelen (ook met ← en →), pauzeren (spatie), volledig scherm (F) en, als de film meerdere audiosporen heeft, een keuzelijst voor de taal. Ondertiteling blijft na het spoelen gelijk lopen. Lukt het toch niet, dan zegt de melding waarom (bijvoorbeeld "de server weigert deze video (403)").

Voor de Mac zijn er nu twee bestanden: **Apple Silicon** (M1, M2, M3, M4 …) en **Intel**. Welke je hebt, zie je bij Apple-menu › Over deze Mac.

Hiervoor wordt [FFmpeg](https://ffmpeg.org) meegeleverd (via het pakket `ffmpeg-static`, GPL-licentie; de licentie staat bij de app in `node_modules/ffmpeg-static`).

## Downloaden

Kant-en-klare bestanden staan bij de release **Parabol Desktop** op de [releasepagina](https://github.com/abouzaggaoui-oss/Parabol/releases):

- **macOS**: `Parabol-Desktop-<versie>-macOS-AppleSilicon.dmg` (M-chip) of `…-macOS-Intel.dmg`. Openen en Parabol naar Apps slepen. De eerste keer: rechtsklik op Parabol › **Open** (of Systeeminstellingen › Privacy en beveiliging › **Toch openen**), omdat de app niet bij Apple is geregistreerd.
- **Windows**: `…-Windows-Setup.exe` (installer) of `…-Windows-Portable.exe` (zonder installatie). SmartScreen kan de eerste keer waarschuwen: **Meer info › Toch uitvoeren**.

De bestanden worden automatisch gebouwd door de workflow *Desktop (macOS + Windows)* zodra er in deze map iets verandert en het versienummer in `package.json` nieuw is.

## Wat erin zit

- **Home**: de zender die je het laatst keek speelt zonder geluid op de achtergrond, met daaronder wat er nu op je favorieten is. Bovenaan Home, Live tv, Films en Series; instellingen en je account rechtsboven. Het beeld op de achtergrond kan uit bij Instellingen.
- **Live tv**: groepen als knoppen (de eerste knop opent de hele lijst met zoeken) en zenders met een **tijdlijn van de tv-gids**; de zender speelt door op de achtergrond.
  - Een zender kiezen opent hem **volledig scherm**. **Esc** gaat terug naar de gids, nog een keer Esc gaat naar Home.
  - Volledig scherm: **↑ ↓** of Page Up/Down = zappen, **Enter** of klikken = 3 seconden de zender en het programma.
  - Favoriet maken: **rechtsklik** op een zender of poster, of de ster.
  - Speelt een zender niet als HLS, dan probeert Parabol automatisch MPEG-TS.
- **Films en Series**: groepen als knoppen, posters eronder, met zoeken; series met seizoenen en afleveringen. Films en afleveringen gaan **verder waar je was gebleven**.
- **Speler** voor films, series en terugkijken: afspeelbalk, ondertiteling laden (.srt/.vtt) of zoeken via OpenSubtitles, audiospoor kiezen, vorige/volgende aflevering.
- **Tv-gids** per zender met **terugkijken** bij zenders die dat ondersteunen.
- **Instellingen**: meerdere accounts, OpenSubtitles-key en **Groepen beheren**: per land in één keer aan of uit, of per groep.
- Op de Mac de gewone menubalk (Cmd+Q, kopiëren/plakken, volledig scherm).

Je eerdere accounts, favorieten en verborgen groepen blijven bewaard.

## Zelf bouwen of starten

Vereist: Node.js.

```
npm install
npm start            # direct starten, zonder te bouwen
npm run dist:win     # Windows
npm run dist:mac     # macOS (alleen op een Mac)
```
