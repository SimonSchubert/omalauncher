#!/usr/bin/env bash
# Bundles each Omarchy theme's colors.toml, so the first-run screen can offer themes
# before anything is downloaded, and each theme's first background's name, so first run
# can fetch just that one image and leave the full themes to the background.
# Also lists the files the launcher downloads from those commits, with their sizes
# (omarchy-files.txt), so it fetches those alone instead of the whole repos.
# Uses the commits the app pins (ThemeStore.OMARCHY_REF and BACKGROUNDS_REF): the names must match their files.
set -euo pipefail
cd "$(dirname "$0")/.."
store=app/src/main/kotlin/dev/omalauncher/theme/ThemeStore.kt
ref=$(sed -n 's/.*const val OMARCHY_REF = "\([0-9a-f]*\)".*/\1/p' "$store")
bgref=$(sed -n 's/.*const val BACKGROUNDS_REF = "\([0-9a-f]*\)".*/\1/p' "$store")
[ -n "$ref" ] && [ -n "$bgref" ] || { echo "OMARCHY_REF or BACKGROUNDS_REF not found" >&2; exit 1; }
out=app/src/main/assets/themes
backgrounds=app/src/main/assets/theme-backgrounds.txt
files=app/src/main/assets/omarchy-files.txt
rm -rf "$out" && mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/omarchy" "$tmp/backgrounds"
curl -fsSL "https://codeload.github.com/omacom/omarchy/tar.gz/$ref" | tar xz -C "$tmp/omarchy" --strip-components=1
curl -fsSL "https://codeload.github.com/omacom/omarchy-themes-backgrounds/tar.gz/$bgref" | tar xz -C "$tmp/backgrounds" --strip-components=1
# What the launcher keeps: themes, config templates and app configs, without lock-screen images, boot intro
# videos (4.5) and the themes Omarchy offers on one machine only (4.6's hardware file), which it doesn't use.
themes=$(cd "$tmp/omarchy/themes" && for d in */; do d=${d%/}; [ -f "$d/colors.toml" ] && [ ! -e "$d/hardware" ] && echo "$d"; done | LC_ALL=C sort)
{
  echo "# The files the launcher downloads from Omarchy, by scripts/fetch-theme-colors.sh: size and path."
  echo "ref $ref $bgref"
  {
    (cd "$tmp/omarchy" && find $(printf 'themes/%s ' $themes) default/themed default/bash config/btop config/starship.toml \
      config/lazygit config/tmux etc/fastfetch icon.txt -type f ! -name '*unlock.png' ! -path '*/backgrounds/intros/*' |
      while IFS= read -r f; do echo "$(wc -c < "$f" | tr -d ' ') $f"; done)
    for name in $themes; do
      [ -d "$tmp/backgrounds/$name" ] || continue
      (cd "$tmp/backgrounds" && find "$name" -type f | while IFS= read -r f; do
        echo "$(wc -c < "$f" | tr -d ' ') themes/$name/backgrounds/${f#"$name"/}"
      done)
    done
  } | LC_ALL=C sort -k2
} > "$files"
: > "$backgrounds"
for name in $themes; do
  cp "$tmp/omarchy/themes/$name/colors.toml" "$out/$name.toml"
  # The launcher shows a theme's backgrounds sorted by name and applies the first one.
  first=$(ls "$tmp/backgrounds/$name" 2>/dev/null | grep -iE '\.(jpe?g|png|webp)$' | LC_ALL=C sort | head -1 || true)
  [ -n "$first" ] && echo "$name $first" >> "$backgrounds"
done
ls "$out"
cat "$backgrounds"
echo "$(($(wc -l < "$files") - 2)) files to download"
