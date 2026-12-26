# LAN-Call

LAN voice call and chat desktop app with a compact JavaFX window and the supplied HTML/CSS interface.

## Build on Windows

Requirements: JDK 25+ with javac and jpackage, PowerShell, and a network connection for downloading JavaFX.

    Set-ExecutionPolicy -Scope Process Bypass
    .\build.ps1

The packaged application is created at dist\LAN-Call\LAN-Call.exe. The build script downloads the JavaFX Windows jars into lib\ and creates a self-contained app image.

The application uses LAN ports 49000 (discovery), 49001 (voice), 49002 (chat), 49003 (file transfer), and 49004 (update checks). Windows Firewall may ask for permission on first launch; allow private LAN networks.

This repository contains the current JavaFX rewrite. The UI is loaded from src/main/resources/lan_call_minimal_desktop_ui.html and style.css; the bridge connects that interface to the live LAN, audio, chat, file, and update code.
