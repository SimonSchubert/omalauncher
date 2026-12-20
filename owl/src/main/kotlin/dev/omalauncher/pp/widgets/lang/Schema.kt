package dev.omalauncher.pp.widgets.lang

internal enum class Children { NONE, UI, DRAW }

internal class Kind(
    val props: Set<String>,
    val children: Children,
)

internal class DrawOp(
    val arity: IntRange,
    val group: Boolean = false,
)

internal val KINDS: Map<String, Kind> =
    mapOf(
        "Column" to Kind(setOf("gap", "align", "justify", "scroll", "lazy", "reverse"), Children.UI),
        "Row" to Kind(setOf("gap", "align", "justify", "wrap", "scroll"), Children.UI),
        "Flow" to Kind(setOf("gap", "align", "justify"), Children.UI),
        "Box" to Kind(setOf("align"), Children.UI),
        "Grid" to Kind(setOf("columns", "gap", "lazy", "reverse"), Children.UI),
        "Text" to Kind(setOf("text", "style", "color", "fontSize", "bold", "italic", "font", "align", "maxLines", "minLines", "spans", "fontWeight", "letterSpacing"), Children.NONE),
        "Image" to Kind(setOf("src", "fit", "tint", "label"), Children.NONE),
        "Button" to Kind(setOf("text", "color"), Children.NONE),
        "Progress" to Kind(setOf("value", "max", "color", "track"), Children.NONE),
        "Ring" to Kind(setOf("value", "max", "color", "track", "thickness", "start", "sweep"), Children.NONE),
        "Sparkline" to Kind(setOf("values", "min", "max", "color", "area", "thickness"), Children.NONE),
        "Canvas" to Kind(emptySet(), Children.DRAW),
        "Shader" to Kind(setOf("code", "uniforms", "fallback"), Children.NONE),
        "Spacer" to Kind(emptySet(), Children.NONE),
        "Terminal" to Kind(setOf("command", "fontSize"), Children.NONE),
        "Browser" to Kind(setOf("url", "js", "zoom"), Children.NONE),
        "Slider" to Kind(setOf("value", "min", "max", "step", "color", "track", "live"), Children.NONE),
        "Input" to Kind(setOf("text", "placeholder", "color", "fontSize", "font", "clear", "focus", "underline", "password", "lines"), Children.NONE),
        "Popup" to Kind(setOf("position", "gap", "align"), Children.UI),
    )

internal val COMMON =
    setOf(
        "width", "height", "size", "fill", "weight", "padding", "background", "border", "borderColor",
        "radius", "opacity", "rotation", "scale", "offset", "clip", "visible", "frost", "repeats", "drag", "ripple",
    )

internal val ANIMATABLE = setOf("opacity", "rotation", "scale", "offset", "value", "color", "background")

internal val ALIGN = setOf("start", "center", "end", "top", "bottom", "topStart", "topEnd", "bottomStart", "bottomEnd")
internal val ENUMS =
    mapOf(
        "style" to setOf("huge", "title", "body", "small", "muted", "label"),
        "align" to ALIGN,
        "justify" to setOf("start", "center", "end", "spaceBetween", "spaceAround", "spaceEvenly"),
        "fit" to setOf("contain", "cover", "fill"),
        "font" to setOf("mono", "sans", "serif", "icon"),
        "fill" to setOf("width", "height"),
        "cap" to setOf("round", "butt", "square"),
        "position" to setOf("above", "below"),
        "drag" to setOf("horizontal", "vertical"),
        "radius" to setOf(SCREEN_RADIUS),
    )

internal val TEXT_STYLE = setOf("font", "fontWeight", "italic", "letterSpacing")

internal val DRAW: Map<String, DrawOp> =
    mapOf(
        "rect" to DrawOp(4..4),
        "circle" to DrawOp(3..3),
        "arc" to DrawOp(5..5),
        "line" to DrawOp(4..4),
        "path" to DrawOp(1..1),
        "text" to DrawOp(3..3),
        "image" to DrawOp(5..5),
        "translate" to DrawOp(2..2, group = true),
        "rotate" to DrawOp(1..3, group = true),
        "scale" to DrawOp(1..4, group = true),
        "clip" to DrawOp(4..4, group = true),
        "layer" to DrawOp(1..1, group = true),
        "sprite" to DrawOp(4..4),
        "scene" to DrawOp(1..1, group = true),
        "model" to DrawOp(1..1),
    )

