# Home and scripts

Part of the widget docs: README.md, one folder up, comes first, and paths here are from the widgets folder.

## Home's layout

`~/.config/omalauncher/home/layout.toml` is home as it is: its pages left to
right, and where each tile sits. Moving things on the phone rewrites it, and
home follows your edits within a second. A widget's `page:`, `order:` and
`size:` only place it the first time; after that, move it here.

```toml
version = 1
columns = 6   # the grid the cells are on; home.columns in ../style/style.toml sets the grid

[[page]]                  # left of page 1: a face fills its page
face = "terminal.owl"

[[page]]                  # page 1, where home opens by default: the first page of tiles
tiles = [
  { widget = "50-memory.owl", x = 0, y = 0, w = 3, h = 4, opacity = 0.3, border = false },
  { app = "org.mozilla.firefox", x = 3, y = 0 },
  { folder = "Work", x = 4, y = 0, apps = ["com.slack", "linux:foot"] },
  { widget = "20-fetch.owl" },   # no x and y: the first free spot, at its size:
  { android = "com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider", id = 12, x = 0, y = 4, w = 4, h = 2 },
]
```

- Pages are `[[page]]` blocks in order: move a block to move the page. The
  first one with tiles is page 1; faces before it are left of it.
  Home opens on page 1 and returns to it when Home is pressed with nothing
  open; `home.home-page` in ../style/style.toml picks another (0 is the face
  left of page 1).
- A `[[page]]` can take `background = "file.jpg"`: an image from the style's
  backgrounds (the theme's `backgrounds/` or `~/.config/omarchy/backgrounds/<theme>/`,
  as style.toml's `background` takes), or `"wallpaper-name.owl"`: an animated
  wallpaper from the widgets folder (see wallpapers.md). It shows behind that
  page only, and an animated one runs only while its page shows. A name the
  current theme doesn't have, or a `.owl` file that isn't a compiled wallpaper,
  shows the common background, and the name stays.
  Copy the image into the backgrounds folder before layout.toml names it: a
  name written first shows the common background until the launcher restarts
  or that page's background changes.
  It moves with its page when pages are reordered and goes when the page is
  removed; a page with nothing on it can't have one. `home.page-backgrounds` in
  ../style/style.toml is `"fade"` (default) or `"slide"`: how one page's
  background, image or animated, turns into the next page's while swiping.
  The same goes for `[[cover.page]]` and `[[unfolded.page]]`.
- `x` and `y` count cells from the top left; `w` and `h` are a widget's size.
  Apps and folders are one cell. A tile off the grid or on top of one before it
  takes the first free spot instead. How many rows fit depends on the phone: `owl-check <a widget on home>`
  says the grid, as `on a grid of 6x11` (columns x rows).
- A widget tile can have its own look: `opacity` from 0 (clear, only what it
  draws shows) to 1 (solid) in place of the style's `widgets.opacity`, and
  `border = false` for no outline (the one in use still shows the focus outline).
  Left out, it looks as the style says. Faces have neither: they draw straight
  on the wallpaper. The MCP tool `set_widget_look` changes them for one widget.
- `app` is an Android package (`"org.mozilla.firefox"`), an activity with its
  profile when there's more than one (`"com.android.chrome/.Main@10"`),
  `"linux:<desktop id>"`, `"owl:<file>"` for an owl app, `"launcher:store"` for the app store, or `"shortcut:<id>"` for an app's shortcut pinned
  from its long-press menu (leave those as they are: only the launcher knows the id). Adding one pins it;
  removing it takes it off home (it stays installed). The private space's apps
  can't go on home, which shows while the space is locked too.
- A widget file left out of the file stays where it is, and a new file goes by
  its `page:`, `order:` and `size:`. To take a widget off home, move its file to
  `.removed/`.
- `android` is a widget from one of the phone's apps (a clock, the weather, a
  calendar), by the `id` Android bound it to; the provider is there to read. Only
  the phone adds them (home's long-press menu › android widgets, or an app's
  long-press menu › widgets), since Android asks the user first: here you can
  move, resize and reorder them. One left out stays where it is.
- What couldn't be read is in `errors.txt` next to it, and on the phone's home.
  A file that doesn't parse changes nothing, and isn't saved over until it's fixed.

On a foldable, the cover screen has pages of its own, under `[cover]`: the
same tiles, placed for a screen a third as tall. The pages at the top say
what's on home; `[cover]` only says where it goes there. A tile left out of
`[cover]` keeps its place on the cover screen, and without the section the
cover screen starts from the pages at the top, each tile at its own size and
what doesn't fit on to the next page. The launcher writes the section the
first time it's shown on the cover screen; deleting it starts over.

```toml
[cover]
columns = 6

[[cover.page]]
tiles = [
  { widget = "10-today.owl", x = 0, y = 0, w = 3, h = 3 },
  { widget = "20-fetch.owl", x = 3, y = 0, w = 3, h = 3 },
]

[[cover.page]]
tiles = [ { widget = "45-terminal.owl", x = 0, y = 0, w = 6, h = 3 } ]
```

A Fold's unfolded inner screen shows home's pages two side by side. With
`home.unfolded-layout = true` in style.toml it has pages of its own instead,
under `[unfolded]`, the same way as `[cover]`: one wide page whose tiles can
span the hinge, on a grid of `home.unfolded-columns` (12 by default). The first
time it shows, it starts from the pages at the top as it showed them, pages 1
and 2 side by side as its page 1, 3 and 4 as page 2; after that the two go
their own ways.

```toml
[unfolded]
columns = 12

[[unfolded.page]]
tiles = [
  { widget = "10-today.owl", x = 0, y = 0, w = 6, h = 3 },
  { widget = "45-terminal.owl", x = 6, y = 0, w = 6, h = 6 },
]
```

## From scripts

Anything in this system (a script, a cron job, a pacman hook, an agent) can reach a running widget:

```
$ owl-send build.owl set status passing     # sets the state `status`; a value that parses as JSON is JSON
$ owl-send build.owl set info - < info.json   # the value from stdin
$ owl-send build.owl refresh                  # runs its sources now
```

It waits for the launcher's answer and exits 1 if the widget isn't running or has no such
state. Setting a state works like a tap setting it: what reads it redraws, and triggers run.
For data a script writes anyway, a `file(...)` source is the other way: it updates the moment
the file changes.

```owl
widget "build" {
  meta { owl: 4 }
  state status = "unknown" persist
  source log = file("~/.cache/build.log")
  Column {
    Text { text: "build ${status}"; color: status == "passing" ? green : status == "failing" ? red : muted }
    Text { text: last(lines(log)) ?? "no log yet"; style: small; maxLines: 3 }
  }
}
```
