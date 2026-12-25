# Handlers and actions

Part of the widget docs: README.md, one folder up, comes first, and paths here are from the widgets folder.

Handlers assign state and run actions, separated by `;` or newlines. An action whose first
value hasn't loaded yet (`…`) does nothing. After an action,
the widget that ran it refreshes its sources (not after `pressKey`, `typeText`, `latch`, `pickImages`,
`location`, `calendar`, `steps`, `speech`, `sound`, `web`, `screen` or `close`; after `run` when the command ends, and after `post`
only when it got a 2xx answer); other widgets keep their own intervals:
`onTap: { count = count + 1; run("notify-send hi") }`

Since owl 9 a handler can also choose with `if`, and name a value with `let` for the statements after it:

```owl
meta { owl: 9 }
state score = 0
state best = 0
state sound = true
onTap: {
  let gained = x > tileWidth / 2 ? 2 : 1
  score = score + gained
  if score > best {
    best = score
    if sound { sound("https://example.com/win.ogg") }
  } else if gained == 2 {
    haptic()
  }
}
Text { text: "${score} (best ${best})" }
```

Statements run in order and state writes take effect at once, so a `let` taken first keeps a value as it
was before the handler changed it: `let was = food; food = food + 1`. A `let` is seen by the statements
after it in its block (and blocks inside them), and needs a name not used for a state, source or let.

## Actions

