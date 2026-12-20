---
name: send-upstream
description: Use when offering an OmaLauncher++ fix or feature to upstream Omalauncher (SimonSchubert/omalauncher) as a pull request, or when asked to "upstream this", "send this to Simon" or "contribute it back", so the fork stops carrying it through every merge.
argument-hint: "<our commit or commits>"
---

# Send a change upstream

Every fork change upstream takes is one less to carry through each merge. A
change goes upstream only when the user asks for it: a PR is public and in
their name. Sending fork-only features upstream is for the user to decide.

## 1. Make it upstream's

`scripts/pp-patch.sh to-upstream <commit>` prints one commit as a patch in
upstream's namespace: `dev.omalauncher.pp` becomes `dev.omalauncher` in paths,
packages, imports, the app id and JNI symbols.

```sh
git fetch upstream
S=$(mktemp -d)
git worktree add -b <topic> $S/up upstream/main
for c in <commits, oldest first>; do bash scripts/pp-patch.sh to-upstream $c > $S/$c.patch; done
cd $S/up && git am -3 $S/*.patch
```

Conflicts mean upstream changed the same code since. Resolve them for
upstream's code as it is now, not the fork's.

Then read the whole diff (`git diff upstream/main`) and take out what is the
fork's and not upstream's:

- the names "OmaLauncher++" and "fork", the fork's GitHub repo, its
  `versionCode`, CHANGELOG entries and README's "What OmaLauncher++ adds";
- calls into fork-only code (`ForkStyle`, `focus/`, `jobs/`, the gesture
  service, ...), and fork-only OWL items. A fork OWL item upstream takes goes
  in upstream's next unreleased level, by upstream's AGENTS.md rule;
- strings for languages upstream doesn't have.

A proot patch (`patches/proot/*.patch`) is a diff against Termux's proot.
Upstream applies its patches in name order, so give ours upstream's next free
number. A proot bug is Termux's too: tell the user it can also go to
termux/proot.

Upstream's own rules apply in that worktree: its AGENTS.md (the same rules as
here, with its Play release in mind), its commit style, and its checks.

## 2. Check it as upstream

Copy the gitignored build inputs into the worktree (`app/libs`,
`app/src/main/jniLibs`, `app/src/main/cpp/ghostty-vt`, `local.properties`) and
run upstream's checks there: the same commands as AGENTS.md "Build and test".
The `play` build counts upstream, since upstream ships on Play:
`:app:lintPlayDebug` and the play permissions check must pass.

## 3. Open the PR

Ask the user first, and show them the diff stat and the description.

```sh
git push <the user's fork of upstream, or ask which remote> <topic>
gh pr create -R SimonSchubert/omalauncher --head <owner>:<topic> --title "<subject>" --body-file body.md
```

The description is short: what changed and why, and the checks that cover it.
Nothing about OmaLauncher++, the user's machine or this process.
