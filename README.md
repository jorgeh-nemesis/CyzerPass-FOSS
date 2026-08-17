# CyberPass FOSS

An offline-first Android password manager built with Kotlin and Jetpack Compose. 

CyberPass stores credentials in a local encrypted vault. The app operates completely isolated from the network—no cloud syncing, no remote backup, and zero telemetry.

## Key Security Properties

* **No network access:** `android.permission.INTERNET` is never declared.
  The manifest requests no permissions at all; the merged manifest picks up
  only `USE_BIOMETRIC` from androidx.biometric.
* **Encryption:** Vault payload encrypted with AES-256-GCM — 128-bit
  authentication tag, fresh 12-byte IV per operation.
* **Key derivation:** PBKDF2-HMAC-SHA256 with a 16-byte `SecureRandom` salt,
  at 600,000 iterations. Vaults created under earlier versions retain their
  original iteration count so upgrades never lock anyone out.
* **Key lifetime:** The derived key lives only in process memory while the
  vault is unlocked and is released on lock or process suspension. The master
  password is never written to disk and is held as a `CharArray`, not a
  `String`.
* **Key storage at rest:** Salt, iteration count, and unlock verifier live in
  `EncryptedSharedPreferences`, wrapped by a hardware-bound Android Keystore
  master key (AES256-SIV keys, AES256-GCM values).
* **Biometrics:** Optional biometric unlock through Android Keystore.
* **Hardening:** `FLAG_SECURE` blocks screenshots and task-switcher previews.
  Clipboard clears 45 seconds after a copy, flagged sensitive on Android 13+.
* **Backup exclusion:** The encrypted vault and secure preferences are
  excluded from Android cloud backup.
  
## Features

* System-wide autofill through Android's AutofillService, with local domain
  matching for apps and browsers.
* Encrypted local JSON export/import for manual backups.
* QR code display for transferring an entry to another device by sight, with
  no intermediary and no camera permission.
* Entries for logins, payment cards, and notes, with favorites and an
  optional monospace display for credentials.
* English and Brazilian Portuguese interface.

## Maintainer

Developed and maintained by **Cyber Castle**.

* Website: [cybercastle.dev](https://cybercastle.dev)
* Source / Issues: [GitHub Repository](https://github.com/jorgeh-nemesis/CyberPass_Core_App)

## License

Mozilla Public License 2.0 (MPL-2.0), see `LICENSE` for details.

## Building

```bash
git clone [https://github.com/jorgeh-nemesis/CyberPass-FOSS.git](https://github.com/jorgeh-nemesis/CyberPass-FOSS.git)
cd CyberPass-FOSS
./gradlew assembleRelease
