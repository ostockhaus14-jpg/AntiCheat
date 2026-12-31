# GlowAC ModDetector

## Verhalten

Der ModDetector wertet ausschliesslich passive Client-Signale aus:

- den vom Client gesendeten Minecraft-Brand-String;
- Plugin-Channel-Namen, die der Client selbst ueber seinen Register-Payload bekannt gibt;
- bekannte Channel-Nachrichten, nachdem ein passender Channel registriert wurde.

Es werden keine Pakete mit UIs, Sign-Editoren, Buechern, Inventaren, Chat-Prompts oder aehnlichen Probe-Fenstern an den Client gesendet. Es gibt auch keine unsichtbaren oder kurz aufblinkenden Fenster.

## Grenzen

Ein Paper-Server kann nicht den lokalen Mods-Ordner, die Launcher-Prozesse oder die vollstaendige Mod-Liste des Clients lesen. Ein Client kann Brand- und Channel-Angaben veraendern oder verbergen. Launcher-Namen sind daher nur dann erkennbar, wenn der Client sie selbst meldet. Prism/PolyMC und andere Launcher koennen beispielsweise einen neutralen Brand senden.

Die mitgelieferte Referenzdatenbank enthaelt viele TRANSLATE-, KEYBIND- und Variant-Signale. Diese werden bewusst nicht ausgefuehrt, weil sie aktive Client-Abfragen voraussetzen und mit der Vorgabe ohne UI nicht vereinbar sind. Dadurch koennen z. B. Meteor- oder Baritone-Installationen unerkannt bleiben, wenn sie keine passenden passiven Signale senden.

## Vertrauensstufen

- NIEDRIG: Brand-Treffer. Leicht faelschbar.
- MITTEL: vom Client angekuendigter Plugin-Channel. Ebenfalls manipulierbar.
- HOCH: derselbe Eintrag passt zu Brand und Channel. Das ist weiterhin kein kryptografischer Beweis.

Alle Eintraege sind standardmaessig nur Meldungen. Automatische Kicks oder Bans sind absichtlich nicht aktiviert.

## Befehle

- /moddetector alerts – eigene Detector-Meldungen ein-/ausschalten.
- /moddetector info <Spieler> – zuletzt empfangene passive Signale eines Online-Spielers ansehen.
- /moddetector reload – moddetector.yml neu laden.

Berechtigungen:

- moddetector.alerts
- moddetector.admin

Die Datenbank liegt nach dem ersten Start unter plugins/ModTools/moddetector.yml und kann dort angepasst werden.
