#!/usr/bin/env bash
# Captures the Play listing's screens (store/screenshots/raw/<language>/, framed by store/screenshots/frame.html and
# scripts/render-screenshots.sh): home screens and a face in several themes with widgets from the widget store,
# and a few screens beyond home, in each of the launcher's languages (LANGS, default those with a conversation and a
# notification in store/screenshots/l10n; the launcher's own language pick is set for the run).
#
# The display is set to 1080x2400 at 420 dpi with gesture navigation for the run, a usual 20:9 phone screen, which frame.html shows scaled down
# under its caption. System UI demo mode keeps the clock and icons tidy.
#
# Needs a debug build (run-as, the `theme` and `exec` extras) with Linux installed, on a phone or an emulator, in the
# Android user in front. Agents in RECENT that aren't installed get an empty stand-in for the run, so they show.
# The launcher's widgets, home layout, pinned apps, recent apps and style are backed up first and put back
# afterwards, as are the display size and demo mode.
#
# Voice is shown with a conversation from store/screenshots/l10n/voice-<language>.json, resumed, and a stand-in
# `claude` that only waits, so no account is needed.
#
# Weather and Hacker News come from store/screenshots/wttr-mock.py rather than the sites (WTTR=live for the real ones),
# so every shot has the same sky and headlines. Themes from GitHub in REPO_THEMES are installed first, as the style screen's [ install ] would.
#
#   [LANGS="en de"] scripts/store-captures.sh [store repo, default ../omarchy-widgets] [shot...]
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
STORE="${1:-$HERE/../../omarchy-widgets}"
shift || true
[ -n "${ANDROID_SERIAL:-}" ] || export ANDROID_SERIAL="$(adb get-serialno)"
RAW="$HERE/../store/screenshots/raw"
L10N="$HERE/../store/screenshots/l10n"
RES="$HERE/../app/src/main/res"
LANGS=(${LANGS:-en id es pt de zh ru ja uk tr it fr pl cs hu ro nl sv el da fi vi ko th zh-TW ar fa})
SHIMS=files/arch/root/.local/share/mise/shims
PKG=dev.omalauncher
BACKUP=cache/store-backup.tar
SIZE=1080x2400
DENSITY=420
GESTURES=com.android.internal.systemui.navbar.gestural

# Shot, theme, then its home screen's widgets in placement order (each takes the first free spot): `<name>` for simonschubert's, `<author>/<name>`, `face:<name>`, `app:<name>`,
# `stock:<file>` (the launcher's own) or `gap:<w>x<h>` (empty cells). A `shot_<name>` function below then opens the screen it shows. Ten rows fit above the recent apps.
SCENES=(
  "manga       flexoki-light     face:manga"
  "aetheria    aetheria          stock:10-today.owl stock:20-fetch.owl stock:45-terminal.owl stock:50-koi.owl"
  "redshift    redshift          analog-clock sun-and-moon gap:6x4 launches"
  "agents      tokyo-night       aikudev/dev-pet amirinanto-r37/go-limit cipriandrei10/claude-top rcrohmana/codex-quota"
  "vantablack  vantablack        aniksander/clock lava-lamp year-progress lev333-loh/reel-deck"
  "voice       kanagawa          today"
  "linux       matte-black       today"
  "store       gruvbox           today"
)

# Themes the scenes use that aren't built in, as GitHub owner/repo.
REPO_THEMES=(JJDizz1L/aetheria TheFifeDawg/omarchy-redshift-theme)
WTTR_PORT=8787

DEMO_SHOTS=(agents)
RECENT=(l:agent-claude l:agent-grok l:agent-agy l:agent-hermes l:agent-codex l:agent-opencode l:foot)
adb wait-for-device
user=$(adb shell am get-current-user | tr -d '\r')
DATA=/data/user/$user/$PKG

# Files from the Mac come in through /data/local/tmp.
app() { adb shell "run-as $PKG --user $user sh -c 'cd $DATA && $*'"; }

