# Die PvP-Schule – Fabric-Mod für Minecraft 26.2

## Bauen
Du brauchst Java 25 (z. B. von adoptium.net) und Internet. Im Projektordner:
- Windows: `gradlew.bat build`
- Mac/Linux: `./gradlew build`

Die Mod liegt danach in `build/libs/pvpschule-1.0.0.jar`. Kopiere sie zusammen mit der **Fabric API** (26.2) in den `mods`-Ordner; der Fabric Loader muss installiert sein.

## Befehle
| Befehl | Wirkung |
|---|---|
| `/pvp` (oder Taste O) | Menü |
| `/pvp hud` | HUD-Einstellungen (`an` / `aus`) |
| `/pvp ueben <Technik>` | Übung starten |
| `/pvp stop` | Übung beenden |
| `/pvp analyse` | letzte Kampf-Analyse (`start`, `stop`, `modus <Name>`) |
| `/pvp mace <Höhe> <Density>` | Mace-Rechner |

Tasten J / K zählen bei Übungen ohne automatische Erkennung einen Versuch als geschafft / daneben.

## Grenzen
- Die Erkennung schaut nur auf deine Tasten, Items und deinen Spielerzustand. Sie schätzt: Bei hohem Ping können Urteile danebenliegen.
- Die Modus-Erkennung geht nach deinem Inventar. Falsch erkannt: `/pvp analyse modus ...`.
- Die Mod drückt nichts für dich. Prüfe trotzdem die Regeln deines Servers.
