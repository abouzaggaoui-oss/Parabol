# Parabol voor LG webOS

De tv-app voor LG-tv's met webOS 4.0 of nieuwer (vanaf modeljaar 2018), met dezelfde functies en huisstijl als de Android-app.

## Op je tv zetten

LG laat apps van buiten de LG-winkel alleen toe in de ontwikkelaarsmodus.

1. Maak een gratis account op [webostv.developer.lge.com](https://webostv.developer.lge.com).
2. Installeer op de tv de app **Developer Mode** uit de LG-winkel, log in en zet **Dev Mode Status** en daarna **Key Server** aan. De tv start opnieuw op.
3. Installeer op je computer [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop/releases), voeg de tv toe en installeer het `.ipk`-bestand uit de map [download](download).

De ontwikkelaarsmodus verloopt na een tijd. Verleng hem op tijd in de app Developer Mode; anders verwijdert de tv Parabol.

## Zelf bouwen

```bash
npm ci
```

```bash
npm test
```

```bash
npm run package
```

Het bestand komt in `out/`.

## Opzet

- `build.js` maakt één script van de gedeelde bestanden in `../desktop/app/js` en `src/`, vertaald voor Chrome 53 (webOS 4).
- `src/names.js`, `lineup.js` en `homerows.js` volgen `ChannelName.kt`, `ChannelGroups.kt` en `HomeRows.kt`. Pas je daar regels aan, doe het dan ook hier; `npm test` controleert de zendernamen met de voorbeelden uit de Android-tests.
- `service/` is een kleine tussenstap op de tv zelf, voor aanbieders die een webapp niet rechtstreeks laten ophalen. Hij luistert alleen op 127.0.0.1 en vraagt een willekeurige sleutel.
- Ondertiteling en geluidssporen lopen via de mediaspeler van de tv (`luna://com.webos.media`). Dat is geen officieel gedocumenteerde weg en kan per webOS-versie verschillen.