standins=()
for r in "${RECENT[@]}"; do
  case $r in l:agent-hermes) f=files/arch/root/.hermes/hermes-agent/.hermes-bootstrap-complete ;; l:agent-*) f=$SHIMS/${r#l:agent-} ;; *) continue ;; esac
  if ! app "test -L $f || test -e $f"; then standins+=("$f"); fi
done

if { [ $# = 0 ] || [[ " $* " == *" agents "* ]]; } && ! app "test -e files/arch/usr/bin/python3"; then
  echo "the agents shot needs python in the launcher's Linux: pacman -S python" >&2
  exit 1
fi

adb shell am force-stop $PKG
app "tar cf $BACKUP \$(ls -d files/widgets files/voice files/style files/home shared_prefs 2>/dev/null)"
restore() {
  [ -z "${demo_on:-}" ] || guest_demo off
  [ -z "${mock:-}" ] || kill "$mock" 2>/dev/null || true
  adb shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null
  adb shell wm size reset
  adb shell wm density reset
  case ${nav:-} in "") ;; none) adb shell cmd overlay disable $GESTURES ;; *) adb shell cmd overlay enable-exclusive --category "$nav" ;; esac
  [ -z "${stay:-}" ] || adb shell settings put global stay_on_while_plugged_in "$stay"
  adb shell settings delete secure stylus_handwriting_enabled >/dev/null
  if [ "${clock:-null}" = null ]; then adb shell settings --user "$user" delete system time_12_24 >/dev/null; else adb shell settings --user "$user" put system time_12_24 "$clock"; fi
  adb shell am force-stop $PKG
  app "if [ -L $SHIMS/.claude-store ] || [ -e $SHIMS/.claude-store ]; then mv $SHIMS/.claude-store $SHIMS/claude; fi"
  for f in "${standins[@]}"; do app "rm -f $f"; done
  adb reverse --remove tcp:$WTTR_PORT 2>/dev/null || true
  app "rm -rf files/widgets/*.owl files/widgets/.store-ff.sh files/voice files/style files/home shared_prefs/app_usage.xml cache/store-lang.sh && tar xf $BACKUP && rm $BACKUP"
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.MainActivity >/dev/null
  echo "restored the launcher's widgets and theme"
}
trap restore EXIT

stay=$(adb shell settings get global stay_on_while_plugged_in | tr -d '\r')
adb shell settings put global stay_on_while_plugged_in 7
adb shell wm size $SIZE
adb shell wm density $DENSITY
nav=$(adb shell cmd overlay list | sed -n 's/^\[x\] \(com.android.internal.systemui.navbar.[a-z]*\)$/\1/p' | tr -d '\r')
case $nav in "") nav=none ;; $GESTURES) nav= ;; esac
adb shell cmd overlay enable-exclusive --category $GESTURES
adb shell settings put global sysui_demo_allowed 1
# Otherwise Gboard can open its stylus tutorial over the drawer's keyboard.
adb shell settings put secure stylus_handwriting_enabled 0
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
# The real time on a 24-hour clock, so the status bar agrees with clock widgets and faces.
clock=$(adb shell settings --user "$user" get system time_12_24 | tr -d '\r')
adb shell settings --user "$user" put system time_12_24 24
demo exit
demo enter
# Sent again before each capture: System UI can drop the Wi-Fi icon during the run.
status_bar() {
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
  demo clock -e hhmm "$(date +%H%M)"
  demo battery -e level 100 -e plugged false
  demo network -e wifi show -e level 4 -e fully true
  demo network -e mobile hide
  demo notifications -e visible false
}
status_bar
# The manga face reads the newest notification.
adb shell cmd notification allow_listener $PKG/$PKG.widgets.runtime.MediaListener "$user"
adb shell pm grant --user "$user" $PKG android.permission.RECORD_AUDIO
for f in "${standins[@]}"; do app "mkdir -p \$(dirname $f) && touch $f"; done

wait_for() {
  local secs=$1
  shift
  for _ in $(seq "$secs"); do
    adb shell "${@//run-as $PKG/run-as $PKG --user $user}" >/dev/null 2>&1 && return 0
    sleep 1
  done
  return 1
}

install() {
  local f
  f=$(mktemp)
  if [ "${WTTR:-}" = live ]; then cp "$1" "$f"; else sed "s#https://wttr.in/#http://127.0.0.1:$WTTR_PORT/#g; s#https://hn.algolia.com/#http://127.0.0.1:$WTTR_PORT/hn/#g" "$1" >"$f"; fi
  adb push "$f" /data/local/tmp/store.owl >/dev/null 2>&1
  rm "$f"
  app "cp /data/local/tmp/store.owl files/widgets/.$2 && mv files/widgets/.$2 files/widgets/$2"
}