internal val SCENE_NAMED = setOf("light", "ambient", "fog")
internal val MODEL_NAMED = setOf("at", "turn", "scale", "color", "image", "ambient", "smooth", "twoSided")

internal val DRAW_NAMED = setOf("fill", "stroke", "width", "cap", "radius", "closed", "size", "color", "align", "bold", "palette") + TEXT_STYLE + SCENE_NAMED + MODEL_NAMED

internal val SINCE =
    mapOf("Terminal" to 2, "sprite" to 3) +
        listOf("Slider", "Input", "file", "android.notifications", "android.volume", "volume", "notification", "every", "at", "when", "on").associateWith { 4 } +
        listOf("screen", "close", "screenWidth", "screenHeight", "optional", "linux", "android.system").associateWith { 5 } +
        listOf("Input.focus", "sh", "corners").associateWith { 6 } +
        listOf("android.alarm", "android.modes", "torch", "share", "haptic").associateWith { 7 } +
        listOf("app \"…\" { }", "android.apps", WEB_IMAGE, "sound", "enc", "post", "screenInset").associateWith { 8 } +
        listOf("parseTime", "fmtAgo", "fmtNum", FMT_TIME_ZONE, "random", "shuffle", "hash").associateWith { 9 } +
        listOf("set", "remove", "merge", "reduce", "scan", "groupBy", "toJson", "capitalize", "asin", "acos", FLATTEN_DEPTH, ON_FIRST).associateWith { 9 } +
        listOf(HANDLER_IF, HANDLER_LET).associateWith { 9 } +
        mapOf(FACE_FILE to 10, "onLongPress" to 10) +
        listOf("Text.spans", "Text.fontWeight", "Text.letterSpacing", GRADIENT_BACKGROUND, "frost").associateWith { 10 } +
        listOf("android.agents", "android.recent", "open", "ask", "Popup", "Input.underline").associateWith { 10 } +
        listOf(FONT_FILE, CANVAS_TEXT_STYLE).associateWith { 10 } +
        listOf(PANEL_FILE, QUERY, "onKey", "android.drawer", "appAction", "workApps", "shortcuts", APP_STATUS_BAR).associateWith { 11 } +
        listOf("Column.lazy", "Grid.lazy", "Column.reverse", "Grid.reverse", "Image.label", "Text.minLines", "rank", "strongMatch", "chunk").associateWith { 11 } +
        mapOf("screenTop" to 12) +
        listOf(KEYBAR_FILE, "pressKey", "typeText", "latch", "android.modifiers", "onPress", "onRelease", "repeats").associateWith { 12 } +
        listOf("gapsIn", "gapsOut", "borderWidth").associateWith { 12 } +
        listOf(POST_METHOD, "toBase64", "fromBase64").associateWith { 12 } +
        listOf(SECRET, "Input.password").associateWith { 12 } +
        listOf("settings", VOLUME_STREAM, "notification(\"clear\")", "notification(\"action\")", "notification(\"reply\")").associateWith { 13 } +
        listOf("drag", "onDragEnd").associateWith { 13 } +
        listOf(PANEL_OPACITY).associateWith { 13 } +
        mapOf("android.network" to 13) +
        listOf("android.sim", "dnd", "notification(\"snooze\")", "notification(\"snoozeAll\")", "notification(\"unsnooze\")", "notification(\"unsnoozeAll\")", ANIMATE_OFFSET, TORCH_LEVEL).associateWith { 13 } +
        listOf("tileOpacity", "tileFrost").associateWith { 13 } +
        // owl 13: the private space's lock, settings and install button, for the drawer's private tab.
        mapOf("privateSpace" to 13) +
        mapOf(FACE_EDGE to 14, "screenLeft" to 14, "screenRight" to 14) +
        mapOf("ripple" to 14) +
        // owl 14 (this fork): sideways swipes, off home, where they turn pages; the drawer's tabs follow them.
        mapOf("onSwipe" to 14) +
        mapOf(PANEL_KEYBOARD to 15) +
        mapOf("pickImages" to 15) +
        listOf("android.speech", "speech").associateWith { 15 } +
        mapOf("android.power" to 15) +
        mapOf(STRINGS_DECL to 16, "lang" to 16) +
        mapOf("onPull" to 17) +
        listOf(HTTP_PIN, "ws", "send", ON_EACH).associateWith { 17 } +
        // owl 17 (this fork): other Android apps (Tasker, Home Assistant, KDE Connect): activities started and broadcasts
        // sent with extras, broadcasts heard, and values they set.
        listOf("intent", "broadcast", BROADCAST_SOURCE, EXTERNAL).associateWith { 17 } +
        // owl 17 (this fork): where the phone is, roughly, and the steps walked today, each behind a permission a tap asks
        // for; seeking in what's playing. Omalauncher has android.location from 18: a file of its for 18 runs here too.
        listOf("android.location", "android.steps", "permission", MEDIA_SEEK).associateWith { 17 } +
        // owl 17 (this fork): today's screen time per app, and focus mode: which profile is on, switched with focus(...);
        // usage access's settings.
        listOf("android.usage", "android.focus", "focus", "settings(\"usage\")", "appAction(\"timer\")").associateWith { 17 } +
        mapOf("Input.lines" to 18) +
        mapOf(HOME_LOCK to 18) +
        listOf("Browser", "web").associateWith { 18 } +
        // owl 18: asking for where the phone roughly is, as Omalauncher does; permission("location") is this fork's 17.
        mapOf("location" to 18) +
        listOf("android.airpods", "airpods").associateWith { 18 } +
        listOf("android.calendar", "calendar").associateWith { 18 } +
        // owl 18 (this fork): the launcher's SSH server, read, and switched from a tap.
        listOf("android.ssh", "ssh").associateWith { 18 } +
        mapOf(FRAME_RATE to 19) +
        mapOf("android.motion" to 21) +
        mapOf(EVERY_FRAME to 21) +
        mapOf("onTouch" to 22) +
        listOf("scene", "model", "cube", "plane", "sphere", "cylinder", "cone", "terrain", "mesh", "parseObj", "project", "turn", "dot", "cross", "norm", "dist").associateWith { 22 } +
        listOf(SHADER_IMAGE, SHADER_ARRAY).associateWith { 22 } +
        // owl 23: what's playing at another speed, and the player's own buttons (media("seek") is OmaLauncher++'s from 17).
        listOf("media(\"speed\")", "media(\"action\")").associateWith { 23 } +
        mapOf(HAPTIC_STRENGTH to 23) +
        listOf(STRIP_FILE, "android.strip", "Row.scroll").associateWith { 24 } +
        mapOf("volume(\"request\")" to 25) +
        mapOf("appAction(\"voice\")" to 26) +
        mapOf("Input.font" to 29) +
        listOf("android.calls", "calls").associateWith { 29 } +
        mapOf("paste" to 29) +
        listOf("android.sms", "sms").associateWith { 29 } +
        mapOf("launcher(\"lock\")" to 30) +
        listOf("screenRadius", RADIUS_SCREEN).associateWith { 31 } +
        listOf("pickImage", PICK_INTO_STATE).associateWith { 31 } +
        mapOf(STORE_ACTION to 32, WALLPAPER_FILE to 32) +
        listOf("android.acceleration", "android.environment", "android.compass", "steps", "android.motion.spin").associateWith { 33 } +
        mapOf("pixelIcons" to 34)

