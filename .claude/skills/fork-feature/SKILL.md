---
name: fork-feature
description: Use when building a new feature, setting, screen, widget source or OWL builtin for OmaLauncher++ that upstream Omalauncher doesn't have, or when deciding where fork-only code, strings or style.toml settings should live so later upstream merges stay small.
---

# Add a feature to OmaLauncher++

Read AGENTS.md and docs/ARCHITECTURE.md ("Where to change what") first: every
rule there still applies. This skill adds what comes from being a fork. Most of
it is about the next upstream merge (the merge-upstream skill): a feature put
in upstream's files gets merge conflicts every time upstream changes them.

## 1. Check upstream first

Omalauncher moves fast and has built several fork features a second time: the
step counter (`android.steps`), the phone's location, locking the screen,
icon packs, backup and the D-Bus session bus. Each one then had to be made into
one feature during a merge, with old widgets and saved data still working.

```sh
git fetch upstream
git log --oneline main..upstream/main          # upstream's commits we don't have yet
git grep -i '<word>' upstream/main             # code, docs and strings
gh pr list -R SimonSchubert/omalauncher --state all --search '<word>'
gh issue list -R SimonSchubert/omalauncher --state all --search '<word>'
```

- Upstream has it on `main`: merge upstream (merge-upstream skill) or pick
  the commit (cherry-pick-upstream skill) instead of writing it again.
- An upstream PR or issue is working on it: tell the user before you build
  anything. Taking upstream's design, names and widget fields makes the next
  merge easier.
- It would fit Omalauncher just as well: say so. Sending it upstream
  (send-upstream skill) is the user's decision.

## 2. Keep it out of upstream's files

`bash scripts/fork-map.sh` lists the upstream files the fork already changes,
most changed first. Those are the merge's conflicts. Don't add to the list,
and don't grow the entries at its top.

| What | Where |
|---|---|
| code | its own package or files (`focus/`, `jobs/`, `search/`, `mcp/`, `tiles/`, `AppTweaks.kt`, `ui/SnapshotsScreen.kt`). Upstream's files (`Runtime.kt`, `ui/home/Launcher.kt`, the settings screens, `WidgetInstance.kt`) get the one call or row that connects it, not the logic |
| style.toml settings | an object of the fork's own (`theme/ForkStyle.kt`, `GestureStyle.kt`, `SearchStyle.kt`), not upstream's `Style`; each still needs its place in `StyleFile.ALL` |
| UI text | a `strings_<feature>.xml` of its own (`strings_focus_mode.xml`, `strings_ssh.xml`, or `strings_fork.xml` for a few), in every language (see "Every language, every time" below) |
| tests | their own test classes. Checks that list every file or package (`UiImportTest`, `BackupContentsTest`) get the fork's entries and will conflict |
| proot fixes | a new `patches/proot/NNNN-*.patch`, numbered after the last one (`fetch-proot.sh` applies them in name order), with a test under proot's `tests/` that fails without it. Never edit upstream's patches |
| manifest entries | `app/src/main/AndroidManifest.xml` (`app/src/foss/` for permissions Play restricts), next to each other rather than spread between upstream's |

Don't reformat, rename or move upstream's code as part of a feature. Every
line changed there can come back as a conflict.

### Every language, every time

A feature is only done when all of its text is in every language the app has
(`ls -d app/src/main/res/values-*`, `b+zh+Hant` included), each one translated
in full. English alone, or "the translations later", is not done.

- Every new string goes in with `scripts/add-string.py`, all languages in the
  one call. It refuses a string that misses a language or whose placeholders
  differ. Don't add keys by editing the XML by hand. The exception is text
  with a count, a `<plurals>`, which the fork-translations skill shows how to
  write in every language.
- A translation is a translation: no English copied in as a placeholder, no
  "TODO", nothing left empty. The tone follows the fork-translations skill.
- A changed English string changes in every language in the same commit.
- Text in `.owl` files too: when a stock widget gets new text, its
  `strings { }` gets it in every language the app has (`ExamplesTest` checks
  the stock widgets), and a new stock widget comes with sets for all of them.
- What stays English (AGENTS.md): agent prompts, owl errors, logs, and the
  guest's AGENTS.md.

## 3. Widgets and the OWL level