put() {
  adb push "$1" /data/local/tmp/store-put >/dev/null 2>&1
  app "cp /data/local/tmp/store-put $2"
}

str() {
  local dir=values
  case $L in en) ;; id) dir=values-in ;; zh-TW) dir=values-b+zh+Hant ;; *) dir=values-$L ;; esac
  grep -h "name=\"$1\"" "$RES/$dir"/strings_*.xml "$HERE/../core/src/main/res/$dir"/strings_*.xml | head -1 | sed -E 's/.*">(.*)<\/string>.*/\1/; s/\\(.)/\1/g'
}

language() {
  local f
  f=$(mktemp)
  printf '%s\n' 'f=shared_prefs/launcher.xml' "sed -i '/name=\"language\"/d' \$f" "sed -i 's#<map>#<map><string name=\"language\">$1</string>#' \$f" >"$f"
  put "$f" cache/store-lang.sh
  rm "$f"
  app "sh cache/store-lang.sh"
}

# Installs GitHub theme $1 (owner/repo) as the launcher does: its top-level files and backgrounds, and where it
# came from, in the user's themes under the repo's name without omarchy- and -theme.
repo_theme() {
  local name tmp
  name=${1#*/}
  name=${name#omarchy-}
  name=${name%-theme}
  tmp=$(mktemp -d)
  mkdir "$tmp/$name"
  curl -fsSL "https://codeload.github.com/$1/tar.gz/HEAD" | tar xz -C "$tmp/$name" --strip-components=1
  find "$tmp/$name" -mindepth 1 -maxdepth 1 -type d ! -name backgrounds -exec rm -rf {} +
  find "$tmp/$name/backgrounds" -mindepth 1 -type d -exec rm -rf {} + 2>/dev/null || true
  echo "https://github.com/$1" >"$tmp/$name/.omalauncher-source"
  adb shell rm -rf /data/local/tmp/store-theme
  adb push "$tmp/$name" /data/local/tmp/store-theme >/dev/null 2>&1
  adb shell chmod -R a+rX /data/local/tmp/store-theme
  rm -rf "$tmp"
  app "rm -rf files/themes/$name && mkdir -p files/themes && cp -r /data/local/tmp/store-theme files/themes/$name"
  adb shell rm -rf /data/local/tmp/store-theme
}

usage() {
  local xml now i keys=("$@")
  xml=$(mktemp)
  now=$(($(date +%s) * 1000))
  {
    echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>"
    echo "<map>"
    for i in "${!keys[@]}"; do echo "    <string name=\"${keys[$i]}\">1.0,$((now - i * 1000))</string>"; done
    echo "</map>"
  } >"$xml"
  adb push "$xml" /data/local/tmp/store-usage.xml >/dev/null
  rm "$xml"
  app "cp /data/local/tmp/store-usage.xml shared_prefs/app_usage.xml"
}

tap_text() {
  local xml bounds
  xml=$(adb exec-out uiautomator dump /dev/tty 2>/dev/null)
  bounds=$(grep -o "<node[^>]*\(text\|content-desc\)=\"$1\"[^>]*>" <<<"$xml" | head -1 | grep -o 'bounds="[^"]*"' || true)
  [ -n "$bounds" ] || { echo "no \"$1\" on screen" >&2; return 1; }
  read -r x1 y1 x2 y2 <<<"$(tr -c '0-9' ' ' <<<"$bounds")"
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}

guest_demo() {
  local f
  f=$(mktemp)
  printf 'bash ~/.config/omalauncher/widgets/.demo.sh %s; touch ~/.config/omalauncher/widgets/.demo.done\n' "$1" >"$f"
  put "$HERE/store-previews-demo.sh" files/widgets/.demo.sh
  put "$f" files/widgets/.demo-run.sh
  rm "$f"
  [ "$1" != on ] || app "ls -A files/arch/root > cache/store-home-before"
  app "rm -f files/widgets/.demo.done"
  adb shell am start -n $PKG/.MainActivity --es exec "'bash .config/omalauncher/widgets/.demo-run.sh'" >/dev/null
  wait_for 120 "run-as $PKG test -f $DATA/files/widgets/.demo.done" || echo "demo $1 didn't finish" >&2
  app "rm -f files/widgets/.demo.sh files/widgets/.demo-run.sh files/widgets/.demo.done"
  [ "$1" != off ] || app "cd files/arch/root && for d in .claude .gemini .grok Projects projects; do grep -qx \$d ../../../cache/store-home-before || rm -rf \$d; done; rm ../../../cache/store-home-before"
  if [ "$1" = on ]; then demo_on=1; else demo_on=; fi
}

w=${SIZE%x*}
h=${SIZE#*x}
right_to_left() { [ "$L" = ar ] || [ "$L" = fa ]; }
swipe_right() { adb shell input swipe $((w / 5)) $((h / 2)) $((w * 4 / 5)) $((h / 2)) 300; }

long_press_home() { adb shell input swipe $((w * 3 / 4)) $((h / 2)) $((w * 3 / 4)) $((h / 2)) 900; sleep 2; }

on_screen() { grep -qF "$1" <<<"$(adb exec-out uiautomator dump /dev/tty 2>/dev/null)"; }

note_tag=
hide_note() {
  local key
  key=$(adb shell cmd notification list | tr -d '\r' | grep -F "|$note_tag|" | head -1)
  [ -z "$key" ] || adb shell "cmd notification snooze --for 86400000 '$key'" >/dev/null
  note_tag=
}

shot_manga() {
  local note title
  note=$(cat "$L10N/notification-$L.txt")
  title=${note%%|*}
  note_tag=store-$L-$(date +%s)
  adb shell cmd notification post -u "$user" -t "'$title'" "$note_tag" "'${note#*|}'" >/dev/null
  for _ in $(seq 6); do
    adb shell input keyevent HOME
    sleep 2
    on_screen "text=\"$title\"" && return
    swipe_right
    sleep 2
    on_screen "text=\"$title\"" && return
  done
  echo "manga: the face with its notification didn't come up" >&2
}
shot_voice() {
  local f
  app "[ -L $SHIMS/.claude-store ] || [ -e $SHIMS/.claude-store ] || mv $SHIMS/claude $SHIMS/.claude-store"
  f=$(mktemp)
  printf '#!/bin/sh\nexec cat >/dev/null\n' >"$f"
  put "$f" "$SHIMS/claude"
  app "chmod 755 $SHIMS/claude && rm -rf files/voice && mkdir files/voice"
  printf '{"agent":"claude","approveAll":false,"typing":false,"language":"en"}' >"$f"
  put "$f" files/voice/settings.json
  printf '{"id":"store-shot","at":%s}' "$(($(date +%s) * 1000))" >"$f"
  put "$f" files/voice/previous-session-claude.json
  rm "$f"
  put "$L10N/voice-$L.json" files/voice/previous-transcript-claude.json
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.MainActivity >/dev/null
  for _ in $(seq 20); do on_screen 'text="claude' && break; sleep 1; done
  # The prompt bar's voice button, at its end.
  local x=$((w - 75))
  if right_to_left; then x=75; fi
  adb shell input tap $x $((h - 105))
  # A fresh Voice can take a while to know the agents, and offer to resume.
  for _ in $(seq 15); do tap_text "$(str voice_resume)" 2>/dev/null && break; sleep 1; done
  sleep 3
  ! on_screen "$(str prompt_speech_language)" || echo "voice: the speech error is on screen" >&2
  # The orb: listening, lit. A phone's microphone would hear the room, so there it stays asleep.
  if [ "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1 ]; then
    adb shell input tap $((w / 2)) $((h * 32 / 100))
    sleep 2
  fi
}
# The store's games: colourful previews (fun has sip, which Simon doesn't want shown).
shot_store() {
  long_press_home
  tap_text "$(str home_browse_store)"
  sleep 4
  # The category row scrolls sideways; games is near its end.
  local from=$((w * 5 / 6)) to=$((w / 10))
  if right_to_left; then from=$((w / 6)) to=$((w * 9 / 10)); fi
  for _ in 1 2 3; do
    adb shell input swipe $from $((h * 28 / 100)) $to $((h * 28 / 100)) 400
    sleep 2
    tap_text "games [0-9]*" 2>/dev/null && break
  done
  sleep 10
}
# A terminal with fastfetch and Omarchy's logo, without the host and hardware lines that give the emulator away.
shot_linux() {
  local ff
  ff=$(mktemp)
  printf '%s\n' clear 'fastfetch -c none --logo-type file --logo ~/.config/omarchy/branding/about.txt --logo-color-1 green --logo-position top -s os:uptime:packages:shell:terminal:memory:break:colors' 'exec bash' >"$ff"
  wait_for 60 "run-as $PKG grep -q background=121212 $DATA/files/arch/root/.local/state/omarchy/current/theme/foot.ini" || echo "linux: matte-black didn't reach the guest" >&2
  adb push "$ff" /data/local/tmp/store-ff.sh >/dev/null
  rm "$ff"
  app "cp /data/local/tmp/store-ff.sh files/widgets/.store-ff.sh"
  adb shell am start -n $PKG/.MainActivity --es exec "'foot bash /root/.config/omalauncher/widgets/.store-ff.sh'" >/dev/null
  sleep 10
}

if [ "${WTTR:-}" != live ]; then
  python3 -I "$HERE/../store/screenshots/wttr-mock.py" $WTTR_PORT &
  mock=$!
  adb reverse tcp:$WTTR_PORT tcp:$WTTR_PORT >/dev/null
fi
for r in "${REPO_THEMES[@]}"; do repo_theme "$r"; done

for L in "${LANGS[@]}"; do
OUT="$RAW/$L"
mkdir -p "$OUT"
adb shell am force-stop $PKG
language "$L"
n=0
for scene in "${SCENES[@]}"; do
  n=$((n + 1))
  read -r shot theme widgets <<<"$scene"
  if [ $# -gt 0 ] && [[ " $* " != *" $shot "* ]]; then continue; fi
  adb shell am force-stop $PKG
  # The stock panels stay, or the style screen says the recent apps strip was removed.
  app "for f in files/widgets/*.owl; do case \${f##*/} in drawer.owl|keybar.owl|strip.owl|controls.owl|wallpaper-*.owl) ;; *) rm -f \$f ;; esac; done; rm -f shared_prefs/widget_grid.xml shared_prefs/shortcuts.xml"
  usage "${RECENT[@]}"
  adb shell am start -n $PKG/.MainActivity --es theme "$theme" >/dev/null
  sleep 3
  if [[ " ${DEMO_SHOTS[*]} " == *" $shot "* ]]; then guest_demo on; fi
  # One at a time, each once the one before has its spot: the launcher places tiles as they load, so adding them
  # all at once mixes up the order.
  for item in $widgets; do
    if [[ $item == app:* ]]; then
      a=${item#app:}
      install "$STORE/apps/simonschubert/$a/app.owl" "market-app-simonschubert-$a.owl"
      continue
    elif [[ $item == face:* ]]; then
      # A face keeps no cell; it takes the empty page left of page 1.
      f=${item#face:}
      install "$STORE/faces/simonschubert/$f/face.owl" "$f.owl"
      wait_for 30 "run-as $PKG grep -q 'result ok' $DATA/files/widgets/.check/$f.owl.txt" || echo "$shot: $f didn't compile" >&2
      continue
    elif [[ $item == stock:* ]]; then
      item=${item#stock:}
      install "$HERE/../app/src/main/assets/widgets/$item" "$item"
    elif [[ $item == gap:* ]]; then
      g=$(mktemp)
      printf 'widget "gap" {\n  size: %s\n  meta { owl: 2 }\n  Text { text: "" }\n}\n' "${item#gap:}" >"$g"
      item=store-gap.owl
      install "$g" "$item"
      rm "$g"
    else
      [[ $item == */* ]] || item=simonschubert/$item
      install "$STORE/widgets/$item/widget.owl" "${item#*/}.owl"
      item=${item#*/}.owl
    fi
    wait_for 20 "run-as $PKG grep -q $item $DATA/shared_prefs/widget_grid.xml" || echo "$shot: $item got no spot" >&2
  done
  app "rm -f files/widgets/store-gap.owl"
  sleep "${WAIT:-12}"
  # Away from home and back, so the recent apps strip starts at its first app: it keeps the first icon it showed
  # in view while the rest load in, and Android's apps load before Linux's.
  adb shell am start -a android.settings.SETTINGS >/dev/null
  sleep 2
  adb shell input keyevent KEYCODE_HOME
  sleep 2
  if declare -F "shot_$shot" >/dev/null; then "shot_$shot"; fi
  status_bar
  sleep 2
  adb exec-out screencap -p >"$OUT/$(printf %d $n)-$shot.png"
  echo "$OUT/$n-$shot.png"
  [ -z "$note_tag" ] || hide_note
  [ -z "${demo_on:-}" ] || guest_demo off
done
done
