# Tactile Industrial UI – Umbau und Teststand

Basis: main, 8723deed6e51a4167cf1bc6c9c3a45fe9fbb2d6d.

## Review und Umsetzung

- HTML war eine Mischung aus Demo und Live-Modus; Kontaktliste markierte bei jedem Update den ersten Kontakt, ohne Java-Auswahl zu synchronisieren. Jetzt explizite Auswahl, stabile Kontakt-ID, bewusst gewählter Broadcast; keine Testpersonen im Produktivmodus.
- Matte anthrazitfarbene Gehäuseflächen, eingelassene Anzeigen, erhabene Tasten mit Druckfeedback, monochrome Beschriftung, Signalorange #FF6200 als Zustandsfarbe. Keine externen Fonts oder Bilder. CSS und JavaScript sind aus HTML ausgelagert; der Build kopiert alle Ressourcen.
- Chat ist Startansicht. Sprachansicht zeigt nur die gewählte Verbindung. Audiosteuerung ist immer sichtbar; die Übertragung kann in jeder Ansicht beendet werden. Bedienung über Tastatur und kleine Fenster berücksichtigt.
- Auswahl bleibt unverändert bei LAN-Präsenzupdates. Während aktiver Sprachübertragung sind Kontaktwechsel gesperrt. Mikrofon-/Opus-Start wird vom Backend bestätigt, bei Fehler oder Offline-Kontakt endet die Anzeige. Das vorhandene UDP-Sprachprotokoll hat keine Rufannahme; deshalb zeigt die UI bewusst nur lokale Sprachübertragung, niemals eine bestätigte Gegenstellenverbindung. Aktivität basiert auf vorhandener Sprachdetektion, nicht auf fiktiven Pegeln.
- Mikrofon und Lautsprecher werden nach unterstütztem PCM-Format getrennt gelistet. Gerätewahl, Filter, PTT und Empfindlichkeit werden in Java Preferences bewahrt. PTT besitzt eine eigene Haltetaste und blockiert keine Texteingaben; beim Fokusverlust wird die Sendefreigabe zurückgesetzt. Der Kontaktlautstärkeregler liest die echte gespeicherte Lautstärke; Schieber und geriffelter Drehregler (vertikales Ziehen) ändern denselben Wert.
- Chat-Verläufe und aktuelle Entwürfe sind nach Kontakt-ID getrennt, Broadcast ist ein eigener Verlauf. Alte unzuordenbare Nachrichten bleiben im Nur-Lese-Archiv. TCP-Nachrichten werden vor Versand in die bestehende Outbox geschrieben und zeigen erst nach ACK „Zugestellt“. UDP-Broadcast hat keine Zustellgarantie. Keine Änderung des bestehenden TCP-/UDP-Drahtformats.
- Dateien: nur Online-Kontakte, nativer Dateidialog, echte Fortschrittsanzeige und Abbruch (Socket wird geschlossen). Empfangene Dateien sind in einem eigenen Bereich, da das vorhandene Dateiprotokoll keine eindeutige Absender-ID liefert. „Gesendet“ bezeichnet den abgeschlossenen lokalen Versand, nicht bestätigten Empfang. Wiederholung erfolgt durch erneute Auswahl derselben Datei; bestehende .part-Wiederaufnahme bleibt erhalten.
- Profilbild über nativen Dialog (2 MB; PNG/JPG/GIF), lokaler Verlauf und Profilbild bleiben lokal. Gerätename wird gespeichert. Update-Hinweis ist unabhängig von der Statuszeile, nur bei Online-Quelle sichtbar; ausdrücklicher Warn- und Bestätigungsdialog vor unsigniertem JAR-Update. Keine automatische Installation durch die UI.
- Java hält die Bridge stark referenziert; Datenübergabe über JSObject statt zusammengebautem Javascript. JavaScript-Callbackfehler werden protokolliert. Dateiübertragungen und Chat bleiben nebenläufig.

## Prüfungen

Lokal: `node --check src/main/resources/app.js`, `node --check tests/ui-smoke.cjs` und `git diff --check` erfolgreich.
Zusätzlich wurde NetworkEngine mit dem vorhandenen Java-21-Compiler über ToolProvider und temporären Concentus-API-Stubs kompiliert (kein echter Opus-Test).
Die lokale Umgebung besitzt weder javac-Kommando/JavaFX 25/Concentus noch einen startfähigen Chromium-/Playwright-WebKit-Browser; der Browser-Test konnte deshalb nicht ausgeführt werden. Keine erfolgreiche visuelle Abnahme behauptet. Der erste Windows-CI-Durchlauf (52327885301, Commit c5d324a) hat Build, JavaFX-Test und Start erfolgreich abgeschlossen; nach den letzten Verbesserungen wird die CI erneut ausgeführt.

- `tests/WebViewSmoke.java` prüft die tatsächliche JavaFX-WebView mit Java-Bridge-Testdouble: Kontaktwahl, Chat und ACK, bestätigter Übertragungszustand, Stummschaltung, Audio-Gerätelisten und Layout.
- Windows-Workflow startet diesen Test nach dem regulären Build und behält den App-Image-Starttest bei. Er stellt zusätzlich zwei UI-Test-Screenshots als Artefakt bereit.
- Optionaler Browser-Regressionscheck: `npm install --no-save playwright`, `npx playwright install chromium webkit`, `node tests/ui-smoke.cjs` (Screenshots im temporären Verzeichnis auf Linux). Das nutzt eine simulierte Bridge, keine echten Netzwerkpakete.

## Offene Abnahme (zwei Windows-Geräte)

1. Start bei 950 × 620 und Mindestgröße, HiDPI, native Dateiauswahl, Bedienung per Tastatur.
2. Erkennung, Kontaktwechsel, Offline-Status sowie Neustart; Broadcast und direkte TCP-Nachricht mit ACK und Outbox-Zustellung.
3. Opus-Übertragung in beide Richtungen, Ausfall/Wechsel des Audiogeräts, PTT, Lautstärke und Mikrofon-Stummschaltung.
4. Große Datei, Abbruch, erneute Auswahl, SHA-256-Prüfung beim Empfänger. Empfangsbestätigung ist bislang nicht Teil des Protokolls.
5. Update-App-Image: vorhandener JAR-Austausch bleibt unsigniert und kann das vollständige App-Image nicht ersetzen. Nur in vertrauenswürdigem LAN testen.
6. Weitere Altlasten: keine authentifizierte/verschlüsselte LAN-Verbindung; keine Anrufsignalisierung; keine belastbare Zustellbestätigung bei Broadcast oder Dateiempfang. Bestehende Windows-Autostart-Mechanik bleibt erhalten.

Nicht als Release freigeben, bevor die Windows- und LAN-Abnahme abgeschlossen ist.
