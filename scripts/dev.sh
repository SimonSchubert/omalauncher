#!/usr/bin/env bash
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
PKG=dev.omalauncher

usage() {
  cat >&2 <<'EOF'
scripts/dev.sh: the debug build on a device, in one call each.

  serial                    the device the other commands use, and why
  install                   build and install the foss debug build (never uninstalls)
  open                      bring the launcher to the front
  exec '<cmd>' [seconds]    run a guest command (debug build, Linux installed), print its
                            output, exit with its exit code; waits 60 s by default
  shot [name] [options]     screenshot, waits until the screen stops changing (up to 5 s),
                            prints the PNG's path
      --scale N             percent of full size, default 50
      --crop WxH+X+Y        crop first, in full-size pixels
      --now                 don't wait for the screen to settle
      --out DIR             default $DEV_OUT, else ${TMPDIR:-/tmp}/omalauncher-dev

The device: $ANDROID_SERIAL if set, else the only one `adb devices` lists. With several,
set ANDROID_SERIAL. Cuttlefish: ~/cuttlefish/README.md.
EOF
  exit 2
}

pick_serial() {
  if [ -n "${ANDROID_SERIAL:-}" ]; then
    echo "$ANDROID_SERIAL"
    return
  fi
  mapfile -t devices < <(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')
  case ${#devices[@]} in
    1) echo "${devices[0]}" ;;
    0)
      echo "no device in adb devices. Is Cuttlefish running (podcvd fleet)? See ~/cuttlefish/README.md." >&2
      exit 1
      ;;
    *)
      echo "several devices, set ANDROID_SERIAL to one of: ${devices[*]}" >&2
      exit 1
      ;;
  esac
}

remote_quote() {
  printf "'%s'" "${1//\'/\'\\\'\'}"
}

cmd_serial() {
  if [ -n "${ANDROID_SERIAL:-}" ]; then
    echo "$ANDROID_SERIAL (from ANDROID_SERIAL)"
  else
    echo "$(pick_serial) (the only device)"
  fi
}

cmd_install() {
  ANDROID_SERIAL="$(pick_serial)" "$HERE/../gradlew" -q -p "$HERE/.." :app:installFossDebug
}

cmd_open() {
  adb -s "$(pick_serial)" shell am start -n $PKG/.MainActivity >/dev/null
}

cmd_exec() {
  [ $# -ge 1 ] || usage
  local command wait="${2:-60}" serial since
  command="sh -c $(remote_quote "$1")"
  serial="$(pick_serial)"
  if ! adb -s "$serial" shell run-as $PKG test -d files/arch/usr 2>/dev/null; then
    echo "Linux isn't installed on $serial (or this isn't a debug build): nothing started" >&2
    return 1
  fi
  since="$(adb -s "$serial" shell "date '+%m-%d %H:%M:%S.000'")"
  adb -s "$serial" shell am start -n $PKG/.MainActivity --es exec "$(remote_quote "$command")" >/dev/null
  COMMAND="$command" SERIAL="$serial" SINCE="$since" WAIT="$wait" python3 -I -c '
import os, re, subprocess, sys, threading
command = os.environ["COMMAND"]
prefix = "[" + command[:24] + "] "
logcat = subprocess.Popen(["adb", "-s", os.environ["SERIAL"], "logcat", "-v", "raw", "-T", os.environ["SINCE"], "-s", "runtime:I"],
                          stdout=subprocess.PIPE, text=True, errors="replace")
deadline = threading.Timer(float(os.environ["WAIT"]), logcat.kill)
deadline.daemon = True
deadline.start()
started = False
code = None
for line in logcat.stdout:
    line = line.rstrip("\n")
    if not started:
        started = line == "launch: " + command
        continue
    if line.startswith(prefix):
        print(line[len(prefix):], flush=True)
    elif line.startswith("exited ") and line.split(": ", 1)[-1].rsplit(", ", 1)[0] == command:
        code = int(re.match(r"exited (-?\d+)", line).group(1)) & 255
        break
logcat.kill()
sys.exit(code if code is not None else 124 if started else 125)
' || {
    code=$?
    case $code in
      124) echo "no exit within ${wait}s; it may still be running (scripts/dev.sh exec '<cmd>' <seconds>)" >&2 ;;
      125) echo "it didn't start within ${wait}s: a release build, Linux not installed, or the device locked" >&2 ;;
    esac
    return $code
  }
}

screen_hash() {
  adb -s "$1" exec-out screencap | md5sum | cut -d' ' -f1
}

cmd_shot() {
  local name=shot scale=50 crop="" wait=1 out="${DEV_OUT:-${TMPDIR:-/tmp}/omalauncher-dev}"
  if [ $# -gt 0 ] && [ "${1#--}" = "$1" ]; then
    name="$1"
    shift
  fi
  while [ $# -gt 0 ]; do
    case "$1" in
      --scale) scale="$2"; shift 2 ;;
      --crop) crop="$2"; shift 2 ;;
      --now) wait=0; shift ;;
      --out) out="$2"; shift 2 ;;
      *) usage ;;
    esac
  done
  local serial file previous current tries=0
  serial="$(pick_serial)"
  mkdir -p "$out"
  file="$out/$name.png"
  if [ $wait = 1 ]; then
    previous="$(screen_hash "$serial")"
    while [ $tries -lt 10 ]; do
      sleep 0.5
      current="$(screen_hash "$serial")"
      [ "$current" = "$previous" ] && break
      previous="$current"
      tries=$((tries + 1))
    done
  fi
  adb -s "$serial" exec-out screencap -p >"$file"
  local args=()
  [ -n "$crop" ] && args+=(-crop "$crop" +repage)
  [ "$scale" != 100 ] && args+=(-resize "$scale%")
  if [ ${#args[@]} -gt 0 ]; then
    if command -v magick >/dev/null; then
      magick "$file" "${args[@]}" "$file"
    else
      echo "ImageMagick (magick) isn't installed: full size, uncropped" >&2
    fi
  fi
  echo "$file"
}

[ $# -ge 1 ] || usage
sub="$1"
shift
case "$sub" in
  serial) cmd_serial ;;
  install) cmd_install ;;
  open) cmd_open ;;
  exec) cmd_exec "$@" ;;
  shot) cmd_shot "$@" ;;
  *) usage ;;
esac