const val STORE_APP = "launcher:store"

internal const val STORE_ACTION = "appAction(…, \"$STORE_APP\")"

internal const val RTL_LEVEL = 27

internal val RTL_LANGUAGES = setOf("ar", "fa", "he", "ur", "ps", "sd", "ug", "yi", "dv", "ckb")

internal const val SHADER_IMAGE = "uniform shader"

internal const val SHADER_ARRAY = "an array uniform"

internal const val EVERY_FRAME = "every frame"

/** `source x = broadcast("…")`, named like this in [SINCE]; `broadcast` alone is the action that sends one. */
internal const val BROADCAST_SOURCE = "source … = broadcast(…)"

/** `source x = external`, named like this in [SINCE]. */
internal const val EXTERNAL = "external"
internal const val STRINGS_DECL = "strings { }"

internal const val ANIMATE_OFFSET = "animate offset"

/** media("seek", seconds), named like this in [SINCE]. */
internal const val MEDIA_SEEK = "media(\"seek\")"
internal const val VOLUME_STREAM = "volume(…, stream)"

internal const val TORCH_LEVEL = "torch(level)"

internal const val HAPTIC_STRENGTH = "haptic(strength)"

internal val VOLUME_STREAMS = setOf("media", "ring", "notification", "alarm")

internal const val SECRET = "secret"

internal const val HTTP_PIN = "pin:"

internal const val POST_METHOD = "method:"

