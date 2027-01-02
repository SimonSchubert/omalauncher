#!/bin/bash
# omalauncher: the phone's location, calendar, AirPods, battery, sensors and steps as JSON,
# notifications and Android's share sheet, the phone folders the user let
# Linux reach, and the screen, for agents and scripts (see PhoneBridge.kt). Only what the launcher was already allowed; nothing here
# asks for a permission. Drops a request into the launcher's inbox and waits.
# /usr/local/bin/phone, its name until 0.20, runs this too.
set -u
inbox=${OMALAUNCHER_INBOX:-/run/user/0/phone}

usage() {
  local out=2 code=2
  [ "${1-}" = help ] && out=1 code=0
  cat >&$out <<USAGE
usage: omalauncher location       {lat, lon, accuracy (metres), time}, approximate
       omalauncher calendar [days]
                                  the events still to come from today on, 14 days
                                  unless given (at most 366): [{id, eventId,
                                  title, start, end, allDay, calendar, color,
                                  location}]
       omalauncher airpods        the connected AirPods: batteries, mode, settings
       omalauncher airpods <control> [value]
                                  off, anc, transparency, adaptive, next;
                                  conversation, oneBud, earDetection [on|off];
                                  adaptiveLevel <0-100>
       omalauncher battery        {level, charging, status, plugged, saver,
                                  temp, voltage, health, technology, cycles}
       omalauncher environment    {pressure (hPa), altitude (m, from the
                                  pressure), light (lux), temp (°C), humidity
                                  (%)}, null where the phone has no such sensor
       omalauncher steps          {today, since}: the steps walked today, counted
                                  from since, in Unix seconds (midnight, or when
                                  the launcher started counting that day)
       omalauncher modes          {dnd, dndAllows (all, priority, alarms, none),
                                  saver, ringer (normal, vibrate, silent), torch,
                                  torchLevel, airplane, wifi, bluetooth,
                                  location, rotate, dark, brightness (%),
                                  autoBrightness}
       omalauncher dnd on|off|priority|alarms|none
                                  Do Not Disturb: on is as it was last on, the
                                  others say what still gets through; prints
                                  nothing. Needs notification access
       omalauncher torch on|off|<1-100>
                                  the torch, a number its brightness in percent
                                  where the phone can dim it; prints nothing
       omalauncher volume         {level (%), muted, steps, ring, notification,
                                  alarm: {level, muted, steps}, output: {type,
                                  name, battery}}; level is the media volume
       omalauncher volume <0-100>|up|down|mute|unmute [media|ring|notification|alarm]
                                  sets one (media unless given) and prints them
                                  again; Do Not Disturb holds the ring volume
       omalauncher media          what's playing: {playing, title, artist, album,
                                  app, package, position, duration (seconds),
                                  canSeek, speed, actions: [{id, title}]}, only
                                  {playing: false} with no player. Needs
                                  notification access
       omalauncher media play|pause|toggle|next|previous|open
       omalauncher media seek <seconds> | speed <factor> | action <id>
                                  controls that player; open brings its app up;
                                  each prints nothing
       omalauncher alarm          the next alarm: {set, time (Unix seconds), app}
       omalauncher sms            the text threads, newest first: [{id, address,
                                  name, text, time, outgoing, unread, count}]
       omalauncher sms thread <id>
                                  its texts, newest first: [{id, address, name,
                                  text, time, outgoing, failed, read}]
       omalauncher sms send <number> <text>
                                  sends a text; prints nothing once it went out.
                                  The user is asked first, as for the messaging
                                  app with screen
       omalauncher sms write <number> [text]
                                  opens the messaging app with it, for the user
                                  to send; works in every launcher
       omalauncher calls          the last calls, newest first: [{id, app,
                                  package, direction, name, number, video, start,
                                  duration (seconds), voip}]
       omalauncher calls call <number>
                                  starts a call; the user is asked first, as for
                                  the phone app with screen
       omalauncher calls dial <number>
                                  opens the phone app with the number, for the
                                  user to call
       omalauncher contacts [name]
                                  the contacts with a phone number, those whose
                                  name has it: [{name, numbers, starred}]
       omalauncher notify <title> [text]
                                  a notification on the phone (tapped, it opens
                                  the home screen); prints nothing
       omalauncher share <file>...
                                  Android's share sheet for the files, for the
                                  user to pick an app; prints nothing
       omalauncher folders        the phone folders you can reach: [{name}]; the
                                  user adds them in the launcher's settings
                                  (permissions)
       omalauncher ls [folder[/path]]
                                  what's in one: [{name, dir, size, modified}]
       omalauncher get <folder/path>... <dest>
                                  copies phone files or folders into Linux, as
                                  cp -r does; prints the paths written
       omalauncher put <file>... <folder[/path]>
                                  copies Linux files or folders into a phone
                                  folder, as cp -r does, leaving out links inside
                                  a folder; prints the paths written
       omalauncher pick [dir]     Android's file picker, for the user to choose
                                  files from anywhere on the phone (Download
                                  too); copies them into dir (~/Downloads) and
                                  prints their paths
       omalauncher devices        the connected devices (other phones, Omarchy
                                  computers), both ways: [{id, name, follows,
                                  theme, background, widgets}]; follows is "this
                                  phone" or "it". widgets: the synced ones
       omalauncher devices sync <device> theme|background on|off
       omalauncher devices sync <device> widget <name> on|off
                                  what syncs with one (by name or id); prints
                                  the list again
       omalauncher devices disconnect <device>
       omalauncher devices connect
                                  shows a code on the phone's screen for the
                                  user to scan with the other device, which asks
                                  them; the user confirms there, not you
       omalauncher screen         what's on the screen now: {app, label, width,
                                  height, keyboard, nodes: [{id, role, text,
                                  desc, label, state, res, bounds: [left, top,
                                  right, bottom], click, edit, scroll, checked,
                                  selected, focused, disabled, range: [min, max,
                                  now]}]}, a line per node; label is what a
                                  field is called, text what's in it; cut: true
                                  when there was more than it lists
       omalauncher screen shot [file]
                                  a PNG of the screen (in /tmp unless given):
                                  {path, width, height}
       omalauncher screen open <app|link>
                                  starts an Android or Linux app by its name,
                                  package or id, or opens a link (https:, tel:, geo:, mailto:...)
       omalauncher screen tap <id> | <x> <y> | <text> | text <text>
                                  taps a node of the last \`omalauncher screen\`,
                                  a point in pixels, or the node with that text;
                                  a number alone is an id, so a button that says
                                  7 is: tap text 7
       omalauncher screen hold <id> | <x> <y> | <text> | text <text>
                                  the same, held down (a long press)
       omalauncher screen scroll up|down|left|right [id]
                                  scrolls the list a node is in, or the
                                  screen's biggest (down shows what's below)
       omalauncher screen scroll to <text>
                                  until a node says it, down to the list's end
                                  and then up: prints that node
       omalauncher screen swipe <x1> <y1> <x2> <y2> [ms]
                                  a finger from one point to the other
                                  (300 ms unless given)
       omalauncher screen zoom in|out [<x> <y>]
                                  two fingers around a point, or the middle of
                                  the screen
       omalauncher screen set <id> | <text> <value>
                                  moves a slider (a node with a range)
       omalauncher screen type [<id> | <label>] <text>
                                  types at the cursor of the field with the
                                  focus, or the one named, like the keyboard
       omalauncher screen fill [<id> | <label>] <text>
                                  replaces that field's whole text
       omalauncher screen key <key>
                                  enter, tab, backspace, delete, escape, space,
                                  up, down, left, right, home, end, pageup,
                                  pagedown, selectall, copy, cut or paste in
                                  that field (enter needs Android 11, the
                                  others 13)
       omalauncher screen wait <text> [seconds]
                                  until a node with that text shows (10 s
                                  unless given, at most 90): prints that node
       omalauncher screen back | home | recents
                                  Android's back, home and recent apps
       omalauncher screen notifications | quick
                                  pulls down the notifications or the quick
                                  settings; back closes them
                                  acting in an app (tap, hold, scroll, swipe,
                                  zoom, set, type, fill, key) asks the user once for each
                                  app; all of screen needs the launcher from
                                  GitHub or F-Droid, with "screen lock and
                                  agents" on in its settings (permissions).
                                  Each prints nothing once the screen has
                                  settled
       omalauncher-sync call <request>...
                                  a request to a device this phone follows, as
                                  JSON (omalauncher-sync --help lists them)
       omalauncher version        {version, versionCode, commands}

Words that start with - are kept for options; put -- before one meant as
a title, text or file (omalauncher notify -- "-5 degrees out").
/sdcard holds only files Linux put there itself (any in Download and
Documents, pictures in Pictures); the rest of the phone's files are reached
through the folders.
With "all files" on in the launcher's settings (permissions; only in the
launcher from GitHub or F-Droid), /sdcard holds all of them.
Times are Unix seconds. Prints JSON and exits 0, or says why not on stderr:
  1  nothing to say (no fix yet, no AirPods connected, no such file...)
  2  wrong arguments
  3  the launcher isn't allowed it: a widget showing it asks, or Android's
     settings for the app (notifications: the launcher's settings, permissions;
     a phone folder: the launcher's settings, permissions); or the user said no
  4  the launcher isn't running or didn't answer

Other commands of the launcher's: owl-check and owl-send (home-screen widgets),
omarchy-edit <file> (its editor), omarchy-files [folder] (its file manager),
omaterminal (a terminal window), omarchy-voice (the voice screen) and xdg-open
<link> (Android's browser). ~/.config/omalauncher/AGENTS.md explains it all.
USAGE
  exit $code
}

# The launcher doesn't know where this runs: Linux paths go to it as absolute ones.
absolute() {
  case $1 in
    /*) printf '%s' "$1" ;;
    *) printf '%s' "$PWD/$1" ;;
  esac
}

[ $# -ge 1 ] || usage
case $1 in
  -h | --help | help) usage help ;;
  --version) set -- version ;;
esac
# No command has options yet: one given is refused, so adding some later breaks no script.
cmd=$1
shift
words=()
while [ $# -gt 0 ]; do
  case $1 in
    --)
      shift
      words+=("$@")
      break
      ;;
    -h | --help) usage help ;;
    -?*)
      echo "omalauncher: $cmd has no option $1 (put -- before a word that starts with -)" >&2
      exit 2
      ;;
    *) words+=("$1") ;;
  esac
  shift
done
set -- "$cmd" ${words[@]+"${words[@]}"}
case $1 in
  location | battery | environment | steps | version | folders | modes | alarm) [ $# -eq 1 ] || usage ;;
  dnd | torch) [ $# -eq 2 ] || usage ;;
  volume | media) [ $# -le 3 ] || usage ;;
  sms | calls) [ $# -le 4 ] || usage ;;
  contacts) [ $# -le 2 ] || usage ;;
  ls) [ $# -le 2 ] || usage ;;
  calendar) [ $# -le 2 ] || usage ;;
  airpods) [ $# -le 3 ] || usage ;;
  notify) [ $# -ge 2 ] && [ $# -le 3 ] && [ -n "$2" ] || usage ;;
  share)
    [ $# -ge 2 ] || usage
    args=(share)
    for f in "${@:2}"; do
      if [ ! -f "$f" ]; then
        echo "omalauncher: share: $f isn't a file" >&2
        exit 2
      fi
      args+=("$(absolute "$f")")
    done
    set -- "${args[@]}"
    ;;
  get)
    [ $# -ge 3 ] || usage
    set -- "${@:1:$#-1}" "$(absolute "${!#}")"
    ;;
  put)
    [ $# -ge 3 ] || usage
    args=(put)
    for f in "${@:2:$#-2}"; do
      if [ ! -e "$f" ]; then
        echo "omalauncher: put: no $f" >&2
        exit 2
      fi
      args+=("$(absolute "$f")")
    done
    set -- "${args[@]}" "${!#}"
    ;;
  pick)
    [ $# -le 2 ] || usage
    [ $# -eq 1 ] || set -- pick "$(absolute "$2")"
    ;;
  devices) [ $# -le 5 ] || usage ;;
  screen)
    [ "${2-}" != shot ] || [ $# -ne 3 ] || set -- screen shot "$(absolute "$3")"
    ;;
  # A linked computer's request, from omalauncher-link (ComputerLink.kt); not for agents, so not in the usage.
  link) [ $# -ge 3 ] || usage ;;
  *) usage ;;
esac
if [ ! -d "$inbox" ]; then
  echo "omalauncher: the launcher isn't listening; is it running?" >&2
  exit 4
fi

# bash's own sleep and rm, where it has them, rather than starting them as
# programs: each start is slow under proot.
fast=
enable -f /usr/lib/bash/sleep sleep 2>/dev/null && fast=1
enable -f /usr/lib/bash/rm rm 2>/dev/null

id="${EPOCHREALTIME/./}-$$"
# Each ended by a NUL: a notification's text can span lines. Written in place, not
# moved there: the launcher reads it once it's closed.
printf '%s\0' "$@" >"$inbox/$id.req"

# The launcher says it has the request (.ack) at once; then it is only slow (AirPods
# can take a while to link up).
acked=
ms=0
while :; do
  if [ -f "$inbox/$id.done" ]; then
    reply=
    IFS= read -r -d '' reply <"$inbox/$id.done"
    reply=${reply%$'\n'}
    rm -f "$inbox/$id.done" "$inbox/$id.ack"
    case ${reply%%$'\n'*} in
      ok)
        [ "$reply" = ok ] || printf '%s\n' "${reply#*$'\n'}"
        exit 0
        ;;
      usage:*) code=2 ;;
      denied:*) code=3 ;;
      *) code=1 ;;
    esac
    echo "omalauncher: ${reply#*: }" >&2
    exit $code
  fi
  [ -n "$acked" ] || [ ! -f "$inbox/$id.ack" ] || acked=$ms
  if [ -z "$acked" ] && ((ms >= 5000)); then
    rm -f "$inbox/$id.req"
    echo "omalauncher: the launcher didn't take the request; is it running?" >&2
    exit 4
  fi
  if [ -n "$acked" ] && ((ms - acked >= 120000)); then
    rm -f "$inbox/$id.ack"
    echo "omalauncher: the launcher took the request but didn't answer in 2 minutes" >&2
    exit 4
  fi
  if [ -n "$fast" ] && ((ms < 500)); then
    sleep 0.01
    ((ms += 10))
  else
    sleep 0.1
    ((ms += 100))
  fi
done
