# LAN-Call

LAN-Call ist eine Windows-Desktopanwendung für Sprachkommunikation, Chat und Dateiübertragungen im lokalen Netzwerk. Geräte verbinden sich direkt im LAN; ein zentrales Konto ist nicht vorgesehen.

## Stand im Repository

Der Quellstand in diesem Repository ist maßgeblich. Die JavaFX-Anwendung lädt die vorhandene HTML/CSS-Oberfläche und bindet sie an LAN-Erkennung, Opus-Sprache, Chat, Dateiübertragung und den vorhandenen LAN-Update-Code an.

- LAN-Erkennung über UDP-Broadcast.
- Sprachpakete mit Opus über UDP.
- Chat über TCP bei ausgewähltem Online-Kontakt; Broadcast-Nachrichten verwenden UDP. Direkte TCP-Nachrichten werden bestätigt. Offline-Nachrichten werden lokal vorgemerkt und bei erneutem Kontakt zugestellt.
- Dateiübertragung über TCP. Empfangene Dateien werden per SHA-256 geprüft; unvollständige Dateien bleiben als `.part` für einen erneuten Übertragungsversuch erhalten.
- Der Update-Code tauscht die Anwendungs-JAR aus. Er aktualisiert kein vollständiges `jpackage`-App-Image samt Laufzeit.

Diese Funktionen sind im Code vorhanden; die Tests für zwei Geräte und das Update-App-Image sind noch offen. Es wird keine Vollversion oder Release aus diesem Stand abgeleitet.

## Voraussetzungen

- Windows 10 oder neuer, 64-Bit
- JDK 25 mit `javac`, `jar` und `jpackage` (nur für den Build)
- PowerShell
- Internetzugang für den ersten Build zum Abruf der festgelegten JavaFX- und Concentus-JARs

## Build unter Windows

Im Repository-Ordner:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\\build.ps1
```

Das Skript lädt JavaFX 25.0.1 und Concentus 1.0.2 mit festgelegten SHA-256-Prüfsummen. Eine abweichende oder beschädigte JAR führt zum Abbruch. Concentus wird beim Kompilieren über den Modulpfad aufgelöst und für die App im Classpath mitgeliefert; JavaFX-Module werden in die Laufzeit des App-Images aufgenommen.

Das Ergebnis liegt unter `dist\\LAN-Call`; der Einstiegspunkt ist `dist\\LAN-Call\\LAN-Call.exe`. Es ist ein portables App-Image. Für einen Windows-Installer (MSI) kann zusätzlich ` .\build.ps1 -Installer ` ausgeführt werden; dafür wird WiX benötigt. Das MSI liegt in `dist\installer` und installiert LAN-Call für das aktuelle Windows-Benutzerkonto mit Startmenü- und Desktop-Verknüpfung. App-Image und MSI sind nicht signiert. Der Windows-Workflow prüft den App-Image-Start und die MSI-Installation und lädt beides als Actions-Artefakte hoch; er veröffentlicht kein Release. Das App-Icon ist für EXE, Fenster und Tray einheitlich.

## Netzwerk

| Port | Zweck | Protokoll |
| --- | --- | --- |
| 49000 | LAN-Erkennung | UDP |
| 49001 | Sprache | UDP |
| 49002 | Chat und Chat-Broadcast | TCP und UDP |
| 49003 | Dateien | TCP |
| 49004 | Update-Austausch | TCP |

Erlaube LAN-Call in der Windows-Firewall für private Netzwerke. Ein Test der konkreten Firewallkonfiguration auf mehreren PCs steht noch aus.

## Lokale Daten

- Offline-Nachrichten und Logs: `%USERPROFILE%\\.lancall\\outbox` und `%USERPROFILE%\\.lancall\\logs`
- Empfangene Dateien: standardmäßig `%USERPROFILE%\\Downloads\\LAN-Call`
- Geräte-ID und weitere Netzwerkpräferenzen: Java Preferences unter dem Windows-Benutzerkonto

## Abhängigkeiten und Lizenzen

- OpenJFX 25.0.1: GPLv2 mit Classpath Exception. Die Lizenztexte liegen unter `LICENSES/OPENJFX-LICENSE.txt` und `LICENSES/OPENJFX-ADDITIONAL_LICENSE_INFO.txt`.
- Concentus 1.0.2: BSD-artige Lizenzbedingungen. Der vollständige Lizenztext liegt unter `LICENSES/CONCENTUS-LICENSE.txt`.
- Die Abhängigkeitslizenzen liegen im Repository unter `LICENSES` und werden im App-Image unter `app/licenses` mitgeliefert. JDK-Lizenzhinweise befinden sich unter `runtime/legal`.

## Tests und offene Punkte

Der Workflow auf Windows baut das App-Image und prüft, dass der Launcher nach dem Start weiterläuft. Es gibt keine automatisierte Testsuite für Netzwerkkommunikation.

Noch nicht ausgeführt und daher offen:

1. Start auf einem sauberen Windows-PC außerhalb der Build-Umgebung.
2. Zwei-PC-Test im selben LAN für Erkennung, Opus-Sprache, Chat und Bestätigungen.
3. Große Datei, Abbruch und Wiederaufnahme.
4. Offline-Nachrichten über Neustarts.
5. Firewallfreigabe in privaten Netzwerken.
6. Update-Austausch mit der tatsächlichen `jpackage`-Struktur.

Bis diese Punkte geprüft sind, ist dieser Stand keine getestete Vollversion.