The fork uses upstream's level numbers. It has no numbering of its own.
`Compiler.LEVEL` follows the rule in AGENTS.md: if the level already shipped in
an OmaLauncher++ release (CHANGELOG.md), bump it. Otherwise add to it. After a
merge, upstream's additions to the same number go in that level next to the
fork's.

So a widget can tell what it can use, mark the fork's additions:

- in `app/src/main/assets/widgets/docs/versions.md`, write the item into its
  level as "in OmaLauncher++ only", as levels 17 and 18 do;
- on the docs page that describes it (`android.md`, `nodes.md`, ...), say that
  Omalauncher doesn't have it;
- in `SINCE` (`owl/.../widgets/lang/Schema.kt`), list it with its level like
  any other item. Don't add a `// (this fork)` comment: CommentPolicyTest only
  lets the comment count go down.

When upstream has added the same item under another name or shape, keep both.
Old widgets keep working, and from the level where upstream's version landed,
its fields read the way Omalauncher's do (`android.steps`: the fork's fields
from 17, upstream's `available` from 33).

## 4. What every feature must handle

AGENTS.md has these as rules. They are here so a fork feature doesn't miss
one:

- **Existing installs keep working.** Saved data goes through
  `upgrade/Versioned.kt` (a format change bumps its number and adds a
  migration, and the old reader stays), setup in Linux through a rootfs step
  in `linux/Bootstrap.kt` (a changed step gets a new id, like `dbus-1` →
  `dbus-2`), and files the launcher writes through `upgrade/ManagedFiles.kt`.
  A new style.toml setting's default keeps installs as they are.
- **Both builds.** A permission Play restricts goes in
  `app/src/foss/AndroidManifest.xml` only, any other in
  `app/play-permissions.txt` too, and the code checks
  `context.declares(...)`, never the flavor. The play build without it shows
  the feature as unavailable, not broken.
- **Tests.** New behavior gets a test in `app/src/test` or `owl/src/test`,
  with the logic kept out of Android classes so a plain JVM test reaches it.
- **Icons.** A launcher icon goes in `ui/Icons.kt` with both of its forms: the
  smooth vector and a pixel one in `assets/pixel-icons.txt`, which `icons.style =
  "pixel"` switches to (`PixelIconsTest` checks the names). Don't draw a
  Material icon directly: it stays smooth in the pixel style.
- **Apps the user hid.** Anything new that lists, counts, searches or suggests
  apps follows the same rules as the drawer and search:
  - hidden apps (`AppTweaks`) stay out, and renamed apps show their new name;
  - apps the current focus profile leaves out stay out (`focus/`);
  - while the private space is locked, none of its apps show anywhere, search
    included, and private apps never go on home or into app usage. Android
    asks this of every launcher holding `ACCESS_HIDDEN_PROFILES`.

  Use what the drawer and search already use, rather than filtering again.
- **Every layout.** Check it right to left (debug builds have the `ar-XB`
  pseudo-locale: `adb shell cmd locale set-app-locales dev.omalauncher.pp
  --locales ar-XB`), in landscape, and on a tablet or unfolded screen if the
  feature has a screen of its own.

## 5. What the fork shows of itself

- **README.md**: one bullet under "What OmaLauncher++ adds", in the voice of
  the bullets already there.
- **Agents in Linux**: if coding agents on the phone should know it, add it to
  the guest's AGENTS.md (`widgets/WidgetEngine.kt`, its OmaLauncher++ section).
  If they should change it, add a tool in `mcp/LauncherTools.kt` with a check
  in `mcp/LauncherChecks.kt`. An `omalauncher` command follows the recipe in
  ARCHITECTURE.md.
- **Backup**: new preferences and files under `files/` go into
  `backup/BackupContents.kt`, saved or left out; `BackupContentsTest` fails
  until they're in one of its lists.
- **Screenshots**, only when the user asks: a capture in
  `store/screenshots/raw/fork-*`, a caption in `store/screenshots/fork.html`,
  then `scripts/render-fork-screenshots.sh`.

## 6. Finish

1. Run every check in AGENTS.md "Build and test".
2. Try it on a device (`scripts/dev.sh install`, `scripts/dev.sh shot`) when
   it has UI or touches Linux: in English, in one other language, right to
   left, and with `icons.style = "pixel"` if it shows icons.
3. Commit with a subject like the ones in `git log`: what changed for the
   user, as a sentence. No CHANGELOG entry and no version bump: those come
   with a release (fork-release skill).
