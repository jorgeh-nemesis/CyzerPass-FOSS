# Cyzer Pass FOSS

An offline-first Android password manager built with Kotlin and Jetpack Compose.

Cyzer Pass stores credentials in a local encrypted vault. The app operates completely isolated from the network—no cloud syncing, no remote backup, and zero telemetry.

Current version: **1.3.1** (versionCode 8) · Android 7.0+ (`minSdk 24`) · `targetSdk 36`.

## Screenshots

| Vault list and master-password unlock | Settings: encrypted backup, biometric unlock, and language |
| --- | --- |
| ![Cyzer Pass vault list and master-password unlock screen](assets/screenshots/cyzer-pass-vault-unlock.png) | ![Cyzer Pass settings screen with backup, biometric unlock, and language options](assets/screenshots/cyzer-pass-settings.png) |

## Key Security Properties

* **No network access:** `android.permission.INTERNET` is never declared.
  Cyzer Pass declares no permissions of its own; the merged manifest only
  adds `USE_BIOMETRIC` / `USE_FINGERPRINT` from androidx.biometric and an
  app-scoped `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. There is no network
  permission in the manifest.
* **Encryption:** The vault payload is JSON encrypted with AES-256-GCM
  (128-bit authentication tag, fresh 12-byte IV per operation).
* **Key derivation:** PBKDF2-HMAC-SHA256 with a 16-byte `SecureRandom` salt.
  New vaults use 600,000 iterations. A single derivation produces 64 bytes:
  the first 32 are the AES key and the last 32 are an unlock verifier that is
  *not* the encryption key. Legacy vaults created before this split are
  migrated on the next successful unlock without re-encrypting the payload.
* **Key lifetime:** The derived AES key lives only in process memory while the
  vault is unlocked. It is cleared when the app goes to the background, after
  the configured idle timeout (15 minutes by default), or when the user locks.
  External document pickers (backup/restore) and the Cyzer Gen hand-off get a
  bounded 5-minute grace period so the vault does not lock mid-flow. The master password is never written to disk; it
  exists in Compose text state while being typed and in a wiped `CharArray`
  during derivation.
* **Key storage at rest:** Salt, iteration count, KDF version, the unlock
  verifier, the failed-attempt counter, the lockout deadline, the biometric
  flag, and the wrapped vault key live in `EncryptedSharedPreferences`,
  under an Android Keystore master key (AES256-SIV keys, AES256-GCM values;
  hardware-backed on devices that support it).
* **Biometrics:** Optional biometric unlock wraps the vault key with an
  Android Keystore key that requires user authentication and is invalidated
  when biometrics change. Toggling biometrics off, changing the master
  password, or restoring a backup deletes the Keystore key and the wrapped
  vault key.
* **Brute-force resistance:** Five free master-password attempts, then
  persisted exponential backoff (30 seconds, doubling, capped at 30 minutes).
  The counter is shared between the lock screen and the autofill unlock screen
  and survives process death. Within one boot the wait is measured on the
  monotonic clock, so moving the device clock forward does not shorten it.
* **Hardening:** `FLAG_SECURE` blocks screenshots and task-switcher previews on
  release builds (debug builds keep the opt-out for development captures).
  Clipboard entries are flagged sensitive on Android 13+ and a timer clears
  the clipboard 45 seconds after copying; it keeps running when the vault
  locks and holds only a hash of the copied text. Android 10+ hides the
  clipboard from apps in the background, so in that case the app clears it
  without checking what it holds; it only skips the clear when it can read the
  clipboard and finds something else. Release builds are minified and
  resource-shrunk with R8.
* **Password generation hand-off:** the Generate action in the login editor
  asks Cyzer Gen (`com.cyzer.cyzergen`, verified by package name and the Cyzer
  suite signing certificate) for a password through the versioned
  `com.cyzer.cyzergen.action.GENERATE_PASSWORD` contract. The generated secret
  comes back only as an activity result — never through the clipboard or logs.
  Cyzer Gen is expected to enforce its own PIN/fingerprint lock first. When the
  official Cyzer Gen is not installed, a dialog explains that and offers a
  fixed-policy 20-character fallback generated locally with `SecureRandom`
  (at least one lowercase, uppercase, digit and symbol; no ambiguous `i l 1 L o 0 O`).
* **Backup exclusion:** Android auto-backup is disabled (`allowBackup=false`).
  The data-extraction rules also exclude the vault and secure preferences from
  device-to-device transfer. The only backups are explicit, user-created
  encrypted archives.
* **Crash-safe writes:** The vault is written to a temporary file, flushed and
  `fsync`ed, the previous copy is kept as a `.bak`, and the temp file is
  renamed into place. If the main vault file cannot be read, the app loads the
  previous copy (`.bak`) instead. That copy is one save behind, and a `.bak`
  written before a master-password change cannot be read with the new key.

## Backups

Manual backups are created from Settings. A v3 backup is a self-contained
archive containing the KDF salt, iteration count, scheme version, creation
timestamp, non-secret verifier, and the encrypted vault payload, followed by a
SHA-256 integrity trailer. Restoring requires the master password used when
the backup was created and shows a preview (entry count, categories, backup
timestamp) before the user chooses to merge new entries or replace the vault.
The archive is not signed or keyed; the trailer detects truncation/corruption,
and the payload itself is GCM-authenticated.

* Older v2 backups (no timestamp) and v1 backups remain readable; v1 archives
  embed the key and are migrated on unlock.
* Legacy v1 vaults refuse to create a backup until they have been migrated by
  a successful password unlock, because the v1 header would contain the raw
  AES key.
* Backup payloads are capped at 64 MB, and restore refuses files larger than
  80 MB before reading them.
* Restore validates the checksum and header before touching persisted state,
  rolls back on a failed write, silences biometric unlock (the wrapped key no
  longer matches), and forces re-authentication.

## QR codes

Showing an entry's QR code is a plaintext, local visual transfer: the code
contains the password itself. There is no encryption, no PIN, and no network
involvement. Anyone who can see the screen and scan the code can read the
password. The dialog states this explicitly.

## Features

* System-wide autofill through Android's AutofillService. Each login has a
  *Website or app ID* (a domain such as `example.com`, or a package id such as
  `com.example.app`); autofill offers it only on that exact domain or one of its
  real subdomains, or in that exact app. Titles and app labels are never used,
  and entries without a website are never offered. Entries saved through
  autofill record the website automatically, and existing entries whose title is
  a domain (for example `github.com`) were migrated to use it.
* Logins and payment cards, plus free-form custom tags (renameable and
  deletable) that appear as data-driven filter chips.
* Cardholder, card number (masked in the list), expiry, and CVV, with per-field
  copy actions.
* Favorites, search, drag reordering by stable entry id, and undo after delete.
* An empty-state that distinguishes an empty vault (add your first entry) from
  a filter/search with no matches (one-tap *Clear filters*).
* A lightweight offline password-strength hint plus an 8-character minimum on
  new master passwords.
* **Generate password** from the login editor: hands off to Cyzer Gen when the
  official app is installed (returning the generated password directly to the
  field), or explains that Cyzer Gen is missing and offers a small built-in
  fallback generator.
* Change the master password and toggle biometric unlock from Settings.
* English and Brazilian Portuguese interface, switchable at runtime.
* App lock on backgrounding, with a configurable idle timeout (15 seconds to
  15 minutes, or never), an optional lock-on-screen-off toggle and a visible
  **Lock now** action.
* Cyzer identity v3.0 typography: Inter for the interface and JetBrains Mono for
  the wordmark and credential fields, both bundled (SIL OFL 1.1; licenses in
  `assets/fonts/`).

## Project structure

```
app/src/main/java/com/cyzer/cyzerpass/
  MainActivity.kt          Compose entry point, lock/unlock transition
  MainViewModel.kt         Vault state, search/filter, persistence
  LockScreen.kt            Master-password and biometric unlock
  PasswordApp.kt           Main list, filters, dialogs, empty states
  EntryCard.kt             Entry rows and copy/overflow actions
  EntryDialog.kt           Add/edit sheet, including the Generate password action
  PasswordGeneratorClient.kt  Cyzer Gen hand-off contract and signature check
  FallbackPasswordGenerator.kt  Small built-in fallback when Cyzer Gen is absent
  SettingsBottomSheet.kt   Backup/restore, password change, biometrics, language
  CryptoManager.kt         PBKDF2 key derivation, AES-GCM
  PasswordRepository.kt    Encrypted vault load/save
  BackupManager.kt         Self-contained backup archive
  SecurePrefs.kt           EncryptedSharedPreferences wrapper
  AppLockManager.kt        Background/idle lock triggers
  LockoutManager.kt        Persisted exponential backoff
  CyzerPassAutofillService.kt  Android AutofillService implementation
  AutofillMatcher.kt       Website / package matching for autofill
  ClipboardGuard.kt        Sensitive copy with an app-scoped 45 s clear
  LockoutPolicy.kt         Backoff rules (monotonic clock, injectable for tests)
  VaultRecovery.kt         Vault decode with fallback to the previous copy
  Fonts.kt                 Bundled Inter and JetBrains Mono families
