# A Wayland compositor in Kotlin, for Linux apps on Android

Omalauncher is an Android home-screen launcher that can also run Arch Linux ARM under proot, without root. It is the Wayland compositor for that Linux system: every Linux window opens as its own Android task, with its own card in Recents.

The compositor is written in Kotlin. It lives in `app/src/main/kotlin/dev/omalauncher/wayland/`: 15 files, 2,883 lines by `wc -l` (2,496 of them not blank). Under it sits one C file, `app/src/main/cpp/wlbridge.c` (378 lines), which does the few things Kotlin can't do on its own: Unix sockets with file descriptor passing, `mmap`, and drawing into an Android window's buffers. This post walks through how it works, as of commit `a0259d4` on `main`.

## Why a Wayland server inside the app

A Linux GUI app needs a display server to talk to. One common setup on Android is a separate X server or VNC server, with a viewer showing its output. Here the display server is part of the launcher process itself. That means a Linux toplevel can be tied directly to an Android activity: when a client creates an `xdg_toplevel`, the window manager opens a `LinuxWindowActivity` for it, and that activity's `SurfaceView` is where the window gets drawn.

The server is in Kotlin, the same language as the rest of the launcher, and in the same process as the window manager, the keyboard handling, the clipboard and the home-screen terminal tiles. It doesn't use libwayland-server; it implements the wire format and the interfaces it needs itself, and leaves out the rest of the protocol.

## How a client connects

The server listens on a pathname Unix socket at `files/xdg/wayland-0` in the app's private storage. proot binds that directory into the guest as `/run/user/0`, and guest processes get:

```
XDG_RUNTIME_DIR=/run/user/0
WAYLAND_DISPLAY=wayland-0
XDG_SESSION_TYPE=wayland
GDK_BACKEND=wayland
QT_QPA_PLATFORM=wayland
MOZ_ENABLE_WAYLAND=1
SDL_VIDEODRIVER=wayland
```

These point GTK, Qt, Firefox and SDL at the Wayland socket. proot is how the Linux userland runs without root here. It is not a security sandbox.

The socket calls are in C. `Native.listen` creates an `AF_UNIX` `SOCK_STREAM` socket, binds and listens. An accept thread (`wl-accept`) takes connections and starts one thread per client (`wl-client-<fd>`), up to `MAX_CLIENTS = 256`.

## The wire protocol and fd passing

A Wayland message is an 8-byte header (object id, then a 32-bit word with the size in the upper 16 bits and the opcode in the lower 16), followed by arguments padded to 4 bytes. `Wire.kt` decodes requests with `Args` and encodes events with `Event`, little-endian, including 24.8 fixed-point numbers for pointer and touch coordinates.

File descriptors are the part Java's socket APIs don't expose well. Wayland passes them as `SCM_RIGHTS` ancillary data on the Unix socket, and the fds are not part of the message bytes: a request that takes an fd just consumes the next fd from the connection's queue. `wlbridge.c` handles this with `recvmsg` and `sendmsg`:

```c
// Reads into the direct buffer at [off, capacity) and received fds into
// fds[1..], fds[0] = fd count. Returns bytes read, 0 on EOF, -errno on failure.
...
for (struct cmsghdr *c = CMSG_FIRSTHDR(&msg); c; c = CMSG_NXTHDR(&msg, c)) {
    if (c->cmsg_level != SOL_SOCKET || c->cmsg_type != SCM_RIGHTS) continue;
    ...
}
```

On the Kotlin side, `Client.run` appends the received fds to a per-client `ArrayDeque` and the argument decoder pops them in order. That queue needs care when objects go away. If a client destroys an object while requests to it are still in flight, those requests are dropped, but any fds they carry still have to come off the queue, or every later request would get the wrong fd. `Client` keeps the interfaces of destroyed ids in a `zombies` map and closes the fd of a dropped `wl_shm.create_pool` or `wl_data_offer.receive`.

A few other details of the connection handling:

- Messages are capped at 4,096 bytes, "libwayland's limit for one message". A bad size gets a protocol error and the client is disconnected.
- Each client has its own writer thread and an outbox queue. The comment there says why: "Clients stall often under proot." Events are batched into one `sendmsg`, and fds are attached to the first chunk.
- Server-allocated ids (for `wl_data_offer`) start at `0xff000000`. When a client-created object is destroyed, the server sends `wl_display.delete_id`; server ids aren't acknowledged because the client frees them itself.
- Request dispatch holds a lock on the server, so protocol state is only touched by one thread at a time. Pixel copies are the exception: a commit that attaches a buffer defers the copy, and it runs after the lock is released.

