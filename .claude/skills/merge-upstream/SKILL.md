---
name: merge-upstream
description: Use when merging a new Omalauncher (upstream, SimonSchubert/omalauncher) release or its main into OmaLauncher++, when asked to "pull upstream", "sync with Omalauncher" or "merge upstream changes", or when a plain git merge of upstream/main conflicts on nearly every file because of the dev.omalauncher.pp package rename.
argument-hint: "[upstream commit or release, default: upstream's latest release]"
---

# Merge upstream Omalauncher

Read AGENTS.md first: its rules hold for every line the merge changes.

OmaLauncher++ moved upstream's Kotlin from `dev.omalauncher` to
`dev.omalauncher.pp`, so a plain `git merge upstream/main` sees almost every
file as moved and conflicts everywhere (247 conflicts for 1.20.0 to 2.1.0).
Instead, rewrite upstream into the `pp` namespace with `scripts/ppify.py`,
merge the rewritten trees, and commit the result with upstream's real commit
as the second parent. The same merge then had 84 conflicts, and the next
merge's base is right again.

## 1. Set up

```sh
git remote add upstream https://github.com/SimonSchubert/omalauncher.git   # once
git config remote.upstream.tagOpt --no-tags
git fetch upstream
```

Never fetch upstream's tags. Both projects tag `v<version>`, and upstream's
`v2.0.0` and `v2.1.0` would replace OmaLauncher++'s. When you push, push
`main` and the one new tag, never `--tags`.

Merge upstream's latest release commit, not whatever is on its `main`, unless
the user asks for that.

```sh
git log --oneline upstream/main --grep='^Release' | head -3    # e.g. 8ea08ac9 Release 2.1.0 (versionCode 60)
U=8ea08ac9                                                      # the commit to merge
B=$(git merge-base main $U)                                     # the previous merge's upstream side
git log --oneline $B..$U | wc -l                                # how much is coming
bash scripts/fork-map.sh | head -40                             # upstream's files the fork changes most
```

Read upstream's `CHANGELOG.md` between the two releases before you start. It
names the features that will meet the fork's own (see "Features both sides
built" below).

Other sessions may be committing in the main checkout. Do the merge in a
worktree of your own on a branch, and copy in the gitignored build inputs
(`app/libs`, `app/src/main/jniLibs`, `app/src/main/cpp/ghostty-vt`,
`local.properties`) from the main checkout, or run the fetch scripts there.

```sh
git worktree add -b merge-upstream-<version> <path> main && cd <path>
```

## 2. Rewrite and merge

`scripts/ppify.py` rewrites a tree in place. It moves the Kotlin under
`kotlin/dev/omalauncher/` into `pp/`, and rewrites `package` lines, imports,
`dev.omalauncher.X` names (in strings and regexes too), `dev/omalauncher/`
paths and JNI symbols (`Java_dev_omalauncher_`). It leaves alone what is the
same in both apps or must stay upstream's: a bare `dev.omalauncher` (the app
id), URLs, the `omalauncher` command, `~/.config/omalauncher`, and the files
in its `SKIP_CONTENT` (`docs/plans/`, `.claude/`, `AGENTS.md`, `fastlane/`).
It refuses to run on the checkout it's in, so give it scratch worktrees only.

```sh
PPIFY=$PWD/scripts/ppify.py                      # upstream's tree doesn't have it
S=$(mktemp -d)
git worktree add --detach $S/wt $B
python3 -I $PPIFY $S/wt
cd $S/wt
git add -A && git -c user.name=tmp -c user.email=tmp commit -qm "base, rewritten"
BP=$(git rev-parse HEAD)

git rm -rq . && git checkout $U -- .
python3 -I $PPIFY $S/wt
git add -A
TP=$(git -c user.name=tmp -c user.email=tmp commit-tree $(git write-tree) -p $BP -m "upstream, rewritten")
OP=$(git -c user.name=tmp -c user.email=tmp commit-tree main^{tree} -p $BP -m "ours")

git reset -q --hard && git clean -qfd && git checkout -q --detach $OP
git -c user.name=tmp -c user.email=tmp -c merge.conflictStyle=zdiff3 merge --no-ff --no-commit $TP
git status --short | grep -cE '^(UU|AA|DU|UD|AU|UA|DD)'    # 84 for 1.20.0 to 2.1.0
```

