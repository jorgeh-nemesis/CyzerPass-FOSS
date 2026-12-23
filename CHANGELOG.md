# Changelog

All notable changes to Cyzer Pass are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
