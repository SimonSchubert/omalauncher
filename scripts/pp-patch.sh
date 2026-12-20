#!/usr/bin/env bash
set -euo pipefail

usage() {
  echo "usage: scripts/pp-patch.sh from-upstream <upstream commit> | to-upstream <our commit>" >&2
  echo "Prints the commit as a patch for git am -3, rewritten into the other repo's namespace" >&2
  echo "(dev.omalauncher.pp here, dev.omalauncher upstream), with its author and message." >&2
  exit 2
}
[ $# -eq 2 ] || usage
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
COMMIT=$(git rev-parse --verify "$2^{commit}")
[ "$(git rev-list --no-walk --count --merges "$COMMIT")" = 0 ] || { echo "$2 is a merge: pick the commits it brings in one by one" >&2; exit 2; }

case "$1" in
  from-upstream)
    SCRATCH=$(mktemp -d)
    trap 'cd "$ROOT"; git worktree remove --force "$SCRATCH/wt" >/dev/null 2>&1 || true; rm -rf "$SCRATCH"' EXIT
    git worktree add -q --detach "$SCRATCH/wt" "$COMMIT^"
    python3 -I "$ROOT/scripts/ppify.py" "$SCRATCH/wt" >/dev/null
    cd "$SCRATCH/wt"
    git add -A
    git -c user.name=tmp -c user.email=tmp commit -q --no-verify -m before
    git rm -rq .
    git checkout "$COMMIT" -- .
    python3 -I "$ROOT/scripts/ppify.py" "$SCRATCH/wt" >/dev/null
    git add -A
    git -c user.name=tmp -c user.email=tmp commit -q --no-verify --allow-empty -C "$COMMIT"
    git format-patch -1 --stdout --binary HEAD
    ;;
  to-upstream)
    git format-patch -1 --stdout --binary "$COMMIT" | sed -E \
      -e 's#dev\.omalauncher\.pp\b#dev.omalauncher#g' \
      -e 's#dev/omalauncher/pp\b#dev/omalauncher#g' \
      -e 's#Java_dev_omalauncher_pp_#Java_dev_omalauncher_#g' \
      -e 's#dev\\\.omalauncher\\\.pp\\\.#dev\\.omalauncher\\.#g'
    ;;
  *) usage ;;
esac