## Globals

The registry announces these globals:

| Global | Version |
| --- | --- |
| `wl_compositor` | 4 |
| `wl_subcompositor` | 1 |
| `wl_shm` | 1 |
| `wl_output` | 3 |
| `wl_seat` | 5 |
| `wl_data_device_manager` | 3 |
| `xdg_wm_base` | 3 |
| `zxdg_decoration_manager_v1` | 1 |
| `zwp_text_input_manager_v3` | 1 |
| `org_kde_kwin_server_decoration_manager` | 1 |

`wl_shm` advertises two formats, `argb8888` and `xrgb8888`. There is no `linux-dmabuf`, so every frame arrives as shared memory, including from GPU-accelerated apps (more on that below).

## Shared memory buffers

`wl_shm.create_pool` carries an fd. The server maps it read-only and shared:

```c
void *p = mmap(NULL, (size_t) size, PROT_READ, MAP_SHARED, fd, 0);
```

`wl_shm_pool.resize` maps the fd again at the new size and unmaps the old mapping. Pools are reference counted, because buffers and in-progress copies can outlive the pool object.

A client can also shrink its pool file underneath the mapping, and reading past the end of the file would raise `SIGBUS`. `wlbridge.c` installs a `SIGBUS` handler that `siglongjmp`s back into the copy, which then returns -1 and the copy is skipped:

```c
// A client may shrink its pool file under us: reads catch SIGBUS.
```

The handler is per thread through a `__thread` jump buffer, and falls back to the previous handler when the fault didn't happen inside a copy.

## Surfaces, damage and the pixel store

Each `wl_surface` keeps double-buffered pending state: the attached buffer, buffer scale, input region, surface damage, buffer damage and frame callbacks. On commit, the server copies pixels out of the client's buffer into its own `PixelStore`, a native allocation of premultiplied RGBA the size of the buffer. The copy also converts the pixel format: wl_shm `ARGB8888`/`XRGB8888` is `0xAARRGGBB` (bytes B, G, R, A in memory), and the store wants R, G, B, A.

Only the damaged parts are copied. `damage_buffer` rectangles are in buffer pixels; `damage` rectangles are in surface coordinates and get multiplied by the buffer scale. Both are clamped to the buffer, and a client that damages "everything" with `INT32_MAX` sizes is handled by doing that in 64-bit arithmetic. A new store, or a changed buffer scale, copies the whole buffer. After the copy, the buffer gets `wl_buffer.release`.

Some requests are accepted and ignored: `set_opaque_region` and `set_buffer_transform`. Buffer scale is clamped to 1..4.

