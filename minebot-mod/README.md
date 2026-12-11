# MineBot Panel – Fabric-Mod für Minecraft 26.3

Drück **M** im Spiel → Panel öffnet sich:
Material wählen (Diamant, Eisen, Netherit, Quarz, Holz …), Menge einstellen,
mit **→ Farmwelt** / **→ Nether** hinteleportieren, **▶ Start**.
Das Abbauen und Laufen übernimmt Baritone (meidet Lava, nimmt das passende Werkzeug).

Sicherheit: Bei wenig Leben oder vollem Inventar stoppt die Mod und schickt dich mit `/home` nach Hause.

## 1. Mod-Datei bauen (ohne PC-Kenntnisse, über GitHub)
1. Kostenloses Konto auf github.com anlegen → **New repository** → z. B. `minebot`.
2. **Add file → Upload files** → den *Inhalt* dieses Ordners hochladen (inkl. `.github`-Ordner).
3. Tab **Actions** → der Build startet automatisch (ca. 5 Min.).
4. Im fertigen Lauf unten unter **Artifacts**:
   - `minebot-panel` → die Mod
   - `baritone-26.3` → Baritone (die Datei mit `fabric` im Namen nehmen)

Alternativ am PC (Java 25 installiert): `gradlew build` → `build/libs/minebot-panel-1.0.0.jar`

## 2. Installieren
1. Fabric Loader für 26.3 installieren: https://fabricmc.net/use/
2. In `.minecraft/mods/` legen:
   - `minebot-panel-1.0.0.jar`
   - Baritone-Jar (aus Schritt 1)
   - Fabric API für 26.3 (modrinth.com/mod/fabric-api)
3. Mit dem Fabric-Profil starten.

## Plot-Modus (Plotwelt)
1. Stell dich auf **eine Ecke** deines Plots → M → **Ecke 1 hier**.
2. Geh zur **gegenüberliegenden Ecke** → M → **Ecke 2 hier**.
3. **Tiefe** wählen (wie weit unter den Boden; „ganz“ = bis Y -63) und **Plot: AN**.
4. Material wählen → **▶ Start**. Mit **Alles** wird der komplette Plot abgetragen.

Abgebaut wird nur, was in der Box liegt (bis 30 Blöcke über dem Boden, damit auch Bäume
erfasst werden). Steht der Bot mehr als 2 Blöcke außerhalb, stoppt die Mod sofort.
Am Rand kann Baritone kurz auf dem Weg neben dem Plot stehen, um Randblöcke zu erreichen.
Die Menge spielt im Plot-Modus keine Rolle: Es wird alles passende im Plot abgebaut.

## 3. Befehle deines Servers anpassen
Nach dem ersten Start: `.minecraft/config/minebot.properties`
```
farmwelt=warp farmwelt
nether=warp nether
heim=home
minLeben=8
heimBeiVollemInventar=true
```
Trag hier die echten Befehle deines Servers ein (z. B. `farmwelt=fw` oder `nether=warp farmnether`).

## Materialien (3 Seiten, mit „◂ Seite ▸“ blättern)
- **Seite 1:** Diamant, Eisen, Gold, Kohle, Kupfer, Redstone, Lapis, Smaragd, Quarz, Nethergold,
  Netherit, Glowstone, Obsidian, Holz (alle Sorten), Sand, Kies, Stein, Erde, Netherrack, Alles (nur Plot)
- **Seite 2:** Eiche, Birke, Fichte, Dschungel, Akazie, Schwarzeiche, Mangrove, Kirsche, Netherholz,
  Laub, Roter Sand, Ton, Schlamm, Schnee, Eis, Terrakotta, Kürbis, Melone, Bambus, Zuckerrohr
- **Seite 3:** Seelensand, Basalt, Blackstone, Magma, Warzenblock, Shroomlight, Endstein, Amethyst,
  Calcit, Tuffstein, Granit, Diorit, Andesit, Deepslate, Prismarin, Moos, Tropfstein, Myzel, Sandstein

### Eigene Blöcke hinzufügen
In `config/minebot.properties` eine Zeile pro Eintrag (Minecraft-Blocknamen, mit Komma getrennt):
```
eigene.Kakao=cocoa
eigene.Wolle=white_wool,black_wool
eigene.Kerzen=candle
```
Nach dem Neustart erscheinen sie mit ★ auf der letzten Seite.

## Tipps
- Holz: Baritone fällt die Stämme, das Laub bleibt hängen und verschwindet von selbst.
- Zuckerrohr/Bambus: Baritone baut die ganze Pflanze ab – unten ein Stück stehen lassen geht nicht.
- Mehrere Spitzhacken + Essen mitnehmen. Hungern musst du selbst im Blick behalten (die Mod warnt).
- Netherit (Ancient Debris) liegt im Nether auf Höhe Y 8–22.
- Taste ändern: Optionen → Steuerung → Tastenbelegung → „MineBot“.
- Baritone geht auch direkt per Chat: `#mine 64 diamond_ore`, `#stop`.
- **Achtung:** Viele Server verbieten Baritone / Auto-Mining. Vorher die Regeln lesen.
