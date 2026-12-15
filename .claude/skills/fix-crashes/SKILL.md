---
name: fix-crashes
description: Check the Play build's crashes and ANRs in Android vitals, pick the most important one that isn't fixed yet, reproduce it, fix it with a test, verify it, and push the fix as a pull request. Use when asked to check crashes, Play vitals, Play Console or Crashlytics (the app has no Crashlytics: vitals is where its crashes are), or to fix a crash users hit.
argument-hint: "[issue id or Play Console crash URL, default: the top open one]"
---

# Fix a crash from Play vitals

One run fixes one crash cluster ("issue") and ends with a pull request for the
fix, once it is verified. Read AGENTS.md first: its rules apply to the fix.

## 1. Fetch

```sh
scripts/play-crashes.sh todo 30            # only the issues that are new or back, most reports first
scripts/play-crashes.sh issues 30          # every issue, each with its triage, status and note
scripts/play-crashes.sh reports <id> 5     # the newest reports: device, API, versionCode, git revision, trace
```

`docs/crashes.tsv` records every issue already looked at, one tab-separated
row each: `id`, `status`, `version`, `note`. An issue is `new` without a row,
and `back` when it has reports from a version newer than its row covers (for
`fixed-in`, from that version on). Statuses:

- `fixed-in`: the fix ships in `version` (the versionCode of that release);
- `pr`: a pull request is open, named in the note; `version` is the newest
  versionCode it was checked against;
- `not-app`: no change in the app can avoid it (driver, system, no cause);
- `watching`: maybe fixable, not worth it yet; the note says why;
- `declined`: its pull request was turned down;
- `unreviewed`: seen only in old versions and never looked into.

Keep it up to date in every run, including runs that only check:

- each issue you look at gets a row, or its row updated, with the newest
  versionCode you checked and a short note of what you found (no Play Console
  URLs: the repository is public);
