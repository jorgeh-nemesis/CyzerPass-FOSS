# Changelog

All notable changes to Cyzer Pass are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.3.1] - 2027-01-02

### Reverted

- Restored the flat vault entry cards and category chips from v1.2.0, reverting the frosted
  panels and ambient bloom changes introduced in v1.3.0. Debug builds keep the `.debug`
  application ID suffix and `-debug` version suffix from v1.3.0 for side-by-side installation.

## [1.3.0] - 2027-01-01

### Changed

- Vault entry cards and category chips now use quiet frosted panels over the ambient
  signal-green blooms (translucent obsidian fill, soft top sheen and hairline edge) instead of
  opaque flat surfaces. Android 11 and older keep the flat fallback.

## [1.2.0] - 2026-12-26

### Fixed

- Passphrase strength now matches Cyzer Gen: a passphrase is estimated at 11 bits per word
  (Cyzer Gen's 2,053-word list) and other passwords use length × log2(pool), with the same
  40/60/80-bit thresholds. A 3-word passphrase now reads Weak in both apps instead of Good in
  Cyzer Pass.

### Added

- **Cyzer Gen integration (Phase 4):** the login editor has a Generate password action that asks
  the installed Cyzer Gen for a password through the versioned
  `com.cyzer.cyzergen.action.GENERATE_PASSWORD` contract. Cyzer Pass verifies Cyzer Gen's package
  and suite signing certificate, and accepts the password only from the activity result (never
  through the clipboard or logs). If the official Cyzer Gen is not installed, a dialog says so and
  offers a fixed-policy 20-character `SecureRandom` fallback generated inside Cyzer Pass.
- **Auto-lock controls and Lock now (Phase 3):** configurable idle timeout (15 s, 30 s, 1 m, 5 m,
  15 m default, or never), a lock-on-screen-off toggle (default on) and a top-bar Lock now button.
- **Search, sort and last-used metadata (Phase 3):** notes and identity fields are searchable;
  Manual, A–Z, Recently used and Recently edited sort modes are remembered across launches; entries
  gain `lastUsedAt`/`updatedAt` (vault schema 6) updated by copies, TOTP copies and autofill. CSV
  export still omits this metadata.
- **Backup health and auto-backup (Phase 3):** last-backup status, an optional 7-day reminder
  banner, and an optional daily encrypted auto-backup to a user-picked SAF folder scheduled with
  the platform `JobScheduler` (charging and battery-not-low constraints, no new permissions).
- **Restore preview (Phase 3):** restore parses and decrypts the backup first, then previews the
  entry count, categories, backup timestamp and merge count before the user chooses Merge new
  entries or Replace vault. Backup format v3 adds a creation timestamp; v1 and v2 stay readable.
- Long-pressing an entry card toggles manual reorder mode, which is now the only way to enter it.
- Unit tests for search/sort/merge, schema 6, backup v1/v2/v3, the Cyzer Gen contract and the
  built-in fallback generator and the shared strength model (107 host-side tests in total).

## [1.1.0] - 2026-12-23

### Added

- **Website or app ID** per login. Autofill now offers an entry only on that exact domain (or a
  real subdomain) or in that exact app, and entries saved through autofill record it. Vault schema 3;
  existing entries whose title is a domain were migrated, and the others no longer autofill until a
  website is added.
- Recovery from the previous copy: if the main vault file cannot be read, the app loads the `.bak`.
- Bundled Inter and JetBrains Mono typography (SIL OFL 1.1) per Cyzer identity v3.0.
- Unit tests for the autofill matcher, lockout policy, vault recovery and clipboard clear decision
  (47 host-side tests in total).

### Changed

- The clipboard timer now runs in an app-wide scope, so copied credentials are still cleared after the
  vault locks, and it keeps only a hash of the copied text. When Android hides the clipboard from the
  background app, it is cleared without checking its contents.
- The failed-attempt backoff is measured on the monotonic clock within a boot, so changing the device
  clock no longer shortens the wait.
- The README no longer calls the Keystore master key "hardware-bound", names Cyzer Gen correctly, and
  lists the platform 37 requirement.

### Removed

- The legacy comma-separated byte decoding in secure preferences (marked "remove after v1.1").
- F-Droid metadata and the stale v1.0 APK that was tracked in the repository.

### Fixed

- Autofill no longer matches on title substrings, which let short or look-alike titles match unrelated
  sites.

## [1.0.4] - 2026-12-15

### Changed

- Refreshed the launcher icon with the **Cyzer Suite Icons** dark variant:
  `#161917` background, `#16C172` accent and `#0E8A52` header.
- Regenerated the adaptive foreground, legacy square/round icons, the
  512x512 store icon.

### Added

- Dark and transparent source SVGs under `assets/cyzer-suite-icons/`.
- Signed release APK published with `SHA256SUMS.txt`.

## [1.0.3] - 2026-08-13

- Previous FOSS release. See the GitHub release notes for details.
