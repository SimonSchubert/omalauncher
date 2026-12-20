---
name: cherry-pick-upstream
description: Use when OmaLauncher++ needs one specific Omalauncher (upstream) commit before the next full merge, such as a crash fix, a security fix or a small feature a user asked for, or when git cherry-pick of an upstream commit fails because upstream's files are under dev/omalauncher/ instead of dev/omalauncher/pp/.
argument-hint: "<upstream commit>"
---

# Pick one upstream commit

Upstream's paths and packages are `dev.omalauncher`, the fork's
`dev.omalauncher.pp`, so `git cherry-pick` finds none of the files. Instead,
`scripts/pp-patch.sh from-upstream <commit>` rewrites the commit with
`scripts/ppify.py` and prints it as a patch with the original author and
message, ready for `git am -3`.

Pick only when it can't wait for the next merge (merge-upstream skill). Each
picked commit lands again in that merge, as the same change on both sides,
which git takes without a conflict as long as nobody edits it here
in the meantime.

```sh
git fetch upstream
git log --oneline main..upstream/main -- <path>    # find it; it must be a single commit, not a merge
git show --stat <commit>                           # what it needs: earlier upstream commits it builds on?
P=$(mktemp)
bash scripts/pp-patch.sh from-upstream <commit> > $P
git am -3 $P
```

- **It applies**: amend the subject to end with
  `(from Omalauncher <short sha>)`, keeping the author, and run AGENTS.md's
  checks.
- **It conflicts**: the fork changed the same lines, or the commit builds on
  upstream commits we don't have yet. Resolve the conflict the way the
  merge-upstream skill's conflict rules say, then `git am --continue`. If it
  needs earlier commits, pick those first, oldest first, or tell the user it
  should wait for the merge.
- **A crash fix with a test**: run that test before and after the pick, so
  the test proves the fix here too.

When the commit touches `patches/proot` or `scripts/fetch-proot.sh`, rerun
`fetch-proot.sh` and check the fork's own proot patch as the merge-upstream
skill's step 5.1 says.

When the commit touches `Compiler.LEVEL`, `SINCE` or `versions.md`, it adds to
the widget language: keep upstream's level for it and update `versions.md`'s
"this launcher has N" if the level rose.
