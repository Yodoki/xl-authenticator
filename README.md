# XL Authenticator (Kotlin rewrite)

Android app that generates the one-time code (TOTP) for your Square Enix account and sends it to
[XIVLauncher](https://github.com/goatcorp/FFXIVQuickLauncher) or
[XIVLauncher.Core](https://github.com/goatcorp/XIVLauncher.Core) with one tap. A native rewrite in
Kotlin with Jetpack Compose and Material 3; goaaats' original Flutter app is in the Git history.

Nothing is changed in the launcher: the app uses the existing protocol
`GET http://<host>:4646/ffxivlauncher/<6-digit code>`.

The app is available in English, German and Spanish and follows the system language. On Android 13+
you can also pick its language per app in the system settings.

## Download

Get `xl-authenticator-<version>.apk` from the [latest release](../../releases/latest)
(package `de.yodoki.xlauthenticator`). Newer releases install over older ones.

Debug builds (`de.yodoki.xlauthenticator.debug`) are only available as CI artifacts, for testing. They
are debuggable and signed with the public repo key, so do not keep a real secret in them.

## Features

- Home-screen widget: one tap sends the code to all targets without opening the app.
- Optional app lock with fingerprint or device PIN.
- Clock check against a time server: warns about and compensates deviations of 5 s or more.
- TOTP per RFC 6238 (SHA1, 6 digits, 30 s), always derived directly from the system clock. If the code
  expires within 2 s, the app waits for the next one so no stale code reaches the launcher.
- Set up by QR code (Google code scanner, no camera permission needed) or by hand (Base32 or an
  `otpauth://` link).
- The secret is encrypted with AES-256-GCM, with the key in the Android Keystore. It is excluded from
  Android's cloud backup and device transfer; move it yourself with the transfer QR code or a backup
  file (see below).
- Any number of targets (IPv4, IPv6, host name, Tailscale/VPN address, optional custom port), sorted
  as you like. The code goes to all of them at once, with a ~3 s timeout and an honest result per
  target: delivered, launcher not waiting, no answer, unknown host, …
- Connection test per target that does not send a code.
- Send automatically on open; optionally close afterwards, but only once a launcher confirmed receipt.
  Long-press the app icon → "Settings" to open the app without sending.
- Tap the code to copy it (marked as sensitive). Light/dark theme, dynamic color, landscape layout.

## Setting up XIVLauncher

1. In the launcher settings, enable "Enable XL Authenticator app/OTP macro support"
   (XIVLauncher.Core: "Use XL Authenticator/macros").
2. Windows asks about the firewall the first time: allow access on private networks.
3. The launcher only listens while the OTP window is open. Tap "Send" in the app then.

### Later: cloud.deck / remote VM

Use XIVLauncher.Core on the VM and put phone and VM into a private VPN (e.g. Tailscale). Add the VPN
address (`100.x.y.z`) or the MagicDNS name as a target. Please do not expose port 4646 to the
internet: the protocol is unencrypted and unauthenticated.

## Moving to a new phone

Both ways carry the account, all target PCs and the behavior switches. The app lock is not carried
over; turn it on again on the new phone.

- **Transfer QR code (offline):** on the old phone open Settings → "Move to new phone" and confirm
  with fingerprint or PIN. On the new phone open the app and tap "Scan code from old phone" on the
  first screen. The QR code contains the secret in plain form (like the otpauth code Square Enix
  shows), so it is shown in a secure window that is kept out of screenshots, and should only be
  scanned by your own phone.
- **Backup file:** Settings → "Create backup file" asks for a password (at least 8 characters) and
  saves a file wherever you choose (Downloads, Google Drive, …). On the new phone tap "Import backup
  file" on the first screen, or later in Settings. Importing replaces the account and targets.

The backup file is JSON. The payload is encrypted with AES-256-GCM; the key is derived from the
password with PBKDF2-HMAC-SHA256 (600,000 iterations, random 16-byte salt). Format, KDF, iteration
count and salt are authenticated as associated data. Without the password the file cannot be
restored, and there is no way to recover a forgotten password.

## Switching from the old app

The new app has its own application ID and can be installed next to the old one. It cannot read the old
app's data. Back up the secret in the old app (Settings → "Registered" copies it) and paste it into the
new app under "Or by hand".

## Building

Requirements: JDK 17+, Android SDK (compileSdk 37.2).

```
./gradlew testDebugUnitTest assembleDebug
```

The GitHub Action `.github/workflows/android.yml` runs tests and lint and builds the debug and release
APKs on every push (artifact `xl-authenticator-apk`). When a GitHub release is published, it attaches
both APKs to that release.

### Signing

Without further setup, both builds are signed with the key in `keystore/debug.keystore`. That key is
public on purpose: it protects nothing, it only keeps the signature stable so new builds install over
old ones. To sign release builds with a private key instead, add these repository secrets:

| Secret | Content |
|---|---|
| `XLA_KEYSTORE_BASE64` | The keystore file, Base64-encoded (`base64 -w0 release.jks`) |
| `XLA_KEYSTORE_PASSWORD` | Keystore password |
| `XLA_KEY_ALIAS` | Key alias |
| `XLA_KEY_PASSWORD` | Key password |

Switching keys means uninstalling the app once (and setting up the secret again).

Published GitHub releases are always signed with the private key: the workflow refuses to attach APKs
to a release when the secrets are missing. Debug APKs always use the public repo key and are not attached
to releases.

## Stack

Gradle 9.9 · Android Gradle Plugin 9.5 (built-in Kotlin) · Kotlin 2.4 · Java 17 ·
compileSdk 37.2 · targetSdk 36 · minSdk 26 · Compose BOM 2026.12 · Material 3.

## License

GPL-3.0, like the original project (see `LICENSE.md`).
