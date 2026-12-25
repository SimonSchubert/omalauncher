---
name: fork-release
description: Use when releasing OmaLauncher++ on GitHub, as a beta (pre-release) or a stable version, when asked to "make a release", "ship a beta", "promote the beta to stable" or "publish the APK", or before a version bump in app/build.gradle.kts.
argument-hint: "[version, e.g. 2.10.0-beta.1 or 2.10.0]"
---

# Release OmaLauncher++

OmaLauncher++ ships on its GitHub releases only: the `foss` build's APK,
built locally from `main`, signed with the same key as every release before.
The "Omalauncher on Play" part of docs/RELEASING.md is upstream's process and
doesn't apply here.

## 1. Pick the version

| Release | `versionName` | `versionCode` | GitHub |
|---|---|---|---|
| beta (an upstream merge, or anything users should try first) | `X.Y.0-beta.N` | previous + 1 | `--prerelease` |
| stable | `X.Y.0`, or `X.Y.Z` for fixes only | previous + 1 | full release |

Every release gets a new `versionCode`, betas too. These are OmaLauncher++'s
numbers and are unrelated to Omalauncher's. The app's updater only counts
releases that aren't pre-releases, so a beta reaches only those who install it
by hand. A stable release after betas is the same build with its version
changed.

## 2. Version and changelog

- `versionCode` and `versionName` in `app/build.gradle.kts`.
- `CHANGELOG.md`: a new `## <version> (versionCode N) – YYYY-MM-DD` above the
  last one. The most important changes since the last release
  (`git log --oneline v<last>..main`), written for users. For a merge, the
  points where the fork and upstream met come first, then a
  `### From Omalauncher <from> to <to>` section that sums up upstream's
  changelog. A stable release after betas says which betas it takes in.

## 3. Build and check

**CI first.** Release only from a commit whose CI passed on GitHub
(2.6.0-beta.2 exists only because beta.1 was built from a `main` whose CI
failed). The version bump changes only the version and the changelog, so the
commit before it is the one to check:

```sh
gh run list -R johannSo/omalauncher.pp --commit $(git rev-parse main) --json workflowName,status,conclusion
```

Every run must be `completed` with `success`. If one failed or isn't pushed
yet, fix that first, or ask the user.

```sh
./scripts/fetch-proot.sh       # the release needs the real proot; the other fetch scripts as AGENTS.md says
./gradlew :owl:test :app:testFossDebugUnitTest :app:lintFossDebug :app:assembleFossRelease
APK=app/build/outputs/apk/foss/release/app-foss-release.apk
```

**The signing key.** The release is signed with whatever `keystore.properties`
points at (gitignored). A different key than the last release's and no phone
can update, so compare the certificates every time:

```sh
S=$(mktemp -d)
gh release download v<last> -R johannSo/omalauncher.pp -p '*.apk' -D $S
APKSIGNER=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)apksigner
"$APKSIGNER" verify --print-certs $S/*.apk | grep SHA-256
"$APKSIGNER" verify --print-certs $APK | grep SHA-256      # must be the same digest
```

If they differ, stop and ask the user. Never sign with a debug keystore.

**New permissions** go in the release notes, so list them:

```sh
AAPT2=$(dirname "$APKSIGNER")/aapt2
diff <("$AAPT2" dump permissions $S/*.apk | sort) <("$AAPT2" dump permissions $APK | sort)
```

**Update in place.** On an emulator, or a device the user set up for this,
install the last release, then this one over it with `adb install -r`, and
open it with `scripts/dev.sh open` / `shot`. A debug build installed there
won't take a release-signed APK: don't uninstall someone's app to make room.

**Smoke test.** Some start crashes only show in a release build on an install
that's in use (Linux, a coding agent, settings changed, widgets), in some
languages. With such an install on that device, run
`scripts/release-smoke.sh <adb serial> $APK`. It installs the APK over it,
keeping the data, and cold-starts it many times in several languages, failing
on any crash or ANR.

**Linux.** The APK carries the proot built on this machine, so a stale or
missing `jniLibs` ships a broken Linux. On the updated install, open the
terminal and run `claude -p hi` (or have the user do it). It must answer
within seconds. A frozen terminal means proot is hanging on a pipe: check
that `patches/proot/0009-*` was applied (merge-upstream skill, step 5.1, has
a test for it).

## 4. Publish

Ask the user before this step: tags and releases are public.

```sh
V=<version>
git commit -m "Release OmaLauncher++ $V (versionCode N), <what's in it, for users>" -- app/build.gradle.kts CHANGELOG.md
cp $APK omalauncher.pp-v$V.apk && sha256sum omalauncher.pp-v$V.apk > SHA256SUMS
git tag v$V && git push origin main v$V
gh release create v$V -R johannSo/omalauncher.pp omalauncher.pp-v$V.apk SHA256SUMS \
  --title "OmaLauncher++ $V" --notes-file notes.md --verify-tag [--prerelease]
```

Push only `main` and the new tag, never `--tags`: upstream's tags use the same
names. `notes.md` follows the last release (`gh release view v<last> -R
johannSo/omalauncher.pp`): one line on what the release is, `## New`, `## Fixes
and speed`, and `## Install` (arm64, Android 10+, what it updates in place, and
every permission that's new since the last stable release). Delete the copied
APK and `SHA256SUMS` from the checkout afterwards.