`main^{tree}` must be the commit your merge branch started from. The
temporary commits never leave `$S/wt`.

## 3. Resolve the conflicts

Work in `$S/wt`. With `zdiff3`, each hunk shows ours, the base and theirs.
The rule for each one: **keep what OmaLauncher++'s installs and saved data
depend on, and take upstream's additions on top.** What came up last time:

| Where | Take |
|---|---|
| `app/build.gradle.kts` | ours (`applicationId`, `versionCode`, `versionName`), with upstream's dependency and SDK changes added by hand |
| `strings_*.xml` | the side that still has every key the merged code uses; keys both sides added, both. Drop upstream keys only the fork's removed code used |
| `AndroidManifest.xml` (main and `foss/`) | both sides' entries; fork classes keep their names |
| a file the fork deleted that upstream changed | delete it again unless the merged code needs it |
| widget docs (`assets/widgets/README.md`, `docs/*.md`) | merge by hand; keep the "in OmaLauncher++ only" notes in `versions.md` and set its "this launcher has N" to the merged `Compiler.LEVEL` |
| `Compiler.LEVEL`, `SINCE` | upstream's level (the higher one); fork items keep the level they shipped at |
| `CHANGELOG.md`, `comment-baseline.txt` | ours for now; both are redone later (steps 5 and 7) |
| `.github/workflows/release.yml` | stays deleted: it publishes upstream's Play and GitHub releases. `ci.yml` merges normally |
| `fastlane/` | theirs: it's upstream's Play listing, which the fork doesn't publish. Only the screenshots README.md shows matter here |
| README.md, AGENTS.md, docs/ | the fork's framing stays (OmaLauncher++, GitHub releases, "What OmaLauncher++ adds"); take upstream's new facts into it |

**Code upstream moved to another file** (like `AppHit`, from
`ui/home/AppDrawer.kt` to `apps/AppHits.kt`): take upstream's layout, then put
the fork's changes into the new file with
`git merge-file --zdiff3 -L ours -L base -L theirs <ours> <base> <theirs>` on
the old file's three versions cut down to the moved part.

### Features both sides built

Upstream may ship something the fork already has (it happened with
`android.steps`, location, locking the screen, icon packs, backup and the
D-Bus session bus). Don't drop either side:

- Widgets written for the fork keep working: the fork's fields stay at the
  level they shipped, and upstream's fields read the way Omalauncher's do from
  upstream's level (`WidgetInstance.stepsForLevel` is the example).
