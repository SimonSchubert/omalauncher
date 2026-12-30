#!/usr/bin/env bash
# Renders store/screenshots/frame.html (captions + raw/<language>/ captures) into the Play listing's phone
# screenshots, 1080x1920 each, for every listing language, or the Play locales given.
#
#   scripts/render-screenshots.sh [play locale...]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CHROME="${CHROME:-$(command -v google-chrome chromium | head -1)}"
CHROME="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
COUNT=8
declare -A LANG_OF=([en-US]=en [id]=id [es-419]=es [es-ES]=es [pt-BR]=pt [de-DE]=de [zh-CN]=zh [ru-RU]=ru [ja-JP]=ja [uk]=uk [tr-TR]=tr [it-IT]=it
  [fr-FR]=fr [pl-PL]=pl [cs-CZ]=cs [hu-HU]=hu [ro]=ro [nl-NL]=nl [sv-SE]=sv [el-GR]=el [da-DK]=da [fi-FI]=fi [no-NO]=nb [sk]=sk [ca]=ca [hr]=hr [bg]=bg [sl]=sl [vi]=vi [ko-KR]=ko [th]=th [zh-TW]=zh-TW [ar]=ar [fa]=fa)
LOCALES=("$@")
[ ${#LOCALES[@]} -gt 0 ] || LOCALES=(en-US id es-419 es-ES pt-BR de-DE zh-CN ru-RU ja-JP uk tr-TR it-IT fr-FR pl-PL cs-CZ hu-HU ro nl-NL sv-SE el-GR da-DK fi-FI no-NO sk ca hr bg sl vi ko-KR th zh-TW ar fa)

for locale in "${LOCALES[@]}"; do
  l=${LANG_OF[$locale]}
  out="$ROOT/fastlane/metadata/android/$locale/images/phoneScreenshots"
  mkdir -p "$out"
  rm -f "$out"/*.png
  for i in $(seq 1 $COUNT); do
    file=$(printf '%s/%02d.png' "$out" "$i")
    "$CHROME" --headless=new --hide-scrollbars --force-device-scale-factor=1 \
      --window-size=1080,1920 --virtual-time-budget=8000 \
      --screenshot="$file" "file://$ROOT/store/screenshots/frame.html?s=$i&l=$l" 2>/dev/null
    echo "$file"
  done
done
