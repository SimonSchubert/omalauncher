#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
OURS="${2:-main}"
UPSTREAM="${1:-$(git log --merges --grep='^Merge upstream' -1 --format=%P "$OURS" | cut -d' ' -f2)}"
if [ -z "$UPSTREAM" ]; then
  echo "usage: scripts/fork-map.sh [upstream commit] [our commit]: no 'Merge upstream' commit found on $OURS" >&2
  exit 2
fi

SCRATCH=$(mktemp -d)
trap 'cd "$ROOT"; git worktree remove --force "$SCRATCH/wt" >/dev/null 2>&1 || true; rm -rf "$SCRATCH"' EXIT
git worktree add -q --detach "$SCRATCH/wt" "$UPSTREAM"
python3 -I "$ROOT/scripts/ppify.py" "$SCRATCH/wt" >/dev/null
TREE=$(cd "$SCRATCH/wt" && git add -A && git write-tree)

echo "Upstream files OmaLauncher++ changed, against Omalauncher $(git log -1 --format='%h %s' "$UPSTREAM" | cut -c1-60)"
echo "lines added, removed, file; translations and the fork's own files left out"
git diff --numstat --diff-filter=M "$TREE" "$OURS" -- . ':(exclude)app/src/main/res/values-*' ':(exclude)fastlane' |
  awk '$1 != "-" { print $1 + $2, $0 }' | sort -rn | cut -d' ' -f2-
echo "files only OmaLauncher++ has: $(git diff --name-only --diff-filter=A "$TREE" "$OURS" | wc -l)"
