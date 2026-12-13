# XL Authenticator (Kotlin-Neubau)

Android-App, die den Einmalcode (TOTP) für dein Square-Enix-Konto erzeugt und ihn per Knopfdruck an
[XIVLauncher](https://github.com/goatcorp/FFXIVQuickLauncher) bzw.
[XIVLauncher.Core](https://github.com/goatcorp/XIVLauncher.Core) schickt. Native Neuentwicklung in
Kotlin mit Jetpack Compose und Material 3; die ursprüngliche Flutter-App von goaaats liegt in der Git-Historie.

Am Launcher wird nichts verändert: Die App nutzt das vorhandene Protokoll
`GET http://<host>:4646/ffxivlauncher/<6-stelliger Code>`.

## Funktionen

- Widget für den Startbildschirm: ein Tipp sendet den Code an alle Ziele, ohne die App zu öffnen.
- Optionale App-Sperre per Fingerabdruck oder Geräte-PIN.
- Uhrzeit-Prüfung gegen einen Zeitserver: Warnung und Ausgleich ab 5 s Abweichung.

- TOTP nach RFC 6238 (SHA1, 6 Stellen, 30 s), immer direkt aus der Systemzeit berechnet. Läuft der Code
  in weniger als 2 s ab, wartet die App auf den nächsten, damit kein abgelaufener Code beim Launcher ankommt.
- Secret per QR-Code (Google Code Scanner, keine Kamera-Berechtigung nötig) oder von Hand (Base32 oder
  `otpauth://`-Link).
- Secret mit AES-256-GCM verschlüsselt, Schlüssel im Android Keystore. Kein Backup, keine Gerätemigration.
- Beliebig viele Ziele (IPv4, IPv6, Hostname, Tailscale-/VPN-Adresse, optional eigener Port).
  Gesendet wird an alle gleichzeitig, mit ca. 3 s Timeout und einer ehrlichen Rückmeldung pro Ziel:
  zugestellt, Launcher wartet gerade nicht, keine Antwort, Hostname unbekannt …
- Verbindungstest pro Ziel, ohne einen Code zu senden.
- Automatisch senden beim Öffnen; optional danach schließen, aber nur wenn ein Launcher den Empfang bestätigt hat.
  Langes Drücken aufs App-Symbol → „Einstellungen“ öffnet die App ohne zu senden.
- Tippen auf den Code kopiert ihn (als sensibel markiert). Hell/Dunkel, Dynamic Color, Querformat.

## In XIVLauncher einrichten

1. In den Launcher-Einstellungen „Enable XL Authenticator app/OTP macro support“ aktivieren
   (XIVLauncher.Core: „Use XL Authenticator/macros“).
2. Windows fragt beim ersten Mal nach der Firewall: Zugriff im privaten Netzwerk erlauben.
3. Der Launcher lauscht nur, solange das OTP-Fenster offen ist. Dann in der App auf „Senden“ tippen.

### Später: cloud.deck / entfernte VM

Auf der VM XIVLauncher.Core nutzen und Handy und VM in ein privates VPN bringen (z. B. Tailscale).
In der App als Ziel die VPN-Adresse (`100.x.y.z`) oder den MagicDNS-Namen eintragen. Port 4646 bitte nicht
öffentlich ins Internet freigeben: Das Protokoll ist unverschlüsselt und ohne Anmeldung.

## Umstieg von der alten App

Die neue App hat eine eigene App-ID (`de.yodoki.xlauthenticator`) und kann neben der alten installiert sein.
Sie kann die Daten der alten App nicht lesen. Secret in der alten App sichern (Einstellungen → „Registered“
kopiert es) und in der neuen App unter „Oder von Hand“ einfügen.

## Bauen

Voraussetzungen: JDK 17+, Android SDK (compileSdk 37.2).

```
./gradlew testDebugUnitTest assembleDebug
```

Die GitHub Action `.github/workflows/android.yml` baut bei jedem Push Debug- und Release-APK und lädt sie als
Artefakt `xl-authenticator-apk` hoch. Für eine signierte Release-APK (damit Updates sich drüber installieren
lassen) diese Repository-Secrets anlegen:

| Secret | Inhalt |
|---|---|
| `XLA_KEYSTORE_BASE64` | Keystore-Datei, Base64-kodiert (`base64 -w0 release.jks`) |
| `XLA_KEYSTORE_PASSWORD` | Passwort des Keystores |
| `XLA_KEY_ALIAS` | Alias des Schlüssels |
| `XLA_KEY_PASSWORD` | Passwort des Schlüssels |

Ohne diese Secrets wird keine Release-APK gebaut, denn Android installiert keine unsignierten APKs
("App wurde nicht installiert"). Installiere dann die Debug-APK (`app-debug.apk`, App-ID mit Suffix `.debug`).
Sie wird mit dem festen Schlüssel `keystore/debug.keystore` aus dem Repo signiert, damit sich neue Builds über
alte installieren lassen. Dieser Schlüssel ist öffentlich und schützt nichts; er sorgt nur für gleichbleibende
Signaturen.

## Stack

Gradle 9.9 · Android Gradle Plugin 9.5 (eingebautes Kotlin) · Kotlin 2.4 · Java 17 ·
compileSdk 37.2 · targetSdk 36 · minSdk 26 · Compose BOM 2026.12 · Material 3.

## Lizenz

GPL-3.0, wie das ursprüngliche Projekt (siehe `LICENSE.md`).