internal val POST_METHODS = setOf("POST", "PUT", "PATCH", "DELETE")

internal const val FACE_FILE = "face \"…\" { }"

internal const val PANEL_FILE = "panel \"…\" { }"

internal const val PANEL_OPACITY = "panel opacity"

internal const val PANEL_KEYBOARD = "panel keyboard"

internal const val KEYBAR_FILE = "keybar \"…\" { }"

internal const val STRIP_FILE = "strip \"…\" { }"

internal const val WALLPAPER_FILE = "wallpaper \"…\" { }"

internal const val QUERY = "query"

internal const val GRADIENT_BACKGROUND = "a gradient background"

internal const val APP_STATUS_BAR = "an app's statusBar"

internal const val FRAME_RATE = "fps"

const val MAX_FPS = 60

internal const val HOME_LOCK = "lock"

internal const val FACE_EDGE = "a face's edge"
const val SCREEN_RADIUS = "screen"
internal const val RADIUS_SCREEN = "radius: screen"

internal const val FONT_FILE = "a font of its own"

internal const val CANVAS_TEXT_STYLE = "text(...) with font, fontWeight, italic or letterSpacing"

internal const val WEB_IMAGE = "an image from the web"

internal const val FMT_TIME_ZONE = "fmtTime with a time zone or language"

internal const val FLATTEN_DEPTH = "flatten with a depth"

internal const val ON_FIRST = "on … first"

internal const val ON_EACH = "on … each"

internal const val HANDLER_IF = "if in a handler"

internal const val HANDLER_LET = "let in a handler"

/** Names end up in a shell command, so the pattern is strict. */
internal val MANAGERS = mapOf("pacman" to Regex("[a-z0-9@_+][a-z0-9@._+-]*"))

internal val HANDLER_PARAMS =
    mapOf(
        "onTap" to listOf("x", "y"),
        "onLongPress" to listOf("x", "y"),
        "onPress" to listOf("x", "y", "repeat"),
        "onRelease" to emptyList(),
        "onDrag" to listOf("dx", "dy", "x", "y"),
        "onDragEnd" to listOf("vx", "vy"),
        // Sideways, as the finger lifts: `left` from right to left, `right` back.
        "onSwipe" to listOf("value"),
        "onTouch" to listOf("touches"),
        "onPull" to emptyList(),
        "onChange" to listOf("value"),
        "onSubmit" to listOf("value"),
        "onDismiss" to emptyList(),
        "onKey" to listOf("value"),
        "onNavigate" to listOf("value"),
        "onTitle" to listOf("value"),
        "onProgress" to listOf("value"),
    )

internal val HANDLER_KINDS =
    mapOf(
        "onChange" to setOf("Slider", "Input"),
        "onSubmit" to setOf("Input"),
        "onDismiss" to setOf("Popup"),
        "onPull" to setOf("Column", "Grid"),
        "onNavigate" to setOf("Browser"),
        "onTitle" to setOf("Browser"),
        "onProgress" to setOf("Browser"),
    )

internal val TRIGGER_PARAMS = mapOf("on" to listOf("value", "old"))

/** The compiler and WidgetInstance both check that only these work from anywhere, not only from onTap. */
val SPEECH_ANYWHERE = setOf("stop", "cancel")

/** Asked for only from a tap, never a press or a trigger: the compiler and WidgetInstance both check. */
val ASKS = setOf("location", "calendar", "airpods", "volume", "calls", "sms", "steps")

internal val ANDROID = setOf("battery", "device", "media", "notifications", "volume", "system", "network", "power", "sim", "alarm", "modes", "apps", "agents", "recent", "drawer", "modifiers", "speech", "location", "steps", "usage", "focus", "airpods", "calendar", "ssh", "motion", "strip", "calls", "sms", "acceleration", "environment", "compass")

/**
 * permission(...)'s words, each an Android permission a source needs: what android.location and android.steps read stays
 * unavailable until the user allows it, from a tap on a widget that explains why. location("request") asks for the same
 * one as permission("location"), and steps("request") as permission("steps").
 */
val PERMISSIONS = setOf("location", "steps")

internal class Words(
    val words: Set<String>,
    val message: String,
    val numbers: Boolean = false,
    val forms: Map<String, Pair<IntRange, String>> = emptyMap(),
)

internal val PASTE_HANDLERS = setOf("onTap", "onLongPress")

internal const val PICK_INTO_STATE = "x = pickImages()"

internal val CALL_HANDLERS = setOf("onTap", "onLongPress")

