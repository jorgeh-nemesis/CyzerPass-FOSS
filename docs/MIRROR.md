# CyzerCorp mirror

Cyzer Pass has two repositories on GitHub:

| Repository | Role | Use it for |
| --- | --- | --- |
| [`jorgeh-nemesis/CyzerPass-FOSS`](https://github.com/jorgeh-nemesis/CyzerPass-FOSS) | **Canonical** — owned by the maintainer's personal account | Development, issues, pull requests, tags, releases |
| [`CyzerCorp/CyzerPass-FOSS`](https://github.com/CyzerCorp/CyzerPass-FOSS) | **Mirror** — owned by the Cyzer organization | Downloads and stars only (read-only copy) |

The mirror is a disposable copy. If it is deleted or gets out of sync, nothing
is lost: the canonical repository and its full history stay under the
maintainer's account, and the next workflow run recreates the mirror's content.

## How the sync works

Two workflows in this repository (`.github/workflows/`) do the job:

* **`mirror.yml`** pushes every branch and tag to the mirror with
  `git push --mirror` (force-update + prune). The same workflow mirrors GitHub
  Releases: title, notes, prerelease flag, "latest" flag, and every asset.
* **`mirror-guard.yml`** closes pull requests opened against the mirror and
  asks the author to open them here. GitHub has no switch to turn pull requests
  off, and a PR merged on the mirror would be overwritten by the next sync.
  Issues, wiki, discussions and projects are disabled on the mirror repo itself.

| Event | Git mirror | Releases |
| --- | --- | --- |
| Push to any branch or tag | yes | — |
| Release published or edited | yes | synced automatically |
| Daily schedule (04:23 UTC) | yes | — |
| Manual run (`workflow_dispatch`) | yes | one `tag` or all releases |

Not synced (by design): issues, pull requests, stars, forks, wiki, discussions,
and release deletions. A release deleted upstream stays on the mirror; delete
it there by hand if needed.

## One-time setup

1. **Create the mirror repository** as an empty public repo under `CyzerCorp`
   (no README, no license, no .gitignore):

   ```bash
   gh repo create CyzerCorp/CyzerPass-FOSS --public \
     --description "Cyzer Pass (FOSS) — download mirror. Development, issues and pull requests: github.com/jorgeh-nemesis/CyzerPass-FOSS"
   ```

2. **Turn the mirror into a read-only-looking download page.** Disable
   features and point the homepage at the site:

   ```bash
   gh repo edit CyzerCorp/CyzerPass-FOSS \
     --homepage "https://www.cyzer.com.br/" \
     --add-topic cyzer --add-topic password-manager --add-topic android \
     --enable-issues=false --enable-wiki=false --enable-projects=false \
     --enable-discussions=false
   ```

   Pull requests cannot be disabled through settings; `mirror-guard.yml`
   handles them once the first sync has run.

3. **Create the fine-grained token** (owned by the `CyzerCorp` organization,
   so it can be scoped to the mirror repositories; an org owner must create it):

   * GitHub → Settings → Developer settings → Personal access tokens →
     Fine-grained tokens → **Generate new token**
   * Resource owner: **CyzerCorp** (select the organization, not the personal
     account; with a personal resource owner the CyzerCorp repositories are not
     offered in the picker unless the org separately allows personal tokens)
   * Repository access: **Only select repositories** → the four CyzerCorp mirror
     repositories: `CyzerPass-FOSS`, `CyzerGen-FOSS`, `CyzerNotes-FOSS` and
     `CyzerCalendar-FOSS` (one shared token serves all four; each workflow only
     ever writes to its own mirror)
   * Permissions:
     * **Contents: Read and write** — push refs, create releases, upload assets
     * **Workflows: Read and write** — required whenever the push updates
       `.github/workflows/*`
     * Metadata: Read (always included)
   * Expiration: **No expiration** if GitHub offers it for your account; otherwise
     up to one year and put a reminder to rotate it.
   * No organization permissions are needed. If `CyzerCorp` is not offered as a
     resource owner, the account is not an org owner; ask an org owner to create
     the token (or to promote the maintainer).

   The token is deliberately scoped to the mirror repositories only, so a leaked
   `MIRROR_TOKEN` can write to the disposable copies but never to the canonical
   repositories.

4. **Store it as a secret** in the canonical repository:

   ```bash
   gh secret set MIRROR_TOKEN --repo jorgeh-nemesis/CyzerPass-FOSS
   ```

   Or: Settings → Secrets and variables → Actions → New repository secret.

5. **Commit and push** `.github/workflows/`, `docs/MIRROR.md`, `README.md` and
   `RELEASE.md`. The push triggers the first mirror run. If it fails, check the
   Actions log — the usual causes are a missing secret or a token without
   Contents/Workflows write.

6. **Backfill every existing release** (notes + APK + checksums):

   ```bash
   gh workflow run mirror.yml --repo jorgeh-nemesis/CyzerPass-FOSS \
     -f sync_all_releases=true
   ```

   Or: Actions → "Mirror to CyzerCorp" → Run workflow → check
   *Backfill every release*.

7. **Verify:**

   ```bash
   gh repo view CyzerCorp/CyzerPass-FOSS
   gh release list --repo CyzerCorp/CyzerPass-FOSS
   gh release view v1.2.0 --repo CyzerCorp/CyzerPass-FOSS
   ```

## Routine releases

Nothing extra is required beyond the normal procedure in `RELEASE.md`: push
the tag and publish the release on the canonical repository. Upload the APK
and `SHA256SUMS.txt` to the release **before** pressing *Publish release* (or
on the draft), so the publish event mirrors notes and assets in one go.

To re-sync after editing notes or replacing an asset afterwards:

```bash
gh workflow run mirror.yml --repo jorgeh-nemesis/CyzerPass-FOSS -f tag=v1.2.0
```

## Token rotation and recovery

* **Rotate:** create a new fine-grained token with the same scopes, update the
  `MIRROR_TOKEN` secret, then revoke the old token.
* **Expired or revoked token:** the workflow fails at the push step with a clear
  error; nothing is corrupted. Create a new token and update the secret.
* **Mirror deleted:** recreate it empty (step 1), then run the workflow with
  `sync_all_releases=true`.
* **Mirror out of sync:** run the workflow manually; `--mirror` makes the
  mirror match the canonical repository exactly.
* **Undo the mirror:** delete `MIRROR_TOKEN`, delete the two workflows and the
  `CyzerCorp/CyzerPass-FOSS` repository. The canonical repository is untouched.

## Safety notes

* `mirror.yml` never runs on `pull_request` / `pull_request_target`, so code
  from forks never gets access to `MIRROR_TOKEN`.
* No third-party actions are used: only `git`, `gh` and `jq`, all preinstalled
  on GitHub-hosted runners.
* `MIRROR_TOKEN` is only sent to `CyzerCorp/CyzerPass-FOSS`. The upstream fetch
  uses the short-lived read-only `GITHUB_TOKEN`.
* The workflow never writes to the canonical repository.

## Ownership

Transferring the repository is not required for the mirror to work. The
canonical repository, its history, its issues and the token all stay under the
maintainer's personal account; the organization hosts a copy that is safe to
delete at any time. Copyright and the MPL-2.0 license are unaffected either
way.