| action | does |
|---|---|
| `terminal("btop")` | opens the command in a terminal window; `terminal(cmd, "title")` |
| `app("gtk3-demo")` | starts a graphical Linux app |
| `run("cmd")` | runs in the background (on its own shell, never retried), then refreshes this widget. It's stopped after 30 s; a process it leaves in the background (`server &`) runs on |
| `x = run("cmd")` | the same, and puts the command's output into the state `x` when it finishes |
| `androidApp("org.pkg")` | opens an Android app by package name, or by an `android.apps` key to open that copy in a work profile or clone |
| `open(r.key)` | opens an app from `android.recent` or an agent from `android.agents` by its `key` (or a session from its `sessions`, the terminal it runs in) (an `android.apps` key works too), as tapping it in the drawer would, so it counts as opened. In a trigger it works only while the app or screen is open (owl 10) |
| `appAction("pin", a.key)` | the drawer's long-press menu for an app from `android.drawer`: `pin` (add to home, on the page showing), `info` (Android's app info), `uninstall` (Android asks first; for a Linux app the launcher asks, then removes its package or program), `remove` (a shortcut, a Linux app's own desktop entry, or an owl app, whose file goes to `.removed/`), `edit` (the default agent on an owl app's file), `voice` (Voice on an owl app's file, where the user says what to change; in `actions` only while Voice has an agent to talk to and the phone can hear, owl 26), `share` (an owl app's link or QR code), `widgets` (the list of an Android app's widgets, to put one on home), `rename` (asks for the name it goes by everywhere), `timer` (settings › focus, to set an Android app's daily limit; owl 17), and `hide` and `unhide` (out of the drawer, the recent apps and search, as settings › hidden apps does). An entry the app's `actions` don't list does nothing. `appAction("pin", "launcher:store")` puts the app store on home (owl 32). The store's reviewer sees which entries a widget uses (owl 11) |
| `s = shortcuts(a.key)` | an app's shortcuts, as its long-press menu offers them (New tab, a recent chat), into the state `s` once they've loaded: a list of `{key, name, icon}`, empty for an app with none. `open(s.key)` opens one and `appAction("pin", s.key)` puts it on home (owl 11) |
| `workApps("toggle")` | pauses the work profile's apps or turns them back on, as the drawer's switch does: `pause`, `resume` or `toggle`. Android may ask for the work PIN, and only lets the default launcher (owl 11) |
| `privateSpace("toggle")` | the private space's buttons on the drawer's private tab: `lock`, `unlock` or `toggle` it (unlocking asks for its PIN or fingerprint), `install` opens the app store installing into it while it's unlocked, `settings` Android's private space settings (Android 16 on, when `d.private.settings`), and `hide` and `show` whether the drawer hides it while it's locked (Android 15 only: from 16 on Android's own setting for it counts). See Private space in docs/panels.md (owl 13) |
| `ask(text)` | opens a terminal with the default agent answering `text`, as sending it from the prompt bar does; `ask(text, "codex")` asks that installed agent. Without one installed it opens the agents settings. In a trigger it works only while the app or screen is open. The store's reviewer sees what a widget asks (owl 10) |
| `copy(text)` | copies text to the Android clipboard |
| `x = paste()` | puts the Android clipboard's text into the state `x` at once, so the statements after it see it; `""` when it holds none. Only in `onTap` or `onLongPress`, never another handler or a trigger, so a widget reads what you copied only when you ask; the store's reviewer sees that it does. Empty the state again once used, so what was copied isn't kept: a keypad's number line, `onLongPress: { clip = paste(); let copied = clip; clip = ""; digits = join(matchAll(copied, "[0-9+*#]"), "") }` (see `examples/phone.owl`) (owl 29) |
| `notify("title", "text")` | posts an Android notification (if the launcher may post them) |
| `post("https://...", body, headers)` | sends an HTTP POST from Android: a map or list `body` goes as JSON, text as it is; `headers` is a map like `http(...)`'s. `x = post(...)` puts the answer into the state `x` when it arrives (of two sent into the same state, the last one's, even if the first answers later): `{code, ok, out, err}`, with `out` parsed when it's JSON and `err` why it failed (code -1 when no answer came: offline, a timeout, a redirect it didn't follow). `method: "PUT"`, `"PATCH"` or `"DELETE"` sends that instead (owl 12), and `pin:` trusts one certificate of a server of your own (owl 17). Never retried; a null URL sends nothing. When it succeeds, the widget's sources run again. See Sending (owl 8) |
| `send(x, message)` | sends a message on the `ws(...)` source `x`'s connection: a map or list as JSON, anything else as its text. Dropped, with an error, while it isn't connected. See WebSockets (owl 17) |
| `intent("android.intent.action.VIEW", {extras}, data: "geo:0,0?q=coffee")` | starts another Android app's activity: an action, a map of extras, and any of `package:`, `component:` (`"org.app/.MainActivity"`), `data:`, `type:` and `category:`. `package:` alone opens that app, `data:` alone opens it as a link. From a trigger only while the app or the widget's screen is open. See Other apps (owl 17) |
| `broadcast("tasker.LIGHTS", {extras}, package: "org.app")` | sends an Android broadcast with that action and extras: to the app `package:` (or `component:`) names, or without one to every app listening, as Tasker's Intent Received does. See Other apps (owl 17) |
| `web("back")` | steers the file's `Browser`: `back`, `forward`, `reload` or `stop`. A file without a Browser doesn't compile with it. See docs/browser.md (owl 18) |
| `url("https://...")` | opens in the Android browser. Other links open in the app that takes them: `tel:` the dialer, `geo:` maps, `mailto:` email |
| `share(text)` | opens Android's share sheet with the text (owl 7) |
| `haptic()` | a short tap of haptic feedback, if the user has touch feedback on (owl 7). `haptic("light")`, `haptic("medium")` (the same as `haptic()`) or `haptic("strong")` picks how strong (owl 23), from Android's own touch feedback effects, so the phone's settings still decide whether it buzzes; a phone that can't vary it gives what it has. A light tick suits stepping through a list, like letters on a scroll rail. A state works too, for a setting the user picks: `haptic(feel)` (owl 23) |
| `pressKey("ctrl+c")` | presses a key in the Linux window being typed in (a terminal tile, or a Linux app's window: a terminal or a graphical app), with any modifiers latched on the key bar held too: a name, `esc`, `tab`, `enter`, `backspace`, `delete`, `insert`, `space`, `home`, `end`, `pgup`, `pgdn`, `up`, `down`, `left`, `right`, `f1`…`f12`, or a character on a US keyboard (`/`, `A`, `:`), after any of `ctrl+`, `alt+`, `shift+` and `super+`; a letter after them is the key as written on it, so `ctrl+C` is Ctrl+C, and Ctrl+Shift+C is `ctrl+shift+c`. Nothing happens while no Linux window has the keyboard, and a tap on another tile takes it from a terminal tile first: a key on home works from the key bar, or from a widget's own tile next to its `Terminal`, not from another tile or an app. Only from a touch, not in a trigger, except `on said.final` for what `android.speech` heard (the same goes for `typeText` and `latch`); the store's reviewer sees which keys. See docs/keybar.md (owl 12) |
| `typeText("git status\n")` | types the text into the same window, as the keyboard would, latched modifiers and all; `\n` is Enter (owl 12) |
| `latch("ctrl")` | holds `ctrl`, `alt` or `shift` for the next key, the key bar's or the keyboard's, or lets it go if it's held; `latch("ctrl", "locked")` holds it until set `off`, and `"once"` or `"off"` set it so. `android.modifiers` says how each is held (owl 12) |
| `pickImages()` | opens Android's photo picker, and pastes the photos picked into the same window as their paths in Linux (files in /tmp, gone with the next start), apart by spaces, which opencode and Claude Code attach as images. The window has the keyboard back after, picked or not. Needs no permission: Android hands over only what's picked. Like `pressKey`, nothing happens while no Linux window has the keyboard: it works from the key bar, or from a widget's own tile next to its `Terminal`. Only in `onTap`: in `onPress` the picker would cover the node before the finger lifts. The stock key bar's photos key (owl 15) |
| `photo = pickImage()` | opens Android's photo picker and, once a photo is picked, puts it into the state `photo`, as a value for `Image { src: photo }` or a Canvas `image(photo, ...)`. Unlike `paste()`, the state changes later, after the picker closes, so the statements after it don't see the photo yet: do what follows in `on photo first { }` (`first`, or the first photo picked into a state that was null wouldn't run it). Picking nothing leaves the state as it was. `photos = pickImages()` picks up to 20 into a list. Only in `onTap`. Needs no permission and no Linux: Android hands over only what's picked, and the launcher keeps a copy for this widget alone, a still turned upright and at most 2048 pixels on its longest side, an animated GIF or WebP as it is if under 8 MB. Keep the value in a `persist` state, or in a list in one: a copy no persisted state of the widget names is deleted a day after it was picked, and all of them go with the widget. The value is the launcher's, not a path, and means nothing on another phone. One state with many photos: remember which one a tap was for, then put the photo there, `onTap: { at = i; picked = pickImage() }` and `on picked first { photos = set(photos, at, value) }` (see `examples/photo-panels.owl`) (owl 31) |
| `speech("toggle")` | dictation, read with `source said = android.speech` (see docs/android.md): `start` turns the microphone on, `stop` ends it and puts all that was heard in `said.final`, `toggle` does whichever fits, for one mic button, and `cancel` ends it and forgets what was heard. It gives nothing back: `x = speech(...)` doesn't compile, and neither does `speech(...)` without the source. Starting only in `onTap`: the first one asks for the microphone, over the node before the finger lifts in `onPress`, and never from a trigger. `stop` and `cancel` work anywhere, like a timer that ends a long dictation. A mic button: `Text { text: said.listening ? "⏹" : "🎤"; onTap: speech("toggle") }` (owl 15) |
| `location("request")` | asks for the phone's approximate location, for `source here = android.location` (see docs/android.md): Android's dialog, or, once it has been refused twice and Android won't show it again, the launcher's settings page in Android, where the switch then is (not right after the second refusal: the tap after it). Already allowed, it does nothing. Only in `onTap`: never from `onPress`, before the finger lifts, or from a trigger, so a widget can't ask on its own. Without the source it doesn't compile, as `airpods("request")` doesn't without `android.airpods`. A button that only shows until it's allowed: `if !here.granted { Text { text: "use my location"; onTap: location("request") } }` (owl 18) |
| `calendar("request")` | asks to read the phone's calendars, for `source c = android.calendar` (see docs/android.md), as `location("request")` asks for the location: Android's dialog, or the launcher's settings page in Android once it won't show it again. Already allowed, it does nothing. Only in `onTap`, and without the source it doesn't compile. `calendar("open", e)` opens the phone's calendar app on an event from `c.events` (or its `id`), at that time of a repeating one, and `calendar("open")` on today; neither needs the calendar allowed, as the calendar app shows them, and in a trigger they work only while the app or screen is open. `for e in c.events key e.id { Text { text: e.title; onTap: calendar("open", e) } }` (owl 18) |
| `steps("request")` | asks to count the phone's steps, for `source s = android.steps` (see docs/android.md), as `location("request")` asks for the location: Android's dialog for physical activity, or the launcher's settings page in Android once it won't show it again. Already allowed, it does nothing. Only in `onTap`, and without the source it doesn't compile; where `s.available` is false (no step counter, or the launcher from Google Play) it does nothing. A button that only shows until it's allowed: `if s.available && !s.granted { Text { text: "count my steps"; onTap: steps("request") } }` (owl 33) |
| `calls("request")` | asks to read the call log (in the launcher that may: not the one from Google Play) and the contacts and to place calls, for `source c = android.calls` (see docs/android.md), Android's dialog for each not yet allowed, one after another, then notification access if it's off, which calls in other apps are seen through; from then on those calls are kept, and the phone's own too where the call log can't be read. Only in `onTap` or `onLongPress`, as it starts keeping calls, and without the source it doesn't compile. `calls("call", x)` calls `x`, a number or an entry of `c.calls` or `c.contacts` (its first number): straight away once placing calls is allowed, else in the dialer with the number in, to press call; an entry from another app (`voip`) is never called on the phone: a WhatsApp one whose `callable` is true starts a WhatsApp call (a video call for a video one), as the contacts app's WhatsApp entry does, and any other opens its app. Only in `onTap` or `onLongPress`: never from a press, a trigger or another handler, like a `Browser`'s `onTitle`, that no finger runs. `calls("open", e)` opens an entry in its app without calling: the phone's in the dialer, WhatsApp's on the chat with that number where it has one, another app's the app. `calls("contact", x)` opens a contact in the contacts app (an entry of `c.contacts`, or of `c.calls` whose `contact` isn't `""`), or offers to add a number it doesn't know. `calls("delete", e)` deletes an entry of `c.calls`: it leaves `c.calls` at once and is deleted 5 seconds later, one from Android's call log from there (the dialer loses it too; the first one asks to change the call log, which Android mostly allows along with reading it) and one kept from a notification from the calls kept; meanwhile `c.deleting` counts those waiting and `calls("undo")` brings them all back. Both only from a handler of a touch that has lifted, `onTap`, `onLongPress` or a row's `onDragEnd` (see `examples/phone.owl`), and undo on a press too; never a trigger or another handler, like a `Browser`'s `onTitle`. `for e in c.calls key e.id { Text { text: e.name; onTap: calls("call", e); onLongPress: calls("contact", e) } }` (owl 29) |
| `sms("request")` | asks to read and send texts and to read the contacts, for `source m = android.sms` (see docs/android.md), Android's dialog for each not yet allowed, one after another. Only in `onTap`, and without the source it doesn't compile; in the launcher from Google Play it does nothing. `sms("send", to, text)` texts `to`, a number or an entry of `m.threads` or `m.messages` (its `address`): straight away once sending is allowed, and the message shows in `m.messages` like any sent from the messaging app; otherwise, or if it fails, the messaging app opens with the text filled in, to press send. Only in `onTap`, `onLongPress` or an `Input`'s `onSubmit`: never from a press, a trigger or another handler, like a `Browser`'s `onTitle`, that no finger runs, and the store's review lists it. `sms("open", to)` opens the conversation with `to` in the messaging app; in a trigger only while the app or screen is open. `Input { placeholder: "text"; clear: true; onSubmit: sms("send", t, value) }` (owl 29) |
| `sound("https://…/a.mp3")` | plays a sound once, in place of the one playing; `sound("stop")` stops it. Takes a URL, an asset or a file, like `Image`; see Sounds (owl 8) |
| `torch(true)` | turns the torch on or off; also `torch("toggle")`. `torch(40)` turns it on at 40% of its brightness, which on and toggle keep using; 0 turns it off, and a phone whose torch can't be dimmed just turns it on (owl 13). Does nothing on a phone without a flash, or while the camera app holds it (owl 7) |
| `dnd(true)` | turns Do Not Disturb on or off, as its quick settings tile does, letting through what the user's settings let through; also `dnd("toggle")`. It takes the words `android.modes`' `dndAllows` reads: `dnd("priority")` turns it on for the user's exceptions, `dnd("alarms")` for alarms only, `dnd("none")` for total silence, alarms too, and `dnd("all")` turns it off; on and toggle then keep the one picked last, priority or alarms: total silence is never kept, so turning it on again doesn't mute alarms unasked. It needs notification access, as media widgets do: without it, opens the setting that grants it. Since Android 15 it can turn off only a Do Not Disturb it turned on: one the user switched on, or a schedule did, stays, and Android's Do Not Disturb settings open instead (owl 13) |
| `launcher("style")` | opens a launcher screen: `style` (theme, background, home screen, terminal; `themes` too), `agents`, `store`, `drawer`, `linux` (the sheet that installs Linux), `focus` (focus mode and app timers, owl 17 launchers) or `settings` (owl 11 launchers; older ones ignore it), or `jobs`, the scheduled agent jobs, and `ssh`, the SSH server's settings (OmaLauncher++; others ignore them). `launcher("store:apps")` opens the store on its apps alone, as the drawer's app store tile does (owl 25 launchers; older ones ignore it). `launcher("page:0")` turns home to a page instead, as Super+1…9 does: 1 is the first page of tiles, 0 the face left of it, -1 the one left of that. A widget's screen, the drawer or a panel over home closes first; a page home doesn't have does nothing (owl 15 launchers; older ones ignore it). `launcher("lock")` locks the screen as the gesture `lock` does, through the launcher's accessibility service; until that is on, it opens settings › gestures to turn it on (owl 30 launchers; older ones ignore it) |
| `refresh()` | re-runs this widget's sources now |
| `screen()` / `close()` | opens the widget's `screen { }` full screen, or closes it (owl 5) |
| `media("toggle")` | controls what's playing: `toggle`, `play`, `pause`, `next`, `previous`, or `open` (brings up the player's own screen when the app provides one, like a web app's window or a podcast's episode, else the app) |
| `media("seek", 90)` | moves what's playing to that many seconds from its start, as the seek bar in the player's notification does: `media("seek", m.position + 10)` skips ten seconds ahead. An app that can't seek ignores it, as do live streams and ads: `android.media`'s `canSeek` says which. For a scrubber or a record turned by hand, seek once in `onDragEnd`, not in every `onDrag`: each seek is a call into the player, and many in a row make it stutter (owl 17) |
| `media("speed", 1.5)` | plays what's playing that much faster, as podcast and audiobook apps' speed buttons do; 1 is normal. `m.speed` is the speed now. Many music apps ignore it (owl 23) |
| `media("action", a.id)` | presses one of the player's own buttons, from `m.actions` (`source m = android.media`): `for a in m.actions { Button { text: a.title; onTap: media("action", a.id) } }`. By its `id`, since apps swap them, like for unlike once it's liked; one the app no longer shows does nothing (owl 23) |
| `permission("location")` | asks the user, with Android's dialog, for what a source needs: `location` for `android.location` (the same as `location("request")`), `steps` for `android.steps`. Nothing asks on its own: a source without its permission reads `granted: false` (`android.steps`: `available: false`), and the widget says what it would show and offers the tap. Asked once allowed, it does nothing. After two refusals Android stops showing its dialog, and the app's settings open instead, with a word on where to allow it. Only in `onTap`, never a trigger (owl 17) |
| `volume(50)` | sets the media volume in percent; or `volume("up")`, `"down"`, `"mute"`, `"unmute"`, `"toggle"` (owl 4). A second value picks another stream: `volume(30, "ring")`, `"notification"`, `"alarm"` or `"media"` (owl 13). Do Not Disturb can refuse ringer changes. `volume("request")` asks to use Bluetooth, for the battery of the Bluetooth device in `android.volume`'s `output`, as `location("request")` asks for the location; only in `onTap`, with the source declared (owl 25) |
| `notification("open", key)` | opens a notification from `android.notifications` as tapping it in the shade would; `"dismiss"` clears it. Without notification access, opens the setting that grants it (owl 4). `notification("clear")` clears every one that can be, as the shade's Clear all does (owl 13). `notification("snooze", key, seconds)` hides one until the time is up, when Android shows it again, as snoozing in the shade does; `notification("snoozeAll", 3600)` every one that can be cleared, for an hour. From a minute to a week. `notification("unsnooze", key)` brings one back now, `notification("unsnoozeAll")` every snoozed one, those snoozed in the shade too (owl 13) |
| `notification("action", key, i)` | presses the `i`-th of a notification's `actions`, counted from 0, as tapping its button in the shade would. One whose `reply` is true takes text instead: `notification("reply", key, text)` answers through it, as replying in the shade does: `Input { onSubmit: notification("reply", item.key, value) }`. The store review lists both, since they act as you in other apps (owl 13) |
| `settings("wifi")` | opens Android's own panel, a sheet over home, or its settings screen where it has no panel: `internet`, `wifi`, `bluetooth`, `airplane`, `data`, `location`, `cast`, `nfc`, `volume`, `output`, `sound`, `dnd`, `display`, `dark`, `battery`, `notifications` or `usage` (usage access, which `android.usage` needs; owl 17). For what a launcher may show but not switch, like the radios in `android.modes`. `output` is Android's output switcher for what's playing, the sheet its media controls open, to move the sound to headphones or a speaker; Bluetooth settings on a phone without one (owl 13) |
| `airpods("anc")` | switches the connected AirPods' listening mode: `off`, `anc` (noise cancellation), `transparency` or `adaptive`, any of `android.airpods`' `modes`; `airpods("next")` goes on to the next of them. `airpods("conversation", true)` turns Conversation Awareness on or off, `"oneBud"` noise cancellation with one bud in, and `"earDetection"` noticing being taken out; without the second value they turn over. `airpods("adaptiveLevel", 50)` sets how much noise adaptive lets through, from 0 (the most) to 100 (the least). What the pair doesn't have does nothing, and so does any of them with no AirPods connected or before Bluetooth is allowed. `airpods("request")` asks for Bluetooth: Android's dialog, or, once it has been refused twice, the launcher's settings page in Android; already allowed, or on a phone where `supported` is false, it does nothing. Like `location("request")`, only in `onTap`: never from `onPress` or a trigger. `airpods("connect")` tries the link again. A button that only shows until it's allowed: `if a.supported && !a.granted { Text { text: "allow bluetooth"; onTap: airpods("request") } }` (owl 18) |
| `ssh("toggle")` | switches the launcher's SSH server, the one in settings › linux › ssh: `on`, `off` or `toggle`, which goes by whether it's on (`android.ssh`'s `enabled`). On stays on, starting with Linux from then on, as the settings switch does; the first time it installs openssh and makes the host keys, and while that runs `android.ssh`'s `status` is `starting`. sshd runs in Linux: with Linux not running, on opens settings › linux instead. Off ends open sessions. `on` and `toggle` only in `onTap`, never from a trigger, so a widget can't open the phone to the network on its own; `off` works anywhere. The store's review lists it. `launcher("ssh")` opens the server's settings: port, password, keys and the local network permission (OmaLauncher++, owl 18) |
| `focus("work")` | turns focus profile `work` on until it's turned off, as settings › focus and typing `focus work` in the bar do; `focus("work", 25)` for 25 minutes; `focus("off")` turns focus off, and a profile its schedule turned on stays off until its hours end. A name no profile has does nothing. While a profile is on, the apps it leaves out are hidden from the drawer, search, the recent apps and home; the profiles are in `~/.config/omalauncher/focus/focus.toml`. `android.focus` says which is on (owl 17) |

## Sending

`http(...)` sources only read. For the rest of a web API (signing in, saving a change) a handler sends a
POST with `post(url, body, headers)` (owl 8). It goes out from Android, so it needs no Linux, once per
tap. When the server accepts it (a 2xx answer), the widget's sources run again, so what changed shows:

```owl
app "todo" {
  meta { owl: 8 }
  state added = null
  source items = http("https://api.example.com/items") json
  on added { notify("todo", value.ok ? "added" : "couldn't add: ${value.code}") }
  Column {
    Input { placeholder: "add…"; clear: true; onSubmit: added = post("https://api.example.com/items", {title: value}) }
    for i in items ?? [] { Text { text: i.title } }
  }
}
```

A `post` that only sometimes goes out goes in an `if` (owl 9):
`every 5s { if code != "" { tok = post("https://…/token", {code: code}) } }` polls only while there is a
code. Before owl 9 the same took a null URL, which sends nothing. The URLs are listed for review like `http(...)`'s, as `http POST https://…`, under the same rule:
keep the server fixed and put values into the URL with `enc(...)`.

A REST API changes and removes things with other methods than POST: `method: "PUT"` sends a PUT (to
replace what's at the URL), `method: "PATCH"` a PATCH (to change some of its fields) and
`method: "DELETE"` a DELETE (to remove it), each like a POST otherwise (owl 12). The method is written as
it is, never a value, and listed for review with the URL, as `http DELETE https://…`. A DELETE goes
without a body unless it's given one:

```owl
app "todo" {
  meta { owl: 12 }
  source items = http("https://api.example.com/items") json
  Column {
    for i in items ?? [] {
      Row {
        Text { text: i.title; weight: 1 }
        Text { text: i.done ? "☑" : "☐"; onTap: post("https://api.example.com/items/${enc(i.id)}", {title: i.title, done: !i.done}, method: "PUT") }
        Text { text: "✕"; onTap: post("https://api.example.com/items/${enc(i.id)}", null, method: "DELETE") }
      }
    }
  }
}
```

An API that signs in with a user name and a password (HTTP Basic auth) takes them base64-encoded in a
header: `{Authorization: "Basic ${toBase64(user + ":" + password)}"}` (owl 12). `fromBase64(s)` reads it
back, and base64url too, padded or not, so `parseJson(fromBase64(split(jwt, ".")[1]))` is what a JWT
says about itself (when it expires, `exp`); it's null when the text isn't base64. Both work on text,
not on binary data.

A server on your network with a certificate of its own (self-signed, as a NAS, a router or a desktop app
makes one) isn't trusted by Android. `pin:` on `http(...)` or `post(...)` trusts that one certificate,
by its SHA-256, and nothing else, at whatever address it answers (owl 17):

```owl
widget "pc" {
  meta { owl: 17 }
  source pc = http("https://192.168.1.20:8759/api/status", {}, pin: "3F:A1:5C:0B:6E:2D:88:41:9A:C7:13:F0:52:BE:64:D9:07:A3:1E:C8:95:4F:2B:D6:70:18:E3:AC:59:06:B4:9C") every 10s json
  Text { text: pc.hostname ?? "…" }
}
```

The pin is what `openssl x509 -noout -fingerprint -sha256 -in cert.pem` prints, colons or not, and it can
be a value: a pairing link's fingerprint, kept in a `persist` state. A server showing any other
certificate fails with an error that says the SHA-256 it showed. A pinned request follows no redirects.

### Tokens and passwords

Whenever a widget needs an API key, a token or a password, keep it in a `secret` state, never in a plain
or `persist` one (owl 12). A secret is kept across restarts encrypted with a key that never leaves the
phone, in a file of its own beside the widget's `persist` values, so Linux, a backup or a shared copy of
the widget never holds it. Never write a token into the file itself either: ask for it with an `Input`
whose `password: true` shows dots and keeps the keyboard from suggesting or learning what's typed.

The compiler lets a secret go only into `http(...)`'s, `post(...)`'s and `ws(...)`'s headers, `post`'s body and `send`'s message
(through anything there, like `toBase64(...)`), written out at each call, since a `let` can't hold it,
and into `token == null`, `token != null` or `token != ""` to see whether it's set. An API that takes its key in the URL gets it as `enc(key)` there, written just so:
`"https://api.example.com/data?appid=${enc(key)}"`. Showing it, putting it in a URL any other way, a
command or a notification, copying it, a trigger on it or assigning it to another state is a compile
error. A handler may set it: `token = value` from the Input, `token = null` to sign out; `owl-send`
can't, so owl-check's preview shows the widget signed out, and the user types the token in on the phone. The server a secret goes to is written out in the URL (`"https://api.example.com/${enc(id)}"`),
not taken from a value, and it's an `https://` one (or `wss://`: a secret sent on a WebSocket goes to the server its `ws(...)` connects to). Prefer a header when the API takes one: servers often log the URLs they're asked
for.

```owl
widget "nas" {
  meta { owl: 12 }
  state token = null secret
  source files = http(token == null ? null : "https://nas.example.com/api/files", {Authorization: "Bearer ${token}"}) json
  Column {
    if token == null {
      Input { placeholder: "API token"; password: true; onSubmit: token = value }
    } else {
      for f in files ?? [] { Text { text: f.name } }
      Text { text: "sign out"; style: muted; onTap: token = null }
    }
  }
}
```

Gate the source on the token with a `null` URL, as above: without it, the source asks right away with
`Bearer …` (null as text) and fails. A user name that isn't secret can sit in a plain `persist` state
next to a secret password. A secret is kept for the servers it was typed in for: when the file changes
to send it to another one, or no longer calls it `secret`, the widget starts without it and asks again.

### WebSockets

A server that pushes what changes, like a home's lights, a price or a terminal, talks over a WebSocket.
`ws(url)` is a source whose value is the server's latest message (owl 17); `send(source, message)` talks
back on the same connection. It connects from Android while the widget's page shows (or the app is
open), closes when it doesn't, connects again when its URL, headers or pin change, and after it drops
waits a second, then longer each time it fails, up to a minute. At most 8 are open at once, all
widgets together. The URL is listed for review as `websocket wss://…`, under the same rule as `http`'s,
and a `pin:` trusts a server's own certificate as it does there. Messages are text; a server's binary
ones are skipped, and the widget says so. A server that speaks a subprotocol gets it as a header,
`ws(url, {"Sec-WebSocket-Protocol": "graphql-transport-ws"})`. `examples/75-live-price` is a whole one.

The value is the latest message, so it's what to show when each message says the whole state. When
each one says what changed, an event or one line of a chat, `on x each { }` runs for every message, in
the order they came, repeats too, with `value` the message; it may run 100 times a second, and a
widget that can't keep up with 256 waiting loses the oldest. Answer a server's greeting there, too:

```owl
widget "home" {
  meta { owl: 17 }
  state token = null secret
  state lights = {}
  source ha = ws(token == null ? null : "wss://home.example.com/api/websocket") json status
  on ha each {
    if value.type == "auth_required" { send(ha, {type: "auth", access_token: token}) }
    if value.type == "auth_ok" { send(ha, {id: 1, type: "subscribe_events", event_type: "state_changed"}) }
    if value.type == "event" { lights = set(lights, value.event.data.entity_id, value.event.data.new_state.state) }
  }
  Column {
    if token == null {
      Input { placeholder: "access token"; password: true; onSubmit: token = value }
    } else {
      Text { text: ha.open ? "${len(keys(lights))} changed" : (ha.err != "" ? ha.err : "connecting…") }
    }
  }
}
```

`when x.open { send(x, …) }` greets each new connection instead, for a server that waits to be spoken
to first. With `status`, the source is `{out, open, err}`: `out` the last message, kept while it
reconnects, `open` whether it's connected now, and `err` why it last failed (a refusal, a certificate,
the server closing it with a code of its own). A secret goes into its headers or `send`'s message,
and only to a `wss://` server.

## Other apps

Tasker, Home Assistant, KDE Connect and other automation apps talk to each other through Android intents, and a
widget can join in, from Android, with no Linux needed (owl 17): `intent(...)` starts an app's activity and
`broadcast(...)` sends a broadcast, a `broadcast(...)` source hears the ones other apps send, and an `external`
source takes values other apps set.

```owl
widget "lights" {
  meta { owl: 17 }
  state lit = false
  // Tasker: a profile with Event › System › Intent Received, Action tasker.LIGHTS, runs its task, with %room and %power set.
  Button { text: lit ? "lights off" : "lights on"; onTap: { lit = !lit; broadcast("tasker.LIGHTS", {room: "hall", power: lit}) } }
}
```

### Sending

`intent(action, extras, ...)` and `broadcast(action, extras, ...)` take an action, a map of extras, and named values:

| named | what |
|---|---|
| `package: "org.app"` | the app it goes to. A broadcast without one (or a `component:`) goes to every app listening for its action; Android only hands those to apps listening while they run, as Tasker's Intent Received does, so one an app declares for itself needs its package. An `intent` with a package and nothing else opens that app |
| `component: "org.app/.Receiver"` | the one activity or receiver, by package and class; `.Receiver` is short for a class in that package |
| `data: "geo:0,0?q=coffee"` | `intent` only: the link it acts on. Data alone opens it in whatever app takes it, as `url(...)` does |
| `type: "text/plain"` | `intent` only: the MIME type of what it carries |
| `category: "android.intent.category.DEFAULT"` | `intent` only: a category, or a list of them |

Extras go by their value: text as a string, `true` and `false` as a boolean, a whole number as an int (a long
past an int's range), any other number as a float, a list as an array of strings and a map as a bundle of its
own. An app that reads another type gets it by its key's ending: `{"brightness:double": 0.5, "count:long": 3}`.
The endings are `:string`, `:int`, `:long`, `:float`, `:double`, `:bool`, `:strings` (a `String[]`), `:stringList`
(an `ArrayList<String>`) and `:bundle`. A null value leaves its extra out, and a value that can't be its type
(`{"n:int": "abc"}`) sends nothing and goes to `.errors/`, as one an app refuses does.

```owl
widget "share" {
  meta { owl: 17 }
  state note = "milk, eggs"
  Column {
    // Home Assistant's companion app, KDE Connect and the like take what Android's share sheet would.
    Button { text: "send to kde connect"; onTap: intent("android.intent.action.SEND", {"android.intent.extra.TEXT": note}, package: "org.kde.kdeconnect_tp", type: "text/plain") }
    Button { text: "maps"; onTap: intent(data: "geo:0,0?q=${enc(note)}") }
    Button { text: "open home assistant"; onTap: intent(package: "io.homeassistant.companion.android") }
  }
}
```

Each is listed for review with the commands, the way the store shows them before anyone installs the widget:
`start activity android.intent.action.SEND to org.kde.kdeconnect_tp with extras android.intent.extra.TEXT`,
`send broadcast tasker.LIGHTS to any app with extras room, power`. Write the action, the package and the component
out; one a value makes shows as `‹value›`, and the store's reviewer is told it can't be shown. A broadcast to any
app is pointed out too, since every app on the phone can hear it: keep private data out of its extras. A secret
never goes into one. The launcher's own activities, receivers and actions are out of reach. Like any action, one
whose action or package hasn't loaded yet sends nothing.

### Hearing other apps

`source x = broadcast("tasker.EVENT")` hears every broadcast any app sends with that action, or with any of a
list, `broadcast(["a.B", "a.C"])`. Its value is the latest, `{action, data, extras}`, and `on x each { }` runs for
every one, repeats too, with `value` the broadcast, as for a WebSocket's messages. It hears them for as long as the
launcher runs, its page on screen or not, so nothing sent while the page was away is lost; until the first
comes it's null. The actions are written out, and listed for review.

```owl
widget "kde" {
  meta { owl: 17 }
  state calls = []
  // Tasker: Send Intent, Action tasker.CALL, Extra who:%CNAME, Target Broadcast Receiver.
  source ring = broadcast("tasker.CALL")
  on ring each { calls = take([value.extras.who ?? "unknown"] + calls, 5) }
  Column { for c in calls { Text { text: c } } }
}
```

### Values from other apps

Another app can put a value into a widget, which reads it from `source ext = external` as `ext.name`: the
battery as Tasker sees it, a Home Assistant sensor, a step counter. It sends the broadcast
`dev.omalauncher.pp.action.SET` to the package `dev.omalauncher.pp`, with the extras `widget` (the widget's file
name, like `77-tasker.owl`; `.owl` may be left off), `key` (letters, digits and `_`) and `value`; one without a
`value` removes the key. Text that reads as JSON is JSON, as `owl-send … set` takes it, so `"42"` is a number and
`"[1, 2]"` a list. Values are kept across restarts, at most 64 per widget, and go with the widget's file.

Since any app may send it, two things guard it. It is off until the user turns on settings › values from other
apps (no app can wake the launcher with one before that), and a widget without an `external` source takes
nothing. `on ext.battery { }` runs when a value changes, as for any source.

In Tasker that's a Send Intent action:

| field | value |
|---|---|
| Action | `dev.omalauncher.pp.action.SET` |
| Extra | `widget:77-tasker.owl` |
| Extra | `key:battery` |
| Extra | `value:%BATT` |
| Package | `dev.omalauncher.pp` |
| Target | Broadcast Receiver |

and from a shell with adb, `am broadcast -a dev.omalauncher.pp.action.SET -p dev.omalauncher.pp --es widget 77-tasker.owl --es key battery --es value 80`.
`examples/77-tasker` is a whole widget that talks to Tasker all three ways.

## Sounds

`sound(...)` plays a short clip: a chime when a timer ends, a voice reading the next step (owl 8). It takes
an `https://` URL (downloaded and kept like an image from the web, and listed for review the same way),
an `asset` or a file in this system; MP3, OGG, WAV and M4A work. It plays at the media volume, and
music from other apps quietens while it does.

One sound plays at a time per file: a new one replaces it. It stops when the app's window or the screen
it played in closes. On the home screen only a tap plays one; a trigger (`every`, `at`, `when`, `on`)
plays sounds only while the app or the widget's screen is open.

```owl
app "kitchen timer" {
  meta { owl: 8 }
  source now = clock every 1s
  state endsAt = 0
  at endsAt { sound("https://actions.google.com/sounds/v1/alarms/beep_short.ogg"); endsAt = 0 }
  Button { text: endsAt > now ? "${endsAt - now}s" : "3 minutes"; onTap: endsAt = now + 180 }
}
```