internal val SMS_HANDLERS = setOf("onTap", "onLongPress", "onSubmit")

internal val DELETE_HANDLERS = setOf("onTap", "onLongPress", "onDragEnd")

internal const val CALLS_COMMAND = "read the phone's calls and contacts, once you allow it"

internal const val SMS_COMMAND = "read your text messages, once you allow it"

internal const val SMS_SEND_COMMAND = "send text messages when you tap"

internal const val AIRPODS_COMMAND = "read and change the AirPods connected to the phone over Bluetooth, once you allow it"

/** What the store's review lists for a widget that reads the SSH server, from the source. */
internal const val SSH_READ = "read the launcher's SSH server: whether it's on, its port, the phone's addresses and the keys that may log in"

/** What the store's review lists for a widget that switches the SSH server with ssh(...). */
internal const val SSH_SWITCH = "turn the launcher's SSH server into Linux on and off"

/** ssh(...)'s words that open the server, which only a tap may: off works anywhere. */
val SSH_OPENS = setOf("on", "toggle")
internal val AIRPODS_MODES = setOf("off", "anc", "transparency", "adaptive")

internal val SETTINGS_PAGES = setOf("internet", "wifi", "bluetooth", "airplane", "data", "location", "cast", "nfc", "volume", "output", "sound", "dnd", "display", "dark", "battery", "notifications", "usage")

