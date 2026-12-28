# Releasing Cyzer Pass

This is the maintainer procedure for producing and publishing a signed Cyzer
Pass APK.

## Signing key

All Cyzer Suite apps are signed with the same release key:

- Keystore: `~/.android/cyzer-suite-signing/release.keystore`
- Alias: `cyberpass`
- Certificate SHA-256:
  `57:AD:4C:6E:22:75:2E:D4:99:CF:37:D5:AD:FF:8F:06:6F:90:08:68:AE:EE:FF:94:3B:A2:34:87:5F:B2:0A:5C`

The keystore and its passwords must never be committed. Keep an offline backup;
losing the key prevents future updates to every installed copy.

For local Gradle signing, `app/keystore.properties` and `app/release.keystore`
must exist. Both are gitignored. When they are absent, Gradle produces an
unsigned release APK.

## Procedure

1. Update `versionCode` and `versionName` in `app/build.gradle.kts`, plus the
   version line and download section in `README.md` and `CHANGELOG.md`.
2. Run the checks:

   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```

3. Build the signed release:

   ```bash
   ./gradlew clean :app:assembleRelease
   ```

4. The signed APK is at
   `app/build/outputs/apk/release/app-release.apk`.
5. Rename and checksum it:

   ```bash
   cp app/build/outputs/apk/release/app-release.apk \
      /tmp/opencode/CyzerPass-v1.0.4.apk
   cd /tmp/opencode
   sha256sum CyzerPass-v1.0.4.apk > SHA256SUMS.txt
   ```

6. Verify the signature and manifest:

   ```bash
   apksigner verify --verbose --print-certs CyzerPass-v1.0.4.apk
   aapt2 dump badging CyzerPass-v1.0.4.apk | head -3
   ```

   The certificate digest must match the fingerprint above, and the badging
   output must show the expected `versionCode` and `versionName`.

7. Commit the version and documentation changes, then tag and publish:

   ```bash
   git tag -a v1.0.4 -m "Cyzer Pass v1.0.4"
   git push origin main v1.0.4
   gh release create v1.0.4 \
     --repo jorgeh-nemesis/CyzerPass-FOSS \
     --title "Cyzer Pass v1.0.4" \
     --notes-file /tmp/opencode/CyzerPass-v1.0.4-notes.md \
     /tmp/opencode/CyzerPass-v1.0.4.apk /tmp/opencode/SHA256SUMS.txt
   ```

   Create the release as a draft, upload the assets, then publish it, so the
   publish event carries notes and assets together.

8. The push and the published release trigger the
   [Mirror to CyzerCorp](.github/workflows/mirror.yml) workflow, which copies
   the tag and the release (notes + assets) to the download mirror
   `CyzerCorp/CyzerPass-FOSS`. Wait for it to finish, then confirm:

   ```bash
   gh run list --repo jorgeh-nemesis/CyzerPass-FOSS --workflow mirror.yml --limit 3
   gh release view v1.0.4 --repo CyzerCorp/CyzerPass-FOSS
   ```

   If the release was edited or an asset was replaced after publishing, re-sync
   it with:

   ```bash
   gh workflow run mirror.yml --repo jorgeh-nemesis/CyzerPass-FOSS -f tag=v1.0.4
   ```

   Setup and token rotation live in [`docs/MIRROR.md`](docs/MIRROR.md).

9. Re-download the published asset (from the mirror) and repeat the signature
   and checksum verification.
