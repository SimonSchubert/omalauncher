# Animated wallpapers

Part of the widget docs: README.md, one folder up, comes first, and paths here are from the widgets folder.

A `wallpaper "…" { }` file (owl 32) is a live wallpaper: it fills the whole screen behind Android's lock screen, behind
home, or both. It only draws. Android keeps the touches, and puts the lock screen's clock and notifications, or home's
tiles, on top of it.

```owl
wallpaper "embers" {
  meta { owl: 32 }
  source modes = android.modes
  background: #0b0b10
  fps: modes.saver ? 0 : 20

  Canvas {
    fill: true
    for i in range(40) {
      let speed = 0.03 + hash(i) * 0.05
      let y = 1 - (hash(i + 100) + time * speed) % 1
      circle(hash(i + 200) * width, y * height, 2 + hash(i + 300) * 4, fill: alpha(accent, y * 0.8))
    }
  }
}
```

The launcher comes with four; read the one closest to what you're making:

| file | shows how to |
|---|---|
| `wallpaper-aurora.owl` | layer light in the theme's colors in a Shader, on dark and light themes, stronger at night, and ease the phone's tilt in a state |
| `wallpaper-horizon.owl` | follow the time of day, draw pixel art in a Shader, and shift layers as the phone tilts |
| `wallpaper-jellyfish.owl` | draw a living thing in a Shader, with depth behind it, make the whole scene darker at night, show the phone charging, and dance while music plays |
| `wallpaper-digital-eye.owl` | draw with letters in a Shader, from a picture of them in the file (an asset), and let `every frame` move something at random moments |

The example above draws on a Canvas, which works on every Android version.

Save yours as `wallpaper-<name>.owl`. The four get updates for as long as they're unchanged, so copy one rather than
rewriting it, unless the user wants that one changed.

The store has a section of animated wallpapers too (settings › style › wallpaper › more in the store): installing one
asks which screen shows it. A store one is `market-wallpaper-<author>-<name>.owl`; docs/sharing.md says how to submit one.

## Showing it

Home and the lock screen each show an image or an animated wallpaper. The user picks them in settings › style › wallpaper;
you do in ~/.config/omalauncher/style/style.toml, above its first `[section]`, in place of such a line that's there:

```toml
wallpaper = "wallpaper-embers.owl"       # home; without this line it shows the theme's background image
lock-wallpaper = "wallpaper-embers.owl"  # the lock screen; without this line it shows what home does
```

Ask which of the two a new one is for, and keep what the other shows: without a `lock-wallpaper` line the lock screen
changes along with home, so when only home should change, write the line with what it shows now. What else these lines do:

| to show | write |
|---|---|
| an image on home, an animated one on the lock screen | only `lock-wallpaper = "wallpaper-embers.owl"` |
| the other way round | `wallpaper = "wallpaper-embers.owl"` and `lock-wallpaper = "background"` |
| another image on home | `background = "<file name>"`, and no `wallpaper` line, as that hides the image |
| an image of its own on the lock screen | `lock-wallpaper = "<file name>"` |

A home page can also take an animated wallpaper as its own background: `background = "wallpaper-embers.owl"` on a `[[page]]` in layout.toml (see home.md).

Both take a file name, never a path. Images are the theme's own, or ones in ~/.config/omarchy/backgrounds/<theme>/: copy
the user's picture there first (jpg, png or webp), then write its name. Changing the theme goes back to its first. After writing style.toml, read errors.txt next to it: it says when a name there can't be shown and why, and it's
gone when all is well.

The launcher also has to be Android's wallpaper, on home and on the lock screen. Only the user can set that, once for each
or for both together, with the button in settings › style › wallpaper. After that a new pick and every saved change show by themselves, and a file that doesn't compile
leaves the last one that did on the screen.

## What it takes

- At the top: `background`, `padding` (0 unless set) and `fps`. It has no size, page or `screen { }`.
- Every node that shows something: `Canvas`, `Shader`, `Image`, `Text`, `Column`, `Box` and the rest. Not `Button`,
  `Slider`, `Input`, `Popup`, `Terminal` or `Browser`, and no handlers like `onTap` or `onTouch`.
- `source x = clock`, `android.battery`, `android.power`, `android.modes`, `android.motion` and `android.media`. It's on
  show before the phone is unlocked, so it can't run commands, load from the web or read anything personal: of
  `android.media` it gets `available` and `playing`, and no title, artist or art. `playing` is false until the user grants
  notification access, which a wallpaper can't ask for.
- States and triggers (`every`, `every frame`, `at`, `when`, `on`) that set states, but no actions (`notify`, `sound`,
  `run`, ...). Nothing persists: it starts over when Android starts it.
- Pictures and fonts are assets in the file (`asset sky = base64"..."`), as it loads nothing from the web.

`screenWidth` and `screenHeight` are the whole screen's size in dp.

## Making a good one

- It draws only while the screen it's on shows, and stops when that's off or an app covers it. While it draws it costs
  battery like any animation: set `fps`, 20 is plenty for most.
- With battery saver on, hold still: `fps: modes.saver ? 0 : 20`. Only a wallpaper takes 0: `time` and `every frame` stop
  and the phone's tilt isn't read, until it's above 0 again and they go on from there. It still draws anew when what it
  shows changes, like the theme, or the hour from `clock every 1m`. A scene picked with battery saver on stands at
  `time` 0, so it has to look good there too.
- Android's clock is at the top of the lock screen and its notifications below it, with more text at the bottom: keep
  what matters in the middle, and leave the time and date to Android.
- Dark and calm reads best: the clock and the notifications are drawn over it, and so are home's tiles.
- A theme can be a light one, with a near-white `background` and a dark `foreground`. For a scene that has to be dark,
  like the night or the deep sea, use `mix(background, black, 0.8)`, or darken it in the Shader as
  `wallpaper-jellyfish.owl` does. In a Shader, `mix` colors into the background instead of adding them, which turns
  white on a light one.
- `time` starts at 0 when the wallpaper is picked, saved or started by Android, and runs on while the screen is off, so a
  scene rarely opens at its start. Spread things out with `hash` so any moment looks good.
- For the time of day, `source now = clock every 1m` and `let hour = num(fmtTime(now, "H"))`. There's no sunrise or sunset
  to read: use fixed hours.
- A Shader needs Android 13; give it a `fallback`, the one color older phones show instead.

## Checking it

```
$ owl-check wallpaper-embers.owl
wallpaper-embers.owl: compiles
  no preview: a wallpaper has no tile
  screen: ~/.config/omalauncher/widgets/.preview/wallpaper-embers.owl.screen.png (1080x2424 px, opened full screen, with live data); look at it to check the layout
  later: ~/.config/omalauncher/widgets/.preview/wallpaper-embers.owl.later.png (the same 3 seconds on); compare the two to see what moved
  picked: for the lock screen, by lock-wallpaper in ~/.config/omalauncher/style/style.toml
  on show: yes
```

- Look at both pictures: the first is taken two seconds in, the second three seconds later. The same picture twice means
  nothing moves, or too slowly to notice, or battery saver is on. They don't have Android's clock and notifications on them.
- A black picture where a Shader should be means its code didn't compile; the error is below these lines, as are the
  problems of the one on the lock screen or home.
- "Not on show yet" is the user's turn: tell them what the line says to tap. Don't try to set it yourself.
- To see it at another hour or battery level, give the `let` that holds it a fixed value (`let hour = 13`), check, and
  put it back.
  `owl-send` doesn't reach the one on the lock screen or home.