- The fork's saved data and files still load: an old format keeps its reader,
  and an import-only path is fine (settings › older backup reads the fork's
  zip backups since upstream's backup replaced them).
- One UI wins. Two accessibility services are fine when Android needs them
  apart (`ScreenAgent` in `foss`, the fork's `GestureAccessibility` for
  gestures).
- Say in the merge commit what you kept from which side.

### Numbers both sides gave out

Installs remember some ids and version numbers, so the same one from both
sides can't mean two things. Check each of these that both sides touched
since the base, even where git merged it without a conflict:

- **Rootfs steps** (`linux/Bootstrap.kt`): a step id is done forever once an
  install ran it. If upstream's new or changed step has an id the fork already
  shipped with other content, give upstream's step a new id, or fork installs
  skip it. No id may appear twice.
- **Saved formats** (`upgrade/Versioned.kt` readers, `StyleFile.MIGRATIONS`):
  if both sides raised the same format to the same number, the fork's
  meaning keeps that number, because fork installs already wrote it.
  Upstream's migration comes next as the number after, and the old readers
  stay.
- **Stock widgets** (`assets/widgets/*.owl`): if both sides changed one, its
  `meta { version }` ends up higher than both sides' versions, so every install
  takes the merged file.

```sh
git diff $B $U -- app/src/main/kotlin/dev/omalauncher/linux/Bootstrap.kt app/src/main/assets/widgets/
git diff $B main -- app/src/main/kotlin/dev/omalauncher/pp/linux/Bootstrap.kt app/src/main/assets/widgets/
```

Then:

```sh
git add -A
git diff --cached --name-only --diff-filter=U    # must be empty
git grep -nP 'dev[._/]omalauncher(?![._/]pp)' -- '*.kt' '*.kts' '*.c' '*.xml' '*.pro' '*.txt' '*.sh' '*.py'
FORK='johannSo/omalauncher\.pp|OmaLauncher-pp|OmaLauncher\+\+'
join -t: -a1 -e0 -o 0,1.2,2.2 <(git grep -cE "$FORK" main -- app scripts | sed 's/^main://' | sort) \
  <(git grep -cE "$FORK" -- app scripts | sort) | awk -F: '$3 < $2'    # file:on main:now
```

The first `git grep` should only find the app id (`"dev.omalauncher"`
strings), test fixtures with a package path, comments, and
`scripts/play-crashes.sh`, which is upstream's Play tool. Anything that names
a class or a package is a miss for ppify.py: fix it here, and fix the script
too. A script's `PKG=dev.omalauncher` is a revert: it must say
`dev.omalauncher.pp`.

The `join` lists files where the fork's own name or repo now shows less often
than on `main`: upstream's change put its own back. Look at each one. The
updater (`LauncherUpdates.kt` in `app/src/foss`), the licenses screen's source
links, the web user agent and the guest's AGENTS.md (`AgentGuide.kt`) must
point at OmaLauncher++. The store, the hall of fame and the GitHub stars
point at upstream's on purpose.

## 4. Commit with both parents

In your merge worktree:

```sh
T=$(git -C $S/wt write-tree)
C=$(git commit-tree $T -p HEAD -p $U -F msg.txt)
git reset -q --keep $C
git worktree remove --force $S/wt
```

`msg.txt` follows the earlier merges (`git log --merges --grep='Merge upstream'`):
"Merge upstream Omalauncher <from> to <to> into OmaLauncher++, with ..." and
what was decided where the two sides met. Later fixes go in with
`git commit --amend`, which keeps both parents.

## 5. Make it build and pass

In this order, each with `--continue` so you see every failure at once:

1. **Native and fetched pieces.**
   `git diff --stat main HEAD -- scripts/fetch-*.sh patches/ gradle/ app/src/main/cpp/CMakeLists.txt`.
   Rerun every fetch script that changed.

   `patches/proot/0009-pipe-shadow-never-wait-for-a-pipe-lock.patch` is the
   fork's; the other proot patches are upstream's. Without it Linux freezes
   (terminal, ssh, Voice) as soon as Claude starts an MCP server, and the fork
   registers one for every Claude session. When upstream changes
   `patches/proot` or `PROOT=` in `fetch-proot.sh`:
   - `fetch-proot.sh` stops if 0009 no longer applies. Port it to the new
     `src/syscall/pipe_shadow.c`: the reaper may only `poll()` a shadow, never
     `fcntl`, `ioctl` or `close` it on proot's own thread.
   - Patches apply in name order. If upstream adds one numbered 0009 or later,
     rename ours to come after it.
   - Drop 0009 only when upstream's proot already does the above.
   - Check it on a phone. The patch carries a test that hangs on a proot
     without the fix. It runs as adb's shell user, so it needs no debug build
     and doesn't touch the app's data:
     ```sh
     NDK=$(sed -n 's/^sdk\.dir=//p' local.properties)/ndk/$(sed -n 's/^NDK_VERSION=//p' scripts/fetch-proot.sh)
     S=$(mktemp -d); R=$PWD
     (cd $S && git apply --include='tests/test-5b1ce0d4.c' $R/patches/proot/0009-*.patch)
     "$(ls $NDK/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android29-clang)" -O2 -static \
       -o $S/proot-pipe-test $S/tests/test-5b1ce0d4.c
     adb shell mkdir -p /data/local/tmp/pt/tmp
     adb push -q app/src/main/jniLibs/arm64-v8a/. $S/proot-pipe-test /data/local/tmp/pt/
     adb shell 'cd /data/local/tmp/pt && chmod 755 *.so proot-pipe-test &&
       LD_LIBRARY_PATH=$PWD PROOT_LOADER=$PWD/libproot-loader.so PROOT_TMP_DIR=$PWD/tmp \
       timeout 15 ./libproot.so ./proot-pipe-test; echo "exit $?"; pkill -9 -x proot-pipe-test; cd .. && rm -rf pt'
     ```
     `exit 0` passes. `exit 124` means it hung: the bug is back.
2. **Compile.**
   ```sh
   ./gradlew :owl:compileTestKotlin :app:compileFossDebugKotlin :app:compilePlayDebugKotlin \
     :app:compileFossDebugUnitTestKotlin --continue 2>&1 | tee build.log
   python3 -I scripts/fiximports.py build.log
   ```
   Most errors are imports of classes upstream moved to another package.
   `fiximports.py` imports each unresolved name from the one package that
   declares it (420 errors went down to 7 last time) and lists the names it
   couldn't place. Compile again after it, since it can only fix what the
   compiler got far enough to report. Fix the rest by hand, like a `when`
   that's no longer exhaustive because upstream added a case.
3. **Tests.** `./gradlew :owl:test :app:testFossDebugUnitTest :owl:owlJar --continue`.
   These hold fork code too and fail after most merges:
   - `UiImportTest`: only `ui/`, `widgets/render/` and the package root may
     use `ui/`. Fork code that upstream's new layout breaks moves out of `ui/`
     (`graphics/`, `theme/`, `storage/`), and a moved activity gets its new
     name in the manifest.
   - `BackupContentsTest`: every new preference file, `launcher` key and file
     under `files/`, from either side, goes into `backup/BackupContents.kt`.
   - `ExamplesTest`: a stock widget's `strings { }` sets need the fork's keys
     in upstream's new languages.
   - `AppActionsTest`, `LangTest`: expectations that list every action or
     builtin get both sides' entries.
   - `TranslationsTest`: upstream's docs/translations.md may change how a
     language addresses the user or which plural forms it has. The fork's
     strings follow, in every sentence and not only the words the test knows.
   - `CommentPolicyTest`: rerun with `UPDATE_COMMENT_BASELINE=1`, then check
     that the total went down and that every file whose count rose only moved.
4. **Build and lint.** `./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug`.
   - `MissingClass`: a manifest entry for a class that moved.
   - `MissingTranslation`: upstream added a language, which lacks every fork
     string. Use the fork-translations skill.
   - `checkPlay*Permissions`: if upstream changed `app/play-permissions.txt`,
     check the merged manifest still matches it.
5. `./scripts/sanitize-c.sh`, if upstream changed the C.

## 6. Check on a device

```sh
./scripts/dev.sh install && ./scripts/dev.sh open && ./scripts/dev.sh shot
```

Install over an existing OmaLauncher++ install with Linux set up and settings
changed, not a fresh one: existing installs are what a merge breaks. Open the
fork's screens whose code the merge touched, start every activity that moved
(`adb shell am start -n dev.omalauncher.pp/.<Name>`), and for each feature both
sides built, check that the fork's old widgets and data still work.

## 7. Finish

Fast-forward `main` to the merge branch once everything passes, then release
it as a beta with the fork-release skill. Ask the user before pushing.
