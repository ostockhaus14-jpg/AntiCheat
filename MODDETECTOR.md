# GlowAC ModDetector

## Verhalten

Der ModDetector wertet ausschliesslich passive Verbindungsdaten aus, die Paper bereits bereitstellt:

- `Player#getClientBrandName()`: den vom Client gesendeten Brand-String;
- `Player#getListeningPluginChannels()`: die Plugin-Channel-Namen, die der Client als empfangene Channels angekuendigt hat.

Die Daten werden nach dem Verbinden regelmaessig gelesen. Der Detector sendet keine Probes an den Client. Es werden keine Sign-, Buch-, Inventar-, Chat- oder sonstigen Client-Fenster geoeffnet – auch nicht kurzzeitig.

## Grenzen

Ein Paper-Server kann nicht den lokalen Mods-Ordner, laufende Launcher-Prozesse oder die vollstaendige Mod-Liste des Clients auslesen. Ein Client kann Brand- und Channel-Angaben veraendern oder verbergen. Launcher-Namen sind daher nur dann erkennbar, wenn der Client sie selbst meldet. Prism/PolyMC und andere Launcher koennen beispielsweise einen neutralen Brand senden.

Die Referenzdatenbank enthaelt auch TRANSLATE-, KEYBIND- und Variant-Signale. Diese werden bewusst nicht ausgefuehrt, weil sie aktive Client-Abfragen voraussetzen und der Vorgabe ohne UI widersprechen. Dadurch koennen z. B. Meteor- oder Baritone-Installationen unerkannt bleiben, wenn sie keine passenden passiven Signale senden.

Die Erkennung beginnt, sobald Paper die Player-Verbindung und deren Daten zur Verfuegung stellt. Ein garantierter Scan waehrend des Minecraft-Ladebildschirms ist mit einem normalen serverseitigen Paper-Plugin nicht moeglich.

## Vertrauensstufen

- NIEDRIG: Brand-Treffer. Leicht faelschbar.
- MITTEL: vom Client angekuendigter Plugin-Channel. Ebenfalls manipulierbar.
- HOCH: derselbe Eintrag passt zu Brand und Channel. Das ist weiterhin kein kryptografischer Beweis.

Alle Eintraege sind standardmaessig nur Meldungen. Automatische Kicks oder Bans sind absichtlich nicht aktiviert.

## Befehle

- `/moddetector alerts` – eigene Detector-Meldungen ein-/ausschalten.
- `/moddetector info <Spieler>` – zuletzt empfangene passive Signale eines Online-Spielers ansehen.
- `/moddetector reload` – moddetector.yml neu laden.

Berechtigungen:

- `moddetector.alerts`
- `moddetector.admin`

Die Datenbank liegt nach dem ersten Start unter `plugins/ModTools/moddetector.yml` und kann dort angepasst werden.
