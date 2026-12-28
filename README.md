# LAN-Call

LAN-Call ist eine Windows-Desktopanwendung für Sprachkommunikation, Chat und Dateiübertragungen im lokalen Netzwerk. Die Anwendung ist für direkte Verbindungen zwischen LAN-Call-Geräten ausgelegt; ein zentrales Konto ist nicht vorgesehen.

## Aktueller Stand

Dieses Repository enthält eine JavaFX-Anwendung mit HTML/CSS-Oberfläche. Die Java-Bridge verbindet die Oberfläche mit LAN-Erkennung, Audio, Chat, Dateiübertragung und dem vorhandenen LAN-Update-Code.

Der Quellstand in diesem Repository ist maßgeblich. Funktionen, die nur in anderen Arbeitskopien vorhanden sind, gelten hier nicht als veröffentlicht. Vor einer Vollversion müssen Quellstand, Abhängigkeiten und Build-Skript zusammengeführt und aufeinander abgestimmt werden.

## Voraussetzungen

- Windows 10 oder neuer, 64-Bit
- JDK 25 mit `javac`, `jar` und `jpackage`
- PowerShell
- Internetverbindung für den ersten Build, damit JavaFX geladen werden kann

## Build unter Windows

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\build.ps1
```

Das Skript soll ein selbstständiges App-Image unter `dist\LAN-Call` erzeugen. Das App-Image ist kein signierter Installer. Vor der Weitergabe muss ein sauberer Build auf einem Windows-PC ohne Entwicklungsumgebung gestartet werden.

## Netzwerk

| Port | Zweck | Protokoll |
| --- | --- | --- |
| 49000 | LAN-Erkennung | UDP |
| 49001 | Sprache | UDP |
| 49002 | Chat | UDP |
| 49003 | Dateien | TCP |
| 49004 | Update-Austausch | TCP |

Erlaube LAN-Call in der Windows-Firewall für private Netzwerke. Die genaue Firewallfreigabe hängt von der jeweiligen Windows-Konfiguration ab.

## Projektstruktur

- `src/main/java/lancall` – Java-Anwendung und Netzwerkfunktionen
- `src/main/resources/lan_call_minimal_desktop_ui.html` – Oberfläche und Interaktionen
- `src/main/resources/style.css` – JavaFX-CSS
- `lib` – JavaFX- und weitere Build-Abhängigkeiten
- `build.ps1` – Windows-Kompilierung und App-Image-Erstellung

## Lokale Daten

Die Anwendung speichert gerätebezogene Einstellungen unter `%USERPROFILE%\.lancall`. Empfangene Dateien werden standardmäßig unter `%USERPROFILE%\Downloads\LAN-Call` abgelegt.

## Vor einer Vollversion

Der aktuelle Stand ist noch nicht als vollständig getestete Vollversion freigegeben. Vor einer öffentlichen Veröffentlichung sind mindestens diese Schritte erforderlich:

1. Prüfen, dass `build.ps1`, `module-info.java` und alle benötigten JAR-Dateien im Repository zusammenpassen.
2. App-Image und gegebenenfalls Installer auf einem sauberen Windows-System erstellen und starten.
3. Zwei PCs im selben LAN testen: Erkennung, Sprache, Chat, Firewall und Dateiübertragung.
4. Große und abgebrochene Dateiübertragungen sowie Offline-Nachrichten über Neustarts prüfen.
5. Abhängigkeiten und deren Lizenztexte dokumentieren und beilegen.
6. Versionsnummer, Änderungsnotizen und Prüfsumme festlegen.
7. Erst nach den Tests ein GitHub Release mit den passenden Windows-Dateien veröffentlichen.

Es gibt derzeit keine Release-Zusage für Signierung, automatischen Rollback oder getestete Update-Installation über eine vollständige `jpackage`-App-Struktur.