Subsurfaces are supported, including nesting and `place_above`/`place_below`. A subsurface can't be made its own ancestor. `set_sync` and `set_desync` are accepted and ignored. Input regions are honored, with a comment explaining one case: "wxWidgets' GL views (PrusaSlicer's 3D view) are a subsurface with an empty input region, for input to go to the widget beneath."

## xdg_shell and one window per Android task

`xdg_wm_base` creates `xdg_surface`s, which become toplevels or popups. On a toplevel's first commit, the window manager is told about it and opens an activity. Each window fills its Android task, so `move`, `resize`, `maximize` and similar toplevel requests are ignored.

Configures carry the task size divided by the output scale. For version 2 and newer clients the state list says tiled on all four edges; for version 1 it says maximized, as the "best 'don't draw shadows' hint for v1 clients". The activated state is added when the window has focus. The server never sends `xdg_wm_base.ping`.

Some Linux apps can't get as small as a phone screen, for example because of a minimum size wider than the phone, or a big dialog. `fitScale` in `WindowRenderer.kt` shrinks such a window to fit:

```kotlin
/** Some Linux apps can't get as small as a phone screen: a minimum size wider than a phone, a big dialog. */
internal fun fitScale(
    w: Int,
    h: Int,
    viewW: Int,
    viewH: Int,
): Float = if (w <= 0 || h <= 0 || viewW <= 0 || viewH <= 0) 1f else minOf(1f, viewW.toFloat() / w, viewH.toFloat() / h)
```

Popups are placed with `xdg_positioner` anchor, gravity and offset (constraint adjustment is ignored), and clamped into the visible area, which matters when the keyboard covers the bottom of the window. Nested popups are positioned relative to their parent popup.

Decorations: `zxdg_toplevel_decoration_v1` always answers server-side. The KDE server decoration protocol is there because it is "the only one GTK3 (so wxWidgets too) asks for". It announces server-side as the default, but grants whatever mode a client requests, "as wlroots does", because "a header-bar window asks for client-side and, answered server-side, asks again at once, forever."

## Drawing into the Android window

Each window has a `WindowRenderer` with its own `wl-render` thread. A commit on any surface of the window's tree requests a frame, which posts a `Choreographer` frame callback on that thread. The renderer builds a scene: the toplevel's surface tree, with subsurfaces below and above in order, then the popups that belong to that toplevel.

Drawing goes through `ANativeWindow` in C:

1. `windowBegin` locks the window's buffer with `ANativeWindow_lock`.
2. `windowClear` fills the parts of the dirty area that no opaque layer covers with the background color. `uncovered` in Kotlin splits the dirty rectangle into up to four rectangles around an opaque layer.
3. `windowBlit` copies each layer's store into the buffer, clipped to the dirty area. At 1:1 and opaque it is a `memcpy` per row; otherwise it blends, and when the layer is scaled it samples with nearest neighbor in 16.16 fixed point.
4. `windowEnd` calls `ANativeWindow_unlockAndPost`.

The window is `RGBX_8888` unless it is translucent (`RGBA_8888`), so SurfaceFlinger doesn't have to blend it. Linux app windows are opaque; a widget's `Terminal` tile uses a translucent renderer with a transparent background, drawn into a `TextureView`.

### Damage across Android's buffers

An Android surface has a few buffers that take turns, so the buffer a frame draws into shows the window as it was a frame or two ago. The obvious fix, locking only the dirty rectangle, turned out to be slower:

```c
// Locking less than the whole window makes Android copy the rest of the frame over from the buffer on screen, a
// full-window memmove that cost more than all our drawing. The caller keeps, per buffer, what that buffer has missed
// since it was last drawn, and repaints just that.
```

So the whole window is locked, and `BufferDamage` tracks, for each buffer, the union of the dirty rectangles since that buffer was last drawn. The buffer is identified by the address of its pixels, "which is all Android tells about which of the window's few buffers this is". Android may free a buffer and put a new, empty one at the same address, so each buffer also gets a canary: an FNV-1a hash of its geometry and 16 sampled pixels, taken after drawing and checked at the next lock. If the address is unknown or the canary doesn't match, the whole window is repainted. The table holds 8 entries ("An Android surface has three buffers, usually") and evicts the least recently used.

### Frame pacing

Linux apps draw at most 60 frames per second:

```kotlin
/** Linux apps draw in software under proot: following a 120 Hz screen took twice the CPU and battery. */
const val LINUX_APP_FPS = 60
```

`FramePacer` decides on each vsync whether to draw. It keeps a due time one 60 Hz interval ahead, skips a vsync that is more than half a period early, and resyncs when it is more than a period late or within an eighth of a period of the due time. The vsync period comes from the display's refresh rate, re-read once a second. After drawing, the renderer sends `wl_surface.frame` callbacks with the frame time and deletes the callback ids.

A client may also wait on frame callbacks of a surface that no window draws, a cursor surface for example. Those "orphan" surfaces get their callbacks on the main thread's choreographer instead.

## Input

The seat advertises pointer, keyboard and touch.

Touch is passed through as `wl_touch` only if the client created a touch object. Otherwise a finger acts as a pointer: a tap is a left click, a long press is a right click, and dragging scrolls with `axis_source` finger. A mouse wheel uses `axis_source` wheel with wheel steps, and mouse buttons map to left, right and middle. Hit testing walks the last drawn scene from top to bottom and skips surfaces whose input region excludes the point. `wl_pointer.set_cursor` is ignored, since Android draws its own cursor.

Pointer and keyboard events are sent from a single `wl-input` thread.

Keyboard: Android key codes are mapped to evdev codes in `Keys.kt`. The keymap is an XKB keymap compiled inside the guest during setup (`xkbcli compile-keymap --layout us`) and sent to clients as a file descriptor, format 1 (XKB v1).

Soft keyboards mostly commit text, not key presses, and that text can contain characters a US layout can't type. `Keymap.kt` handles this "the way wtype does it": it adds spare keycodes past evdev's `KEY_MAX` (0x2ff), starting at 0x300, with 32 slots kept in LRU order. When a character needs a slot, or an old slot is reused, the keymap file is rewritten and sent to the clients again, then the spare key is pressed and released. Each keymap file is written with a trailing NUL, because "clients parse the keymap as a C string" (they mmap it).

Client-side key repeat is turned off by sending `wl_keyboard.repeat_info` with rate 0 (for seat version 4 and newer): "Under proot a client can stall long enough for its repeat timer to fire many times before it sees the release." Android's own repeats are replayed as release plus press instead. When a window loses keyboard focus, pressed keys are forgotten, because "Android doesn't tell a window about keys released after it lost focus."

## Text input

`zwp_text_input_v3` is implemented only as far as the server needs it. It tracks enable/disable, commit, and the cursor rectangle, with the protocol rule that enabling resets the state, the cursor rectangle included. The comment notes that "foot reports the terminal's cursor cell as its text input's cursor rectangle", which is how the launcher knows where the terminal cursor is. The server sends `enter` after the keyboard's `enter`, because "foot expects the keyboard's enter first". It doesn't send preedit or committed strings; text from the Android IME arrives as key events, as described above.

## Clipboard

`wl_data_device_manager` handles selections, not drag and drop: `start_drag` just cancels the source.

When a Linux client sets the selection, the server asks it for a text mime type (`text/plain;charset=utf-8`, `UTF8_STRING`, `text/plain`, `TEXT`, `STRING`) through a pipe and copies the result to Android's clipboard, up to 256 KiB. The limit comes from Android: "Android's clipboard limit is a binder transaction (1 MB, shared with the process's other calls); larger copies stay inside Linux. The text travels as UTF-16, two bytes for each byte of ASCII read here, so this is a quarter of it."

In the other direction, a paste from a Linux client gets the Android clipboard text written into the fd the client passed. If the Android clipboard holds an image, the image is saved and the client receives its path inside the guest instead. Selections between Linux clients are passed straight through: the receiving client's fd is handed to the source. The launcher also uses this path to insert text, for example an image path, as a one-time selection offer.

One quirk: "Android hides whether its clipboard has text from a window that's just getting focus", so the offer advertises the text mime types anyway.

## Graphics: software by default, GPU optional

By default guest apps render in software: `LIBGL_ALWAYS_SOFTWARE=1`, and the Vulkan loader is pointed only at lavapipe. GPU acceleration is opt-in in settings, with PanVK on newer Mali and Turnip on Adreno 6xx and newer, and OpenGL through zink. It needs a patched Mesa, because "the compositor only offers `wl_shm`, stock Mesa clears zink after the Wayland DRM path fails, and the shm buffer stays black while frames still count." Even with the GPU on, "frames still arrive as wl_shm buffers (`MESA_VK_WSI_DEBUG=sw`), so the compositor is the same either way."

## What it leaves out

- No `linux-dmabuf` or other GPU buffer sharing. Everything is copied from shared memory, at least the damaged rectangles.
- Scaling in the blit is nearest neighbor.
- `set_buffer_transform`, `set_opaque_region`, subsurface sync mode, popup grabs and positioner constraint adjustment are ignored.
- No `xdg_wm_base.ping`, so a client that stops responding isn't flagged by the protocol.
- No drag and drop.
- No server-side decorations are drawn; windows fill their Android task.
- Key repeat is done by the launcher, not by clients.
- Clipboard mirroring to Android is text only and capped at 256 KiB.

## Size

| Part | Files | Lines (`wc -l`) |
| --- | --- | --- |
| `wayland/*.kt` | 15 | 2,883 |
| `cpp/wlbridge.c` | 1 | 378 |
| `wayland` unit tests | 6 | 357 |

The unit tests cover `BufferDamage`, `FramePacer`, `fitScale`, the keymap slots, input regions and `uncovered`.

Source: [app/src/main/kotlin/dev/omalauncher/wayland](https://github.com/SimonSchubert/omalauncher/tree/main/app/src/main/kotlin/dev/omalauncher/wayland) and [wlbridge.c](https://github.com/SimonSchubert/omalauncher/blob/main/app/src/main/cpp/wlbridge.c).