```

## Requirements

* JDK 17
* Android SDK with `compileSdk 37` and platform 37 installed
* The bundled Gradle wrapper

## Building

```bash
git clone https://github.com/jorgeh-nemesis/CyzerPass-FOSS.git
cd CyzerPass-FOSS
./gradlew assembleDebug      # debug build
./gradlew assembleRelease    # release build (minified, R8)
```

Release builds are signed with the Cyzer suite key when `keystore.properties`
and `release.keystore` are present in `app/`; otherwise Gradle produces an
unsigned APK. See [`RELEASE.md`](RELEASE.md) for the maintainer procedure.

## Testing

```bash
./gradlew test
```

The 107 host-side tests cover the crypto layer (key/verifier separation, PBKDF2
legacy compatibility, AES-GCM round-trip and tamper detection), vault schema
migration (legacy categories to tags, whitespace normalization, tag limits,
missing-field defaults, usage timestamps, website inference, password-strength
thresholds), the autofill matcher (look-alike domains, titles ignored, package
ids), TOTP parsing, password history, vector generation, search/sort and merge
logic, backup format v1/v2/v3 parsing, decryption and tamper detection, CSV
round-trips, the lockout policy (backoff, restart persistence, clock changes),
vault recovery from the previous copy, the clipboard clear decision, and the
Cyzer Gen contract, built-in fallback generator and shared strength model.

## Icons

The **Cyzer Suite Icons** source SVGs for this app live in
[`assets/cyzer-suite-icons/`](assets/cyzer-suite-icons/):

* `cyzer-pass-dark.svg` — dark variant used by the launcher icons
* `cyzer-pass-transparent.svg` — transparent-background variant

## Download

The latest signed APK is published on GitHub Releases in the Cyzer
organization:

* [CyzerCorp/CyzerPass-FOSS · latest release](https://github.com/CyzerCorp/CyzerPass-FOSS/releases/latest)
* Asset: `CyzerPass-v1.3.1.apk`

[`CyzerCorp/CyzerPass-FOSS`](https://github.com/CyzerCorp/CyzerPass-FOSS) is a
read-only download mirror of
[`jorgeh-nemesis/CyzerPass-FOSS`](https://github.com/jorgeh-nemesis/CyzerPass-FOSS).
Branches, tags and releases are synced automatically by
[`mirror.yml`](.github/workflows/mirror.yml); issues and pull requests are
handled in the canonical repository. See [`docs/MIRROR.md`](docs/MIRROR.md).

Cyzer Pass requires Android 7.0 or newer (`minSdk 24`). If you previously
installed a debug build, uninstall it before installing the release APK;
debug and release builds use different signing keys.

## Verifying the APK

Each release includes `SHA256SUMS.txt` and is signed with the Cyzer suite
release key. Its certificate fingerprint is:

`57:AD:4C:6E:22:75:2E:D4:99:CF:37:D5:AD:FF:8F:06:6F:90:08:68:AE:EE:FF:94:3B:A2:34:87:5F:B2:0A:5C`

Verify a download:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs CyzerPass-v1.3.1.apk
```

The certificate digest printed by `apksigner` must match the fingerprint above.

## Maintainer

Developed and maintained by **Cyzer**.

* Website: [cyzer.com.br](https://cyzer.com.br)
* Source / Issues / Pull requests: [jorgeh-nemesis/CyzerPass-FOSS](https://github.com/jorgeh-nemesis/CyzerPass-FOSS)
* Downloads: [CyzerCorp/CyzerPass-FOSS](https://github.com/CyzerCorp/CyzerPass-FOSS) (read-only mirror)
* Mirror runbook: [`docs/MIRROR.md`](docs/MIRROR.md)

## License

Mozilla Public License 2.0 (MPL-2.0), see `LICENSE` for details.