internal val ACTION_WORDS =
    mapOf(
        // seek takes where to go, in seconds from the start, speed how fast, action which of the app's buttons (seek since owl 17, speed and action since owl 23);
        // the others take nothing more.
        "media" to
            setOf("toggle", "play", "pause", "next", "previous", "open").let { plain ->
                Words(
                    plain + setOf("seek", "speed", "action"),
                    "media takes ${plain.joinToString()}, seek, speed or action",
                    forms =
                        plain.associateWith { 1..1 to "media(\"$it\")" } +
                            mapOf(
                                "seek" to (2..2 to "media(\"seek\", seconds)"),
                                "speed" to (2..2 to "media(\"speed\", 1.5)"),
                                "action" to (2..2 to "media(\"action\", a.id), with a from the source's actions"),
                            ),
                )
            },
        // Asked for from a tap, the system's dialog over the widget; after two refusals, the app's settings instead.
        "permission" to PERMISSIONS.let { Words(it, "permission takes ${it.joinToString()}") },
        "volume" to setOf("up", "down", "mute", "unmute", "toggle", "request").let { Words(it, "volume takes a level in percent, or ${it.joinToString()}", numbers = true) },
        "torch" to setOf("on", "off", "toggle").let { Words(it, "torch takes a brightness in percent, true, false, ${it.joinToString()}", numbers = true) },
        // Also what android.modes' dndAllows says, so dnd(m.dndAllows) sets back what it read.
        "dnd" to setOf("on", "off", "toggle", "all", "priority", "alarms", "none").let { Words(it, "dnd takes true, false, ${it.joinToString()}") },
        "notification" to
            Words(
                setOf("open", "dismiss", "clear", "action", "reply", "snooze", "snoozeAll", "unsnooze", "unsnoozeAll"),
                "notification takes open, dismiss, clear, action, reply, snooze, snoozeAll, unsnooze or unsnoozeAll",
                forms =
                    mapOf(
                        "open" to (2..2 to "notification(\"open\", key)"),
                        "dismiss" to (2..2 to "notification(\"dismiss\", key)"),
                        "clear" to (1..1 to "notification(\"clear\")"),
                        "action" to (3..3 to "notification(\"action\", key, i)"),
                        "reply" to (3..3 to "notification(\"reply\", key, text)"),
                        "snooze" to (3..3 to "notification(\"snooze\", key, seconds)"),
                        "snoozeAll" to (2..2 to "notification(\"snoozeAll\", seconds)"),
                        "unsnooze" to (2..2 to "notification(\"unsnooze\", key)"),
                        "unsnoozeAll" to (1..1 to "notification(\"unsnoozeAll\")"),
                    ),
            ),
        // Android's own touch feedback strengths.
        "haptic" to setOf("light", "medium", "strong").let { Words(it, "haptic takes ${it.joinToString()}, or nothing for medium") },
        // Android's panel (a sheet over home) where it has one, else its settings screen.
        "settings" to SETTINGS_PAGES.let { Words(it, "settings takes ${it.joinToString()}") },
        "appAction" to setOf("pin", "info", "uninstall", "remove", "edit", "voice", "share", "widgets", "timer").let { Words(it, "appAction takes ${it.joinToString()} and an app's key") },
        "workApps" to setOf("pause", "resume", "toggle").let { Words(it, "workApps takes ${it.joinToString()}") },
        "speech" to setOf("start", "stop", "toggle", "cancel").let { Words(it, "speech takes ${it.joinToString()}; what's heard is in source x = android.speech") },
        "latch" to KeyNames.latches.toSet().let { Words(it, "latch takes ${it.joinToString()}, and optionally once, locked or off") },
        "privateSpace" to setOf("lock", "unlock", "toggle", "settings", "install", "hide", "show").let { Words(it, "privateSpace takes ${it.joinToString()}") },
        "location" to setOf("request").let { Words(it, "location takes request; where the phone is is in source x = android.location") },
        "steps" to setOf("request").let { Words(it, "steps takes request; the steps are in source x = android.steps") },
        "calendar" to
            Words(
                setOf("request", "open"),
                "calendar takes request or open; the events are in source x = android.calendar",
                forms = mapOf("request" to (1..1 to "calendar(\"request\")"), "open" to (1..2 to "calendar(\"open\"), or calendar(\"open\", event)")),
            ),
        "sms" to
            Words(
                setOf("request", "send", "open"),
                "sms takes request, send or open; the texts are in source x = android.sms",
                forms =
                    mapOf(
                        "request" to (1..1 to "sms(\"request\")"),
                        "send" to (3..3 to "sms(\"send\", number, text), or sms(\"send\", thread, text)"),
                        "open" to (2..2 to "sms(\"open\", number), or sms(\"open\", thread)"),
                    ),
            ),
        "calls" to
            Words(
                setOf("request", "call", "open", "contact", "delete", "undo"),
                "calls takes request, call, open, contact, delete or undo; the calls and contacts are in source x = android.calls",
                forms =
                    mapOf(
                        "request" to (1..1 to "calls(\"request\")"),
                        "call" to (2..2 to "calls(\"call\", number), or calls(\"call\", entry)"),
                        "open" to (2..2 to "calls(\"open\", entry)"),
                        "contact" to (2..2 to "calls(\"contact\", entry), or calls(\"contact\", number)"),
                        "delete" to (2..2 to "calls(\"delete\", entry)"),
                        "undo" to (1..1 to "calls(\"undo\")"),
                    ),
            ),
        "web" to setOf("back", "forward", "reload", "stop").let { Words(it, "web takes ${it.joinToString()}") },
        // The launcher's SSH server, as its switch in settings › linux › ssh.
        "ssh" to setOf("on", "off", "toggle").let { Words(it, "ssh takes ${it.joinToString()}; the server's state is in source x = android.ssh") },
        "airpods" to
            Words(
                AIRPODS_MODES + setOf("next", "request", "connect", "conversation", "oneBud", "earDetection", "adaptiveLevel"),
                "airpods takes ${AIRPODS_MODES.joinToString()}, next, request, connect, conversation, oneBud, earDetection or adaptiveLevel",
                forms =
                    (AIRPODS_MODES + setOf("next", "request", "connect")).associateWith { 1..1 to "airpods(\"$it\")" } +
                        setOf("conversation", "oneBud", "earDetection").associateWith { 1..2 to "airpods(\"$it\"), or airpods(\"$it\", on)" } +
                        ("adaptiveLevel" to (2..2 to "airpods(\"adaptiveLevel\", level)")),
            ),
    )

internal val TILE = setOf("cols", "rows", "tileWidth", "tileHeight", "screenWidth", "screenHeight", "screenInset", "screenTop", "screenLeft", "screenRight", "screenRadius", "corners", "gapsIn", "gapsOut", "borderWidth", "tileOpacity", "tileFrost", "pixelIcons")

internal val NUMBERS = setOf("int", "round", "floor", "ceil", "abs", "fixed", "len", "count", "sum", "min", "max", "clamp")

internal val WIDGET_PROPS = setOf("size", "minSize", "page", "order", "padding", "background", "lock", "fps")

internal val FACE_PROPS = setOf("page", "order", "padding", "background", "statusBar", "edge", "lock", "fps")

internal val SHADER_IMAGE_RE = Regex("""\buniform\s+shader\s+(\w+)""")

internal val SHADER_ARRAY_RE = Regex("""\buniform\s+\w+\s+\w+\s*\[""")