- when a `pr` row's pull request is merged, it becomes `fixed-in` with the
  versionCode of the first release that contains it
  (`git tag --contains <merge commit>`, then that tag's versionCode);
- commit the file on its own, or with the fix.

If `$ARGUMENTS` names an issue (an id, or a Play Console URL ending in
`/crashes/<id>/details`), work on that one and skip to step 3.

When the script fails: a missing `fastlane/play-store-key.json` or a
`PERMISSION_DENIED` is for the user to fix (the key lives only in the main
checkout; the service account needs "View app information" in Play Console, and
the Play Developer Reporting API must be enabled in its Cloud project). Stop
and tell them.

## 2. Pick one

Map a versionCode to a release with `git log --oneline --grep "versionCode <N>)"`.
The newest release is the top `Release` commit.

Look at the `new` and `back` issues only. Skip one when:

- a branch or pull request for it exists, open or closed (a closed one was
  turned down: report it, don't redo it). Run `git fetch origin` first, then
  `git branch -a --list '*crash/<first 8 of id>*'` and
  `gh pr list --state all --search 'head:crash/<first 8 of id>'`;
- its `lastVersionCode` is older than the newest release with reports, and the
  code in its trace is gone or already guarded at `HEAD` (check, don't assume);
- the trace has no frame from `dev.omalauncher` or from code the app calls
  directly, and no change in the app can avoid it (a driver hang in
  `libGLES_mali.so`, a `nativePollOnce` ANR without a cause). Report these.

Of the rest, take the one with the most `users` in the newest two releases.
Crashes beat ANRs at equal users. Say which one you took, and why, before you start.

## 3. Read the trace at the right source

Each report names the `revision` it was built from. Read the crashing code
there (`git show <revision>:<path>`), then at `HEAD`.

Frames like `p12.n (r8-map-id-<hash>:7)` are obfuscated (an upload without its
mapping). Retrace them with the Play build's mapping from that release:

```sh
d=$(mktemp -d)
gh release download v<versionName> -p 'mapping-play-*' -D "$d"
head -c 300 "$d"/mapping-play-*.txt | grep pg_map_id   # must equal the trace's r8-map-id
scripts/play-crashes.sh reports <id> 1 | tail -n +2 > "$d/trace.txt"
retrace "$d"/mapping-play-*.txt "$d/trace.txt"
```

If the map id doesn't match, the mapping is wrong: build `:app:bundlePlayRelease`
at that revision in a worktree and use
`app/build/outputs/mapping/playRelease/mapping.txt`. Don't guess from an obfuscated trace.

Read several reports, not one: devices, Android versions and messages show
the conditions it needs (one vendor, one API level, a locale, a first start).

## 4. Reproduce

Work in a worktree on a new branch `crash/<first 8 of id>-<short-slug>`, from
`origin/main`. A new worktree needs the fetched files the build reads: run the
`fetch-*.sh` scripts, or copy the main checkout's `app/src/main/jniLibs/`,
`app/libs/`, `app/src/main/cpp/ghostty-vt/` and `local.properties` (AGENTS.md).

Reproduce it in this order, and stop at the first that works:

1. **A JVM test** in `app/src/test` or `owl/src/test` that fails the way the
   trace does. This is the goal for anything that isn't UI- or device-bound.
   This test is the regression test that ships with the fix.
2. **On Cuttlefish**, for lifecycle, Compose, services, permissions, or
   anything else that needs Android. See the global instructions for booting it.
   Don't touch the `review` and `crash` groups. If you boot or start an instance, stop it at the end.
   Set `ANDROID_SERIAL` to the `adb_serial` that `podcvd fleet` shows for your
   instance (usually `192.168.112.2:6520`, not always). Drive it with `adb shell am`,
   `input`, `cmd`, the debug `--es exec '<cmd>'` intent, locale and
   configuration changes, `am kill` and process death. Then match
   `adb logcat -b crash` against the trace. A crash that shows only in
   release builds (R8) needs `:app:assembleFossRelease`. Install that only on
   an instance you booted, where you can uninstall freely.
3. **Neither works**: say what you tried, then write the fix from the trace
   and the code, with a test of the condition you found. Say in the report
   that it wasn't reproduced.

Don't reproduce on the user's phones or tablet.

## 5. Fix

Fix the cause the trace shows, not the symptom. Don't add a `try/catch` that
swallows the exception, a `?.` that hides a broken invariant, or a
`runCatching` around a call. Follow AGENTS.md: no explaining comments, UI text
in `strings_<area>.xml` with every translation, and saved data that changes
goes through an update mechanism. Fix only this crash; list anything else you
notice in the report.

Check that the reproduction now passes. On Cuttlefish, repeat what crashed
it, more than once.

## 6. Verify, commit and open a pull request

Run the checks from AGENTS.md "Build and test". All of them must pass:

```sh
./gradlew :owl:test :app:testFossDebugUnitTest :owl:owlJar
./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug
```

Add `./scripts/sanitize-c.sh` if you changed C.

Commit on the branch with one subject line, written like `git log`: what
users no longer hit, and why. Stage files by name.

Push and open the pull request when every check passed. If a check fails and
you can't fix it, stop with the commit and tell the user why.

```sh
git push -u origin crash/<first 8 of id>-<short-slug>
gh pr create --base main --title "<the commit subject>" --body-file <file>
```

Open it ready for review, never as a draft, even when the crash wasn't
reproduced.

Write the body for a person skimming it, in short plain sentences, following
`.github/pull_request_template.md`:

- what users no longer hit, and why, in a sentence or two;
- the Play issue: its id, reports, users and versions (not the Play Console
  URL: the repository is public and the link is the maintainer's console);
- the cause, with `file:line`;
- how it was verified: the test that failed before and passes now, or the
  Cuttlefish steps. When it wasn't reproduced, say so in its own line near the
  top ("Not reproduced: ..."), with what was tried and what the fix rests on,
  and say whether there is a regression test;
- the template's checklist, with only the true boxes ticked; the device box
  names the Cuttlefish image or says it wasn't tried on one.

No Claude attribution (global instructions).

Don't merge it. Remove the worktree only if the user asks; the branch stays.

## 7. Report

Tell the user:

- the issue: its id, Play Console URL, reports and users, and the versions it appears in;
- the cause, in a sentence or two, with `file:line`;
- how you reproduced it (test, Cuttlefish steps, or not reproduced);
- the fix, the test, and the pull request's URL (or, if it wasn't opened, the
  branch and why);
- the issues you skipped as not fixable in the app;
- the next issue in line;
- the rows you added or changed in `docs/crashes.tsv`.
