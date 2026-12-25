package dev.omalauncher.pp.widgets.lang

import java.util.Base64
import kotlin.reflect.KMutableProperty0

class Compiler private constructor(
    private val ast: WidgetAst,
    private val src: String,
    private val language: String,
) {
    companion object {
        const val MAX_NODES = 500

        const val MAX_SCREEN_NODES = 1000

        const val LEVEL = 35
        private const val MAX_ASSET_BYTES = 2 shl 20

        private const val MAX_PAGE = 1000

        private const val MAX_ICON_CHARS = 16 * 1024

        fun compile(
            src: String,
            language: String = textsLanguage(),
        ): Program =
            try {
                Compiler(Parser.parse(src), src, language).program()
            } catch (e: StackOverflowError) {
                throw CompileError("too deeply nested", 0)
            }

        const val LINUX = "linux"

        const val IF_LINUX = "if Linux is installed: "

        const val VALUE = "‹value›"

        const val NUMBER = "‹number›"

        private const val MAX_SHAPES = 8

        private const val MAX_BROWSERS = 2

        private const val MAX_SHADER_TEXTS = 64

        private val TIME_WORD = Regex("""\btime\b""")

        fun shaderReadsTime(code: String) = TIME_WORD.containsMatchIn(code)

        fun shaderImages(code: String): Set<String> = SHADER_IMAGE_RE.findAll(code).map { it.groupValues[1] }.toSet()

        private val FIXED_HOST = Regex("""^(https?|wss?)://[A-Za-z0-9.-]+(:[0-9]+)?(?=[/?#]|$)""")
    }

    private class Scope(
        val parent: Scope?,
        val names: List<String>,
        var visible: Int = names.size,
    )

    private class Component(
        val params: List<String>,
        val defaults: List<Ev?>,
        val body: List<WNode>,
    )

    private val root = Scope(null, emptyList())

    /** Per compile: its budget is never reset, and compiles run on several threads. */
    private val constHost = ConstHost()
    private val globals = ArrayList<Global?>()
    private val slots = HashMap<String, Int>()
    private val states = HashSet<String>()

    private val secrets = HashSet<String>()

    private var secretOk = false

    private var inUrl = false

    private var sent: HashSet<String>? = null

    private val secretHosts = HashMap<String, MutableSet<String>>()

    private inline fun <T> setting(
        flag: KMutableProperty0<Boolean>,
        f: () -> T,
    ): T {
        val was = flag.get()
        flag.set(true)
        try {
            return f()
        } finally {
            flag.set(was)
        }
    }

    private fun <T> withSecrets(f: () -> T): T = setting(::secretOk, f)

    private fun <T> inRequestUrl(f: () -> T): T = setting(::inUrl, f)

    private var wholeOnly = false

    private fun <T> whole(f: () -> T): T = setting(::wholeOnly, f)

    private fun <T> checking(f: () -> T): T {
        val was = sent
        sent = null
        try {
            return withSecrets(f)
        } finally {
            sent = was
        }
    }

    private fun <T> request(
        url: Expr,
        scope: Scope,
        f: () -> T,
    ): T {
        val was = sent
        val names = HashSet<String>()
        sent = names
        try {
            val out = f()
            if (names.isNotEmpty()) {
                val hosts = inRequestUrl { servers(url, scope, names.first()) }
                for (n in names) secretHosts.getOrPut(n) { HashSet() } += hosts
            }
            return out
        } finally {
            sent = was
        }
    }

    private fun servers(
        e: Expr,
        s: Scope,
        name: String,
    ): List<String> {
        if (e is Expr.Cond) return servers(e.a, s, name) + servers(e.b, s, name)
        if (reviewed(e, s) == Null) return emptyList()
        val host = server(e, s) ?: fail("$name is a secret, so the server it goes to is written out: \"https://api.example.com/…\", not a value", e.pos)
        if (host.startsWith("http://")) fail("$name is a secret, so it goes only to an https:// server, where nothing on the way can read it", e.pos)
        if (host.startsWith("ws://")) fail("$name is a secret, so it goes only to a wss:// server, where nothing on the way can read it", e.pos)
        return listOf(host)
    }

    private fun server(
        e: Expr,
        s: Scope,
    ): String? {
        val whole = constText(e, s)
        val start = whole ?: constantStart(e, s)
        return FIXED_HOST.find(start)?.takeIf { whole != null || it.range.last + 1 < start.length }?.value?.lowercase()
    }

    private fun requestUrl(
        what: String,
        name: String,
        e: Expr,
        scope: Scope,
    ): Ev =
        inRequestUrl {
            val url = whole { ex(e, scope) }
            val schemes = if (name == "ws") listOf("ws://", "wss://") else listOf("http://", "https://")
            (url.const as? Str)?.v?.let { v -> if (schemes.none { v.startsWith(it) }) fail("$name takes a ${schemes.joinToString(" or ")} URL", e.pos) }
            listUrl(what, e, url, scope)
            url
        }

    private val sources = HashSet<String>()
    private val components = HashMap<String, Component>()
    private val commands = LinkedHashSet<String>()
    private val warnings = LinkedHashSet<String>()

    private var texts: Map<String, Expr>? = null

    private var textsRtl = false

    private val scripts = LinkedHashSet<String>()

    private var guest = false
    private var animated = false
    private var terminal = false
    private var browser = false
    private val shaders = ArrayList<String?>()

    private var browsers = 0

    private var webAt: Int? = null

    private var repeated = 0
    private var nodes = 0
    private var maxNodes = MAX_NODES

    private var inScreen: Boolean? = null

    private val isFace = ast.kind == OwlKind.Face

    private val edgeFace = isFace && ast.body.props.any { p -> p.name == "edge" && ((p.value as? Expr.Lit)?.value as? Bool)?.v == true }

    private var screenAction: Int? = null

    private var chance = false

    private var openScreen: Int? = null

    private var inScene = false

    private var reviewing = false

    private var needs: Triple<Int, String, Int>? = null

    private var watched: String? = null

    private fun since(
        feature: String,
        pos: Int,
    ) {
        val v = SINCE[feature] ?: return
        if (v > (needs?.first ?: 1)) needs = Triple(v, feature, pos)
    }

    private fun <T> chancy(f: () -> T): T = setting(::chance, f)

    private fun fail(
        msg: String,
        pos: Int,
    ): Nothing = throw CompileError(msg, pos)

    private fun program(): Program {
        val body = ast.body
        val levelField = body.decls.filterIsInstance<Decl.Meta>().flatMap { it.fields }.firstOrNull { it.name == "owl" }
        val level = levelField?.let { constant(it.value, "meta values").num()?.toInt() ?: fail("owl: takes a number, like owl: 1", it.pos) } ?: 1
        if (level > LEVEL) fail("this widget needs owl $level; the launcher supports up to $LEVEL, so update the launcher", levelField!!.pos)
        if (body.animations.isNotEmpty()) fail("animate belongs inside a node", body.animations[0].pos)
        if (ast.kind == OwlKind.Wallpaper) checkWallpaper(body)
        if (ast.kind == OwlKind.Widget || isFace) {
            for (h in body.handlers) if (h.name != "onTap") fail("a ${ast.kind.word} only takes onTap at the top level", h.pos)
        }

        for (d in body.decls) {
            if (d !is Decl.Meta && d !is Decl.Trigger && d.name in slots) fail("'${d.name}' is already declared", d.pos)
            when (d) {
                is Decl.Source -> reserve(d.name, d.pos).also { sources += d.name }
                is Decl.State ->
                    reserve(d.name, d.pos).also {
                        states += d.name
                        if (d.secret) {
                            since(SECRET, d.pos)
                            secrets += d.name
                        }
                    }
                is Decl.Asset -> reserve(d.name, d.pos)
                else -> {}
            }
        }
        for (d in body.decls) {
            when (d) {
                is Decl.Source -> globals[slots[d.name]!!] = source(d)
                is Decl.State -> globals[slots[d.name]!!] = Global.State(d.name, chancy { ex(d.init, root) }, d.persist, d.secret)
                is Decl.Asset -> globals[slots[d.name]!!] = asset(d)
                is Decl.Let -> {
                    val g = let(d)
                    reserve(d.name, d.pos)
                    globals[slots[d.name]!!] = g
                }
                is Decl.Component -> {
                    if (d.name in components || d.name in KINDS) fail("'${d.name}' is already a node", d.pos)
                    components[d.name] = component(d)
                }
                is Decl.Strings -> {
                    val g = strings(d)
                    reserve(d.name, d.pos)
                    globals[slots[d.name]!!] = g
                }
                is Decl.Meta, is Decl.Requires, is Decl.Trigger -> {}
            }
        }
        val triggers = body.decls.filterIsInstance<Decl.Trigger>().map(::trigger)

        val props = body.props.associateBy { it.name }
        val meta = body.decls.filterIsInstance<Decl.Meta>().flatMap { it.fields }.associate { it.name to constant(it.value, "meta values") }
        val requires = requires(body.decls.filterIsInstance<Decl.Requires>().flatMap { it.fields })
        if (ast.kind == OwlKind.App) return app(body, meta, level, requires, globals.map { it!! }, triggers)
        if (ast.kind == OwlKind.Panel) return panel(body, meta, level, requires, globals.map { it!! }, triggers)
        if (ast.kind == OwlKind.Keybar || ast.kind == OwlKind.Strip) return bar(body, meta, level, requires, globals.map { it!! }, triggers)
        if (ast.kind == OwlKind.Wallpaper) return wallpaper(body, meta, level, globals.map { it!! }, triggers)
        val allowed = if (isFace) FACE_PROPS else WIDGET_PROPS
        for (p in body.props) {
            if (p.name !in allowed) fail("unknown ${ast.kind.word} property '${p.name}' (${allowed.joinToString()})", p.pos)
        }
        if (isFace) {
            since(FACE_FILE, 0)
            maxNodes = MAX_SCREEN_NODES
        }
        val screens = body.items.filter { it is Item.Node && it.type == "screen" }.map { it as Item.Node }
        if (screens.size > 1) fail("a ${ast.kind.word} has one screen { }", screens[1].pos)
        inScreen = false
        val rootNodes = items(body.items - screens.toSet(), root, Children.UI)
        if (rootNodes.isEmpty()) fail("a widget needs at least one node, like Text { text: \"hi\" }", 0)
        val tileNodes = nodes
        val screen = screens.firstOrNull()?.let { screen(it) }
        val onTap = body.handlers.firstOrNull()?.let { handler(it, root) }
        if (screen == null) screenAction?.let { fail("screen() and close() need a screen { } block in the widget", it) }
        val background = props["background"]?.let { if (gradient(it.value)) since(GRADIENT_BACKGROUND, it.pos); ex(it.value, root) }
        val statusBar = props["statusBar"]?.let { ex(it.value, root) }
        val lock =
            props["lock"]?.let { p ->
                since(HOME_LOCK, p.pos)
                ex(p.value, root).also { if (it.const != null) fail("lock holds the home screen still while what it says is true, so it's something that changes, like lock: playing, not a fixed value", p.pos) }
            }
        val fps = props["fps"]?.let(::frameRate)
        val edge =
            props["edge"]?.let { p ->
                since(FACE_EDGE, p.pos)
                ((p.value as? Expr.Lit)?.value as? Bool)?.v ?: fail("edge is true or false, not an expression", p.pos)
            } ?: false
        finish(level)

        return Program(
            name = ast.name ?: "widget",
            meta = meta,
            level = level,
            rtl = level >= RTL_LEVEL && textsRtl,
            size = props["size"]?.let { cells(it) },
            statusBar = statusBar,
            lock = lock,
            fps = fps,
            edge = edge,
            kind = ast.kind,
            minSize = props["minSize"]?.let { cells(it) } ?: (1 to 1),
            page = props["page"]?.let { constInt(it) }?.let { if (isFace) it.coerceIn(-MAX_PAGE, MAX_PAGE) else it.coerceIn(1, MAX_PAGE) } ?: if (isFace) 0 else 1,
            order = props["order"]?.let { constInt(it) } ?: 0,
            padding = props["padding"]?.let { constant(it.value, "padding").num() } ?: 12.0,
            background = background,
            globals = globals.map { it!! },
            root = rootNodes,
            screen = screen?.first,
            screenTitle = screen?.second,
            onTap = onTap,
            triggers = triggers,
            commands = commands.toList(),
            secretHosts = secretHosts.mapValues { it.value.sorted() },
            warnings = warnings.toList(),
            requires = requires,
            needsLinux = guest || requires.isNotEmpty(),
            programs = scripts.flatMap(ShellWords::programs).toSortedSet(),
            animated = animated,
            terminal = terminal,
            browser = browser,
            shaders = shaders,
            nodeCount = tileNodes,
        )
    }

    private fun finish(level: Int) {
        needs?.let { (v, feature, pos) -> if (level < v) fail("$feature needs owl $v: add meta { owl: $v }", pos) }
        webAt?.let { if (!browser) fail("web(...) steers this file's Browser, and it has none: add Browser { url: \"https://host/page\" }", it) }
    }

    private fun frameRate(p: Prop): Ev {
        since(FRAME_RATE, p.pos)
        val e = ex(p.value, root)
        val c = e.const
        if (c != null && (c !is Num || c.v < 1 || c.v > MAX_FPS)) fail("fps is a number of frames a second, from 1 to $MAX_FPS, like fps: 10 or fps: playing ? 30 : 10", p.pos)
        return e
    }

    private fun app(
        body: Body,
        meta: Map<String, Value>,
        level: Int,
        requires: Map<String, List<String>>,
        globals: List<Global>,
        triggers: List<Trigger>,
    ): Program {
        since("app \"…\" { }", 0)
        for (p in body.props) if (p.name !in setOf("title", "icon", "back", "edge", "statusBar", "fps")) fail("an app only takes title, icon, back, edge, statusBar and fps (no size or page: it isn't a tile)", p.pos)
        val statusBar = body.props.firstOrNull { it.name == "statusBar" }?.let { since(APP_STATUS_BAR, it.pos); ex(it.value, root) }
        val edge =
            body.props.firstOrNull { it.name == "edge" }?.let { p ->
                ((p.value as? Expr.Lit)?.value as? Bool)?.v ?: fail("edge is true or false, not an expression", p.pos)
            } ?: false
        val iconProp = body.props.firstOrNull { it.name == "icon" }
        val iconImage =
            (iconProp?.value as? Expr.Name)?.let { n ->
                (globals.firstOrNull { it is Global.Asset && it.name == n.name } as? Global.Asset)?.bytes
                    ?: fail("icon names an asset: asset logo = base64\"...\" and icon: logo", n.pos)
            }
        val icon =
            iconProp?.takeIf { iconImage == null }?.let { p ->
                val svg = ((p.value as? Expr.Lit)?.value as? Str)?.v?.trim()
                    ?: fail("icon is an SVG in a string (icon: \"\"\"<svg ...>...</svg>\"\"\") or an asset's name (icon: logo)", p.pos)
                if (!svg.startsWith("<svg") || !svg.endsWith("</svg>")) fail("icon should be one <svg>...</svg> element", p.pos)
                if (svg.length > MAX_ICON_CHARS) fail("icon is over ${MAX_ICON_CHARS / 1024} KB; keep it a simple shape, or use a PNG asset", p.pos)
                svg
            }
        body.handlers.firstOrNull { it.name != "onBack" }?.let { fail("handlers go on the nodes inside an app; only onBack goes at its top", it.pos) }
        val backProp = body.props.firstOrNull { it.name == "back" }
        val onBackHandler = body.handlers.firstOrNull { it.name == "onBack" }
        if ((backProp == null) != (onBackHandler == null)) {
            fail("back and onBack go together: back: view != \"list\" says when Back goes up a level, onBack: view = \"list\" does it", (backProp?.pos ?: onBackHandler!!.pos))
        }
        body.items.firstOrNull { it is Item.Node && it.type == "screen" }?.let { fail("an app is a screen already: put its nodes at the top, without screen { }", it.pos) }
        nodes = 0
        maxNodes = MAX_SCREEN_NODES
        inScreen = true
        val tree = items(body.items, root, Children.UI)
        if (tree.isEmpty()) fail("an app needs at least one node, like Text { text: \"hi\" }", 0)
        openScreen?.let { fail("screen() opens a widget's screen { }; an app is open already, and close() closes it", it) }
        val title = body.props.firstOrNull { it.name == "title" }?.let { ex(it.value, root) }
        val back = backProp?.let { ex(it.value, root) }
        val onBack = onBackHandler?.let { handler(it, root) }
        val fps = body.props.firstOrNull { it.name == "fps" }?.let(::frameRate)
        finish(level)
        return Program(
            name = ast.name ?: "app",
            meta = meta,
            level = level,
            rtl = level >= RTL_LEVEL && textsRtl,
            globals = globals,
            screen = tree,
            screenTitle = title,
            back = back,
            onBack = onBack,
            edge = edge,
            statusBar = statusBar,
            fps = fps,
            triggers = triggers,
            commands = commands.toList(),
            secretHosts = secretHosts.mapValues { it.value.sorted() },
            warnings = warnings.toList(),
            requires = requires,
            needsLinux = guest || requires.isNotEmpty(),
            programs = scripts.flatMap(ShellWords::programs).toSortedSet(),
            animated = animated,
            terminal = terminal,
            browser = browser,
            shaders = shaders,
            nodeCount = nodes,
            kind = ast.kind,
            icon = icon,
            iconImage = iconImage,
        )
    }

    private fun panel(
        body: Body,
        meta: Map<String, Value>,
        level: Int,
        requires: Map<String, List<String>>,
        globals: List<Global>,
        triggers: List<Trigger>,
    ): Program {
        since(PANEL_FILE, 0)
        body.props.firstOrNull { it.name !in setOf("enter", "opacity", "keyboard", "bar", "fps") }?.let {
            fail("a panel only takes enter (what the prompt bar says Enter does), opacity (how much it covers home), keyboard (whether the keyboard comes up as it opens), bar (how the prompt bar looks under it) and fps (how often it animates); the launcher frames it, and gesture settings pick which swipe opens it", it.pos)
        }
        body.handlers.firstOrNull { it.name != "onSubmit" && it.name != "onKey" }?.let {
            fail("handlers go on the nodes inside a panel; only onSubmit (Enter in the prompt bar) and onKey (its arrow and Tab keys) go at its top", it.pos)
        }
        body.items.firstOrNull { it is Item.Node && it.type == "screen" }?.let { fail("a panel is a screen already: put its nodes at the top, without screen { }", it.pos) }
        nodes = 0
        maxNodes = MAX_SCREEN_NODES
        inScreen = true
        val tree = items(body.items, root, Children.UI)
        if (tree.isEmpty()) fail("a panel needs at least one node, like Text { text: \"hi\" }", 0)
        openScreen?.let { fail("screen() opens a widget's screen { }; a panel is open already, and close() closes it", it) }
        val onSubmit = body.handlers.firstOrNull { it.name == "onSubmit" }?.let { handler(it, root) }
        val onKey = body.handlers.firstOrNull { it.name == "onKey" }?.let { since("onKey", it.pos); handler(it, root) }
        val enter = body.props.firstOrNull { it.name == "enter" }?.let { ex(it.value, root) }
        val opacity =
            body.props.firstOrNull { it.name == "opacity" }?.let {
                since(PANEL_OPACITY, it.pos)
                val e = ex(it.value, root)
                val n = e.const?.let { c -> (c as? Num)?.v ?: Double.NaN }
                if (n != null && n !in 0.0..1.0) fail("a panel's opacity is from 0 (home shows through) to 1 (solid)", it.pos)
                e
            }
        val keyboard =
            body.props.firstOrNull { it.name == "keyboard" }?.let {
                since(PANEL_KEYBOARD, it.pos)
                ((it.value as? Expr.Lit)?.value as? Bool)?.v ?: fail("keyboard is true or false, not an expression", it.pos)
            } ?: true
        val bar =
            body.props.firstOrNull { it.name == "bar" }?.let {
                since(PANEL_BAR, it.pos)
                val look = it.value as? Expr.MapLit ?: fail("bar is a map, like {background: surface, color: foreground}", it.pos)
                look.entries.firstOrNull { (key) -> key !in PANEL_BAR_KEYS }?.let { (key) -> fail("bar has no '$key'; it takes ${PANEL_BAR_KEYS.joinToString()}", it.pos) }
                spanFonts(look, root)
                ex(look, root)
            }
        val fps = body.props.firstOrNull { it.name == "fps" }?.let(::frameRate)
        finish(level)
        return Program(
            name = ast.name ?: "panel",
            meta = meta,
            level = level,
            rtl = level >= RTL_LEVEL && textsRtl,
            globals = globals,
            screen = tree,
            onSubmit = onSubmit,
            onKey = onKey,
            enter = enter,
            opacity = opacity,
            keyboard = keyboard,
            bar = bar,
            fps = fps,
            triggers = triggers,
            commands = commands.toList(),
            secretHosts = secretHosts.mapValues { it.value.sorted() },
            warnings = warnings.toList(),
            requires = requires,
            needsLinux = guest || requires.isNotEmpty(),
            programs = scripts.flatMap(ShellWords::programs).toSortedSet(),
            animated = animated,
            terminal = terminal,
            shaders = shaders,
            nodeCount = nodes,
            kind = ast.kind,
        )
    }

    private fun bar(
        body: Body,
        meta: Map<String, Value>,
        level: Int,
        requires: Map<String, List<String>>,
        globals: List<Global>,
        triggers: List<Trigger>,
    ): Program {
        val keys = ast.kind == OwlKind.Keybar
        since(if (keys) KEYBAR_FILE else STRIP_FILE, 0)
        body.props.firstOrNull()?.let {
            fail(if (keys) "a key bar takes no properties; the launcher puts it over the keyboard, as tall as its nodes" else "a strip takes no properties; the launcher puts it above the prompt bar, as tall as its nodes", it.pos)
        }
        body.handlers.firstOrNull()?.let { fail(if (keys) "handlers go on the keys inside, like onPress: pressKey(\"esc\")" else "handlers go on the nodes inside, like onTap: open(a.key)", it.pos) }
        body.items.firstOrNull { it is Item.Node && it.type == "screen" }?.let { fail("a ${if (keys) "key bar" else "strip"} has no screen { }: its nodes are the bar", it.pos) }
        nodes = 0
        maxNodes = MAX_SCREEN_NODES
        inScreen = true
        val tree = items(body.items, root, Children.UI)
        if (tree.isEmpty()) {
            fail(if (keys) "a key bar needs at least one node, like Button { text: \"esc\"; onPress: pressKey(\"esc\") }" else "a strip needs at least one node, like Row { for a in s.apps key a.key { Image { src: a.icon; size: 40; onTap: open(a.key) } } }", 0)
        }
        (screenAction ?: openScreen)?.let {
            fail("screen() and close() open and close a widget's screen { }; " + if (keys) "the key bar comes and goes with the keyboard" else "the strip stays on home", it)
        }
        finish(level)
        return Program(
            name = ast.name ?: ast.kind.word,
            meta = meta,
            level = level,
            rtl = level >= RTL_LEVEL && textsRtl,
            globals = globals,
            screen = tree,
            triggers = triggers,
            commands = commands.toList(),
            secretHosts = secretHosts.mapValues { it.value.sorted() },
            warnings = warnings.toList(),
            requires = requires,
            needsLinux = guest || requires.isNotEmpty(),
            programs = scripts.flatMap(ShellWords::programs).toSortedSet(),
            animated = animated,
            terminal = terminal,
            shaders = shaders,
            nodeCount = nodes,
            kind = ast.kind,
        )
    }

    private fun wallpaper(
        body: Body,
        meta: Map<String, Value>,
        level: Int,
        globals: List<Global>,
        triggers: List<Trigger>,
    ): Program {
        since(WALLPAPER_FILE, 0)
        nodes = 0
        maxNodes = MAX_SCREEN_NODES
        val tree = items(body.items, root, Children.UI)
        if (tree.isEmpty()) fail("a wallpaper needs at least one node, like Shader { fill: true; code: ... }", 0)
        val props = body.props.associateBy { it.name }
        val background = props["background"]?.let { ex(it.value, root) }
        val padding = props["padding"]?.let { constant(it.value, "padding").num() } ?: 0.0
        val fps = props["fps"]?.let(::frameRate)
        finish(level)
        return Program(
            name = ast.name ?: ast.kind.word,
            meta = meta,
            level = level,
            rtl = level >= RTL_LEVEL && textsRtl,
            padding = padding,
            background = background,
            fps = fps,
            globals = globals,
            root = tree,
            triggers = triggers,
            commands = commands.toList(),
            warnings = warnings.toList(),
            requires = emptyMap(),
            needsLinux = false,
            programs = emptySet(),
            animated = animated,
            shaders = shaders,
            nodeCount = nodes,
            kind = ast.kind,
        )
    }

    private fun screen(n: Item.Node): Pair<List<WNode>, Ev?> {
        since("screen", n.pos)
        val body = n.body
        for (p in body.props) if (p.name != "title") fail("a screen only takes title (its nodes go inside it)", p.pos)
        body.handlers.firstOrNull()?.let { fail("handlers go on the nodes inside a screen", it.pos) }
        body.animations.firstOrNull()?.let { fail("animate belongs inside a node", it.pos) }
        nodes = 0
        maxNodes = MAX_SCREEN_NODES
        inScreen = true
        val tree = items(body.items, root, Children.UI)
        if (tree.isEmpty()) fail("a screen needs at least one node", n.pos)
        return tree to body.props.firstOrNull()?.let { ex(it.value, root) }
    }

    private fun reserve(
        name: String,
        pos: Int,
    ): Int {
        if (name in Builtins.theme || name in Builtins.constants || name == "time") fail("'$name' is a built-in name", pos)
        slots[name] = globals.size
        globals += null
        return globals.size - 1
    }

    private fun listCommand(
        e: Expr,
        ev: Ev,
        s: Scope,
        what: String,
        prefix: String = "",
    ) {
        (reviewed(e, s) as? Str)?.v?.let {
            scripts += it
            commands += prefix + it
            return
        }
        val shapes =
            runningBranches(e, s)
                .flatMap { shapes(it, s) ?: return built(prefix, what) }
                .distinct()
                .takeIf { it.size <= MAX_SHAPES && it.all(ShellWords::quotable) }
        if (shapes == null) {
            commands += "$prefix$what built from widget values"
            return
        }
        for (shape in shapes) {
            scripts += shape.replace(VALUE, "\"\$v\"").replace(NUMBER, "0")
            commands += prefix + shape
        }
    }

    private fun built(
        prefix: String,
        what: String,
    ) {
        commands += "$prefix$what built from widget values"
    }

    private fun runningBranches(
        e: Expr,
        s: Scope,
    ): List<Expr> =
        when {
            e is Expr.Cond -> runningBranches(e.a, s) + runningBranches(e.b, s)
            reviewed(e, s) == Null -> emptyList()
            else -> listOf(e)
        }

    private fun shapes(
        e: Expr,
        s: Scope,
        value: String = "sh",
    ): List<String>? {
        reviewed(e, s)?.let { c ->
            return if (c is Str || c is Num) listOf(c.toString()) else if (c == Null && value == "enc") emptyList() else null
        }
        fun capped(l: List<String>) = l.distinct().takeIf { it.size <= MAX_SHAPES }

        fun join(
            a: List<String>,
            b: List<String>,
        ) = capped(a.flatMap { x -> b.map { x + it } })
        val out =
            when (e) {
                is Expr.Interp -> e.parts.fold(listOf("")) { acc, p -> join(acc, shapes(p, s, value) ?: return null) ?: return null }
                is Expr.Binary -> if (e.op == "+") join(shapes(e.a, s, value) ?: return null, shapes(e.b, s, value) ?: return null) else null
                is Expr.Cond -> capped((shapes(e.a, s, value) ?: return null) + (shapes(e.b, s, value) ?: return null))
                is Expr.Call -> if (e.name == value) listOf(VALUE) else if (e.name in NUMBERS) listOf(NUMBER) else null
                is Expr.Name -> constText(e, s)?.let { listOf(it) }
                else -> null
            }
        return out?.let(::capped)
    }

    /** https only: file:, content:, javascript: and data: say where a file is or run code, and http sends the page in the clear. */
    private fun browserUrl(
        e: Expr,
        ev: Ev,
        s: Scope,
    ) {
        if (e is Expr.Cond) return listOf(e.a, e.b).forEach { browserUrl(it, ex(it, s), s) }
        val whole = constText(e, s)
        val start = whole ?: constantStart(e, s)
        if (start.startsWith("http://")) fail("a Browser loads over https only", e.pos)
        if (start.isNotEmpty() && !start.startsWith("https://")) {
            fail("a Browser loads pages from the web, so https:// only: not file:, content:, javascript: or data:", e.pos)
        }
        if (ev.const == Null) return
        val listed =
            whole?.let { listOf(it) }
                ?: shapes(e, s, "enc")?.takeIf { it.isNotEmpty() && it.all(FIXED_HOST::containsMatchIn) }
        if (listed == null) {
            val (msg, pos) = urlWarning(e, s) ?: ("a Browser's url is https:// at a host written in the file, with its values put through enc()" to e.pos)
            fail(msg, pos)
        }
        listed.forEach { commands += "browser GET $it" }
    }

    private fun webFile(
        e: Expr,
        s: Scope,
        what: String,
    ) {
        if (e is Expr.Cond) return listOf(e.a, e.b).forEach { webFile(it, s, what) }
        val whole = constText(e, s)
        val start = whole ?: constantStart(e, s)
        if (start.startsWith("http://")) fail("${what}s load over https only", e.pos)
        if (!start.startsWith("https://")) return
        if (ast.kind == OwlKind.Wallpaper) fail("a wallpaper loads nothing from the web: keep the $what in the file, as asset name = base64\"...\"", e.pos)
        if (what == "image") since(WEB_IMAGE, e.pos)
        commands += "$what GET " + (whole ?: "$start…")
    }

    /**
     * A font only known at run time needs no level: widgets from before owl 10 pick a word that way, and below 10 one
     * that turns out to be a file draws in the launcher's font.
     */
    private fun font(
        e: Expr,
        s: Scope,
    ) {
        if (e is Expr.Cond) return listOf(e.a, e.b).forEach { font(it, s) }
        val words = ENUMS.getValue("font")
        if (e is Expr.Name && e.name in words) return
        val text = constText(e, s)
        if (text in words) return
        val asset = e is Expr.Name && globals.any { it is Global.Asset && it.name == e.name }
        if (text != null || asset || e is Expr.Interp) since(FONT_FILE, e.pos)
        webFile(e, s, "font")
    }

    private fun spanFonts(
        e: Expr,
        s: Scope,
    ) {
        when (e) {
            is Expr.ListLit -> e.items.forEach { spanFonts(it, s) }
            is Expr.MapLit -> e.entries.firstOrNull { it.first == "font" }?.let { font(it.second, s) }
            is Expr.Cond -> listOf(e.a, e.b).forEach { spanFonts(it, s) }
            else -> {}
        }
    }

    private fun constantStart(
        e: Expr,
        s: Scope,
    ): String =
        when (e) {
            is Expr.Interp -> {
                val out = StringBuilder()
                for (p in e.parts) {
                    val c = constText(p, s) ?: return out.append(constantStart(p, s)).toString()
                    out.append(c)
                }
                out.toString()
            }
            is Expr.Binary -> if (e.op == "+") constText(e.a, s)?.let { it + constantStart(e.b, s) } ?: constantStart(e.a, s) else ""
            else -> constText(e, s).orEmpty()
        }

    private fun constText(
        e: Expr,
        s: Scope,
    ): String? {
        if (e is Expr.Interp) return e.parts.map { constText(it, s) ?: return null }.joinToString("")
        val c = reviewed(e, s) ?: (e as? Expr.Name)?.let { n -> (lookup(n.name, s) as? Ref.Slot)?.let { (globals[it.index] as? Global.Let)?.value?.const } }
        return if (c is Str || c is Num) c.toString() else null
    }

    private fun shaderTexts(
        e: Expr,
        s: Scope,
    ): List<String>? =
        when {
            e is Expr.Cond -> (shaderTexts(e.a, s) ?: return null) + (shaderTexts(e.b, s) ?: return null)
            e is Expr.Binary && e.op == "+" -> {
                val a = shaderTexts(e.a, s) ?: return null
                val b = shaderTexts(e.b, s) ?: return null
                a.flatMap { x -> b.map { x + it } }.take(MAX_SHADER_TEXTS)
            }
            else -> constText(e, s)?.let(::listOf)
        }

    private fun constant(
        e: Expr,
        what: String,
    ): Value = ex(e, root).const ?: fail("$what must be constant", e.pos)

    private fun constInt(p: Prop) = constant(p.value, p.name).num()?.toInt() ?: fail("${p.name} must be a number", p.pos)

    private fun cells(p: Prop): Pair<Int, Int> {
        val v = constant(p.value, p.name) as? Lst
        val w = v?.items?.getOrNull(0)?.num()?.toInt()
        val h = v?.items?.getOrNull(1)?.num()?.toInt()
        if (v?.items?.size != 2 || w == null || h == null) fail("${p.name} is columns x rows, like 3x2", p.pos)
        return w.coerceAtLeast(1) to h.coerceAtLeast(1)
    }

    private fun source(d: Decl.Source): Global.Source {
        val e = d.expr
        if (d.status && !(e is Expr.Call && e.name in setOf("cmd", "http", "ws"))) fail("status only works on cmd(...), http(...) and ws(...)", d.pos)
        if (d.optional) {
            if (!(e is Expr.Call && e.name in setOf("cmd", "stream", "file"))) fail("optional only works on cmd(...), stream(...) and file(...), which need Linux", d.pos)
            since("optional", d.pos)
        }
        val listed = if (d.optional) IF_LINUX else ""
        val every = d.every?.let { constant(it, "every").num() }?.takeIf { !it.isNaN() }
        val timeout = d.timeout?.let { constant(it, "timeout").num()?.toInt() } ?: 10
        return when {
            e is Expr.Call && e.name == "http" -> {
                if (e.args.size !in 1..2) fail("http(\"https://...\") takes a URL and optionally a map of headers", e.pos)
                onlyNamed(e, "pin")
                request(e.args[0], root) {
                    val url = requestUrl("http GET", "http", e.args[0], root)
                    val headers = e.args.getOrNull(1)?.let { withSecrets { ex(it, root) } }
                    Global.Source(d.name, "http", url, (every ?: 60.0).coerceAtLeast(5.0), d.json, timeout.coerceIn(1, 300), d.status, headers, pin = pin(e, url, root))
                }
            }
            e is Expr.Call && e.name == "ws" -> {
                if (e.args.size !in 1..2) fail("ws(\"wss://...\") takes a URL and optionally a map of headers", e.pos)
                if (d.every != null || d.timeout != null) fail("ws(...) listens for messages; it takes no every or timeout", d.pos)
                onlyNamed(e, "pin")
                since("ws", e.pos)
                request(e.args[0], root) {
                    val url = requestUrl("websocket", "ws", e.args[0], root)
                    val headers = e.args.getOrNull(1)?.let { withSecrets { ex(it, root) } }
                    Global.Source(d.name, "ws", url, 0.0, d.json, 0, d.status, headers, pin = pin(e, url, root))
                }
            }
            e is Expr.Call && e.name in setOf("cmd", "stream") -> {
                if (e.args.size != 1 || e.named.isNotEmpty()) fail("${e.name}(\"command\") takes one command", e.pos)
                val arg = whole { ex(e.args[0], root) }
                listCommand(e.args[0], arg, root, "${e.name}(…)", listed)
                if (!d.optional) guest = true
                Global.Source(d.name, e.name, arg, (every ?: 60.0).coerceAtLeast(1.0), d.json, timeout.coerceIn(1, 300), d.status, optional = d.optional)
            }
            e is Expr.Call && e.name == "file" -> {
                if (e.args.size != 1 || e.named.isNotEmpty()) fail("file(\"~/path\") takes one path", e.pos)
                if (d.every != null || d.timeout != null) fail("file(...) updates when the file changes; it takes no every or timeout", d.pos)
                val path = whole { ex(e.args[0], root) }
                (path.const as? Str)?.v?.let { if (!it.startsWith("/") && !it.startsWith("~/")) fail("file takes a path starting with / or ~/", e.args[0].pos) }
                commands += listed + "read file " + ((path.const as? Str)?.v ?: "(a path built from widget values)")
                since("file", e.pos)
                if (!d.optional) guest = true
                Global.Source(d.name, "file", path, 0.0, d.json, 0, optional = d.optional)
            }
            e is Expr.Call && e.name == "broadcast" -> {
                if (e.args.size != 1 || e.named.isNotEmpty()) fail("broadcast(\"action\") hears the broadcasts other apps send with that action, or with any of a list of them", e.pos)
                if (d.every != null || d.timeout != null || d.json) fail("broadcast(...) hears broadcasts as they come; it takes no every, timeout or json", d.pos)
                since(BROADCAST_SOURCE, e.pos)
                val actions =
                    when (val v = constant(e.args[0], "broadcast's action")) {
                        is Str -> listOf(v.v)
                        is Lst -> v.items.map { (it as? Str)?.v ?: fail("broadcast's actions are text, like \"net.dinglisch.android.tasker.MY_EVENT\"", e.args[0].pos) }
                        else -> fail("broadcast takes an action, like \"net.dinglisch.android.tasker.MY_EVENT\", or a list of them", e.args[0].pos)
                    }
                if (actions.isEmpty()) fail("broadcast takes at least one action", e.args[0].pos)
                for (a in actions) {
                    if (!Intents.ACTION.matches(a)) fail("'$a' isn't an intent action: dotted names, like net.dinglisch.android.tasker.MY_EVENT", e.args[0].pos)
                    if (Intents.own(a)) fail("the launcher's own actions aren't for widgets to hear", e.args[0].pos)
                    commands += "hear broadcasts any app sends: $a"
                }
                Global.Source(d.name, "broadcast", Ev.of(Lst(actions.map(::Str))), 0.0, false, 0)
            }
            e is Expr.Name && e.name == "external" -> {
                if (d.every != null || d.timeout != null || d.json) fail("external is what other apps set, as they set it; it takes no every, timeout or json", d.pos)
                since(EXTERNAL, e.pos)
                commands += "take values other apps set, once you allow it in settings"
                Global.Source(d.name, "external", null, 0.0, false, 0)
            }
            e is Expr.Name && e.name == "clock" -> Global.Source(d.name, "clock", null, (every ?: 1.0).coerceAtLeast(0.1), false, 0)
            e is Expr.Member && (e.e as? Expr.Name)?.name == "android" -> {
                if (e.name !in ANDROID) fail("unknown android source '${e.name}' (${ANDROID.joinToString()})", e.pos)
                since("android.${e.name}", e.pos)
                if (e.name == "notifications") commands += PhoneAccess.Notifications.text
                if (e.name == "apps") commands += PhoneAccess.Apps.text
                if (e.name == "recent" || e.name == "strip") commands += PhoneAccess.Recent.text
                if (e.name == "drawer") commands += PhoneAccess.Drawer.text
                if (e.name == "speech") commands += PhoneAccess.Speech.text
                if (e.name == "location") commands += PhoneAccess.Location.text
                if (e.name == "usage") commands += PhoneAccess.Usage.text
                if (e.name == "calendar") commands += PhoneAccess.Calendar.text
                if (e.name == "calls") commands += PhoneAccess.Calls.text
                if (e.name == "sms") commands += PhoneAccess.Sms.text
                if (e.name == "airpods") commands += PhoneAccess.AirPods.text
                if (e.name == "ssh") commands += PhoneAccess.Ssh.text
                if (e.name == "motion") commands += PhoneAccess.Motion.text
                if (e.name == "acceleration") commands += PhoneAccess.Acceleration.text
                if (e.name == "compass") commands += PhoneAccess.Compass.text
                if (e.name == "steps") commands += PhoneAccess.Steps.text
                if (e.name == "environment") commands += PhoneAccess.Environment.text
                Global.Source(d.name, "android.${e.name}", null, (every ?: 60.0).coerceAtLeast(1.0), false, 0)
            }
            else -> fail("a source is cmd(\"...\"), stream(\"...\"), http(\"...\"), ws(\"...\"), file(\"...\"), broadcast(\"...\"), clock, external, or android.${ANDROID.joinToString("/")}", e.pos)
        }
    }

    private fun requires(fields: List<Prop>): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        for (f in fields) {
            val valid = MANAGERS[f.name] ?: fail("unknown package manager '${f.name}' (${MANAGERS.keys.joinToString()})", f.pos)
            val names =
                when (val v = constant(f.value, "requires")) {
                    is Str -> listOf(v.v)
                    is Lst -> v.items.map { (it as? Str)?.v ?: fail("package names are strings, like \"jq\"", f.value.pos) }
                    else -> fail("${f.name} takes a list of package names, like [\"jq\", \"curl\"]", f.value.pos)
                }
            for (n in names) if (!valid.matches(n)) fail("'$n' isn't a valid ${f.name} package name", f.value.pos)
            out.getOrPut(f.name) { mutableListOf() }.addAll(names.filter { it !in out[f.name].orEmpty() })
        }
        return out.filterValues { it.isNotEmpty() }
    }

    private fun asset(d: Decl.Asset): Global.Asset {
        val bytes = runCatching { Base64.getDecoder().decode(d.base64) }.getOrElse { fail("asset '${d.name}' isn't valid base64", d.pos) }
        if (bytes.size > MAX_ASSET_BYTES) fail("asset '${d.name}' is over 2 MB", d.pos)
        return Global.Asset(d.name, bytes)
    }

    private fun strings(d: Decl.Strings): Global {
        since(STRINGS_DECL, d.pos)
        val en = d.sets.firstOrNull { it.first == "en" }?.second ?: fail("strings needs en { }: every text in English, which shows where another language has none", d.pos)
        val english = en.associateBy { it.name }
        for ((lang, fields) in d.sets) {
            for (f in fields) {
                val e = english[f.name] ?: fail("$lang has ${f.name}, which en doesn't: en has every text, in English", f.pos)
                val n = (e.value as? Expr.Lambda)?.params?.size
                if ((f.value as? Expr.Lambda)?.params?.size != n) {
                    fail(if (n == null) "${f.name} is text in en, so it is in $lang too" else "${f.name} takes $n value${if (n == 1) "" else "s"} in en, so it does in $lang too", f.pos)
                }
            }
            val missing = english.keys - fields.map { it.name }.toSet()
            if (missing.isNotEmpty()) {
                warnings += "${Source(src).lineCol(d.pos).let { "${it.first}:${it.second}" }}: $lang has no ${missing.joinToString()}, so those show in English"
            }
        }
        val set = d.sets.firstOrNull { it.first == language } ?: d.sets.firstOrNull { language == TRADITIONAL_CHINESE && it.first == "zh" }
        val mine = set?.second.orEmpty().associateBy { it.name }
        val chosen = en.associate { it.name to (mine[it.name] ?: it).value }
        texts = chosen
        textsRtl = language in RTL_LANGUAGES && d.sets.any { it.first == language }
        return Global.Let(d.name, ex(Expr.MapLit(chosen.filterValues { it !is Expr.Lambda }.toList(), d.pos), root))
    }

    private fun isTexts(
        e: Expr,
        s: Scope,
    ) = texts != null && e is Expr.Name && e.name == STRINGS && lookup(STRINGS, s) is Ref.Slot

    private fun text(
        name: String,
        pos: Int,
    ): Expr = texts!![name] ?: fail("strings has no $name; add it to en { }", pos)

    private fun textCall(
        e: Expr.Call,
        s: Scope,
    ): Ev {
        val f = text(e.name, e.pos) as? Expr.Lambda ?: fail("str.${e.name} is text; it takes no values: str.${e.name}", e.pos)
        val args = e.args.drop(1).map { ex(it, s) }
        val n = f.params.size
        if (args.size != n || e.named.isNotEmpty()) fail("str.${e.name} takes $n value${if (n == 1) "" else "s"}, like str.${e.name}(${f.params.joinToString()})", e.pos)
        val body = ex(f.body, Scope(root, f.params))
        return Ev(null) { env -> body(Env(env.host, env, Array(n) { args[it](env) })) }
    }

    private fun let(d: Decl.Let): Global {
        val v = d.value
        if (v is Expr.Call && v.name in setOf("history", "prev")) {
            val of = v.args.getOrNull(0) ?: fail("${v.name}(value) needs a value", v.pos)
            return if (v.name == "history") {
                val keep = v.args.getOrNull(1)?.let { constant(it, "history length").num()?.toInt() } ?: 60
                Global.Sampled(d.name, ex(of, root), keep.coerceIn(2, Builtins.MAX_LIST), prev = false, persist = d.persist)
            } else {
                if (d.persist) fail("only history(...) and state persist; prev(...) refills from the next sample", d.pos)
                Global.Sampled(d.name, ex(of, root), 2, prev = true)
            }
        }
        if (d.persist) fail("a let is recomputed from what it reads; persist a state or a history(...) instead", d.pos)
        return Global.Let(d.name, ex(v, root))
    }

    private fun trigger(d: Decl.Trigger): Trigger {
        since(d.kind, d.pos)
        if (d.kind == "every" && (d.expr as? Expr.Name)?.name == "frame") {
            since(EVERY_FRAME, d.pos)
            animated = true
            return Trigger(TriggerKind.FRAME, Ev.of(Null), handler(Handler(d.kind, d.stmts, d.pos), root, listOf("dt")), d.pos)
        }
        val expr =
            if (d.kind == "every") {
                val seconds = constant(d.expr, "every").num() ?: fail("every takes an interval, like every 10s { ... }, or frame: every frame { ... }", d.expr.pos)
                if (!(seconds >= 1)) fail("every runs at most once a second", d.expr.pos)
                Ev.of(Num(seconds))
            } else {
                ex(d.expr, root)
            }
        if (d.kind != "every" && expr.const != null) fail("${d.kind} needs a value that changes, like a state or a source", d.expr.pos)
        if (d.first) since(ON_FIRST, d.pos)
        val each =
            if (d.each) {
                since(ON_EACH, d.pos)
                wsSlot(d.expr, root, "broadcast")
                    ?: fail("on … each runs for every message of a ws(...) source, or every broadcast a broadcast(...) source hears, by its name: on feed each { ... }", d.expr.pos)
            } else {
                null
            }
        val dictation = d.kind == "on" && (d.expr as? Expr.Member)?.let { m -> m.name == "final" && (m.e as? Expr.Name)?.name in speechSources } == true
        watched = if (d.kind == "on") androidSource(d.expr, root) else null
        val action =
            try {
                handler(Handler(d.kind, d.stmts, d.pos), root, TRIGGER_PARAMS[d.kind].orEmpty())
            } finally {
                watched = null
            }
        return Trigger(TriggerKind.of(d.kind), expr, action, d.pos, d.first, dictation, each)
    }

    private fun androidSource(
        e: Expr,
        s: Scope,
    ): String? {
        val name = (e as? Expr.Name)?.name ?: return null
        var scope: Scope? = s
        while (scope != null) {
            val here = scope
            if (name in here.names.subList(0, here.visible)) return watched.takeIf { here.parent === root && here.names.take(2) == TRIGGER_PARAMS["on"] }
            scope = here.parent
        }
        val source = ast.body.decls.firstOrNull { it is Decl.Source && it.name == name } as Decl.Source? ?: return null
        return (source.expr as? Expr.Member)?.takeIf { (it.e as? Expr.Name)?.name == "android" }?.let { "android.${it.name}" }
    }

    private val speechSources by lazy { androidSources("speech") }

    private fun androidSources(name: String) =
        ast.body.decls
            .filterIsInstance<Decl.Source>()
            .filter { (it.expr as? Expr.Member)?.let { m -> m.name == name && (m.e as? Expr.Name)?.name == "android" } == true }
            .map { it.name }
            .toSet()

    private fun component(d: Decl.Component): Component {
        val body = d.body
        if (body.props.isNotEmpty() || body.handlers.isNotEmpty()) fail("a component's body holds nodes; put properties on a node inside it", d.pos)
        val scope = Scope(root, d.params.map { it.first })
        val defaults = d.params.map { (_, def) -> def?.let { ex(it, root) } }
        repeated++
        try {
            return Component(d.params.map { it.first }, defaults, items(body.items, scope, Children.UI))
        } finally {
            repeated--
        }
    }

    private fun items(
        list: List<Item>,
        scope: Scope,
        mode: Children,
    ): List<WNode> {
        val lets = list.filterIsInstance<Item.Let>()
        if (lets.isEmpty()) return list.map { item(it, scope, mode) }
        val frame = Scope(scope, lets.map { it.name }, visible = 0)
        val values =
            lets.map { l ->
                ex(l.value, frame).also { frame.visible++ }
            }
        val rest = list.filter { it !is Item.Let }.map { item(it, frame, mode) }
        return listOf(WNode.Lets(values, rest, lets[0].pos))
    }

    private fun noProps(
        body: Body,
        where: String,
    ) {
        body.props.firstOrNull()?.let { fail("properties can't go inside $where; use cond ? a : b on the property instead", it.pos) }
        body.handlers.firstOrNull()?.let { fail("handlers can't go inside $where", it.pos) }
        body.animations.firstOrNull()?.let { fail("animate can't go inside $where", it.pos) }
        body.decls.firstOrNull()?.let { fail("declarations belong at the top of the widget", it.pos) }
    }

    private fun item(
        it: Item,
        scope: Scope,
        mode: Children,
    ): WNode =
        when (it) {
            is Item.If -> {
                noProps(it.then, "if")
                it.orElse?.let { b -> noProps(b, "else") }
                WNode.If(ex(it.cond, scope), items(it.then.items, scope, mode), it.orElse?.let { b -> items(b.items, scope, mode) }.orEmpty(), it.pos)
            }
            is Item.For -> {
                noProps(it.body, "for")
                val list = ex(it.list, scope)
                val inner = Scope(scope, listOfNotNull(it.name, it.index ?: "\u0000index"))
                repeated++
                val body =
                    try {
                        items(it.body.items, inner, mode)
                    } finally {
                        repeated--
                    }
                WNode.For(list, it.key?.let { k -> ex(k, inner) }, body, it.pos)
            }
            is Item.Let -> error("lets are gathered by items()")
            is Item.Call -> {
                if (mode != Children.DRAW) fail("${it.call.name}(...) draws, so it goes inside a Canvas", it.pos)
                draw(it, scope)
            }
            is Item.Node -> {
                if (mode == Children.DRAW) fail("a Canvas holds drawing calls like circle(...), not nodes", it.pos)
                element(it, scope)
            }
        }

    private fun draw(
        it: Item.Call,
        scope: Scope,
    ): WNode.Draw {
        val c = it.call
        val op = DRAW[c.name] ?: fail("unknown drawing call '${c.name}' (${DRAW.keys.joinToString()})", c.pos)
        if (c.args.size !in op.arity) fail("${c.name} takes ${op.arity.first}${if (op.arity.last != op.arity.first) "-${op.arity.last}" else ""} values", c.pos)
        if (op.group && it.body == null) fail("${c.name}(...) wraps drawing calls: ${c.name}(...) { ... }", c.pos)
        if (!op.group && it.body != null) fail("${c.name}(...) takes no { } body", c.pos)
        for ((k, v) in c.named) if (k !in DRAW_NAMED) fail("unknown option '$k' (${DRAW_NAMED.joinToString()})", v.pos)
        val own = if (c.name == "scene") SCENE_NAMED else if (c.name == "model") MODEL_NAMED else null
        for ((k, v) in c.named) {
            if (own != null && k !in own) fail("${c.name} takes ${own.joinToString()}, not '$k'", v.pos)
            if (own == null && k != "color" && (k in SCENE_NAMED || k in MODEL_NAMED)) fail("'$k' is an option of scene(...) or model(...)", v.pos)
        }
        when {
            c.name == "model" && !inScene -> fail("model(...) draws in 3D, so it goes inside scene(camera) { ... }", c.pos)
            c.name == "scene" && inScene -> fail("a scene can't hold another scene", c.pos)
            inScene && c.name != "model" -> fail("a scene holds model(...) calls; draw ${c.name}(...) on the Canvas after the scene, over it", c.pos)
        }
        since(c.name, c.pos)
        if (c.name == "image") webFile(c.args[0], scope, "image")
        if (c.name == "text" && c.named.any { it.first in TEXT_STYLE }) since(CANVAS_TEXT_STYLE, c.pos)
        c.named.firstOrNull { it.first == "font" }?.let { font(it.second, scope) }
        if (c.name == "text") c.args.firstOrNull()?.let { spanFonts(it, scope) }
        nodes++
        return WNode.Draw(
            c.name,
            c.args.map { a -> ex(a, scope) },
            c.named.associate { (k, v) -> k to (enumOrNull(k, v) ?: ex(v, scope)) },
            it.body?.let { b ->
                noProps(b, c.name)
                val scene = c.name == "scene"
                if (scene) inScene = true
                try {
                    items(b.items, scope, Children.DRAW)
                } finally {
                    if (scene) inScene = false
                }
            },
            it.pos,
        )
    }

    private fun element(
        n: Item.Node,
        scope: Scope,
    ): WNode {
        if (++nodes > maxNodes) fail("more than $maxNodes nodes; ${if (maxNodes == MAX_NODES) "widgets" else "screens and faces"} should stay small", n.pos)
        if (n.type == "screen") fail("screen { } goes at the top of the widget, next to its nodes", n.pos)
        val body = n.body
        body.decls.firstOrNull()?.let { fail("declarations belong at the top of the widget", it.pos) }
        components[n.type]?.let { return use(n, it, scope) }
        val kind = KINDS[n.type] ?: fail("unknown node '${n.type}' (${(KINDS.keys + components.keys).joinToString()})", n.pos)

        val props = HashMap<String, Ev>()
        for (p in body.props) {
            if (p.name !in kind.props && p.name !in COMMON) fail("${n.type} has no property '${p.name}' (${(kind.props + COMMON).joinToString()})", p.pos)
            if (p.name in props) fail("'${p.name}' is set twice", p.pos)
            if (p.name == "focus" && inScreen == false) fail("focus only works in a screen { }", p.pos)
            since("${n.type}.${p.name}", p.pos)
            if (p.name == "reverse" && body.props.none { it.name == "lazy" }) fail("reverse lists a lazy ${n.type} from its end: add lazy: true", p.pos)
            if (n.type == "Row" && p.name == "scroll" && body.props.any { it.name == "wrap" }) fail("a Row that wraps grows down instead of scrolling: drop scroll or wrap", p.pos)
            if (p.name == "background" && gradient(p.value)) since(GRADIENT_BACKGROUND, p.pos)
            if (p.name == "frost") since("frost", p.pos)
            if (p.name == "drag") {
                since("drag", p.pos)
                val axes = ENUMS.getValue("drag")
                if ((p.value as? Expr.Name)?.name !in axes) fail("drag is ${axes.joinToString(" or ")}", p.pos)
                if (body.handlers.none { it.name == "onDrag" }) fail("drag picks the direction onDrag follows: add onDrag", p.pos)
            }
            if (p.name == "ripple") {
                since("ripple", p.pos)
                if (body.handlers.none { it.name == "onTap" || it.name == "onLongPress" }) fail("ripple is the press shown on a node that takes taps: add onTap", p.pos)
            }
            if (p.name == "repeats") {
                since("repeats", p.pos)
                if (body.handlers.none { it.name == "onPress" }) fail("repeats runs onPress again while the finger stays down: add onPress", p.pos)
            }
            if (p.name == "font") font(p.value, scope)
            if (p.name == "spans") spanFonts(p.value, scope)
            props[p.name] = if (n.type == "Image" && p.name == "src") whole { prop(p, scope) } else prop(p, scope)
        }
        val handlers =
            body.handlers.associate { h ->
                if (h.name !in HANDLER_PARAMS) fail("unknown handler '${h.name}' (${HANDLER_PARAMS.keys.joinToString()})", h.pos)
                if (h.name == "onKey") fail("onKey goes at the top of a panel, next to onSubmit", h.pos)
                if (h.name == "onDragEnd" && body.handlers.none { it.name == "onDrag" }) fail("onDragEnd runs when an onDrag drag ends: add onDrag", h.pos)
                HANDLER_KINDS[h.name]?.let { kinds -> if (n.type !in kinds) fail("${h.name} only works on ${kinds.joinToString(" and ")}", h.pos) }
                if (h.name == "onPull" && body.props.none { it.name == "lazy" || n.type == "Column" && it.name == "scroll" }) {
                    fail("onPull runs when a list is pulled down past its top: add ${if (n.type == "Column") "scroll: true or " else ""}lazy: true", h.pos)
                }
                if (h.name == "onLongPress" && inScreen == false && !isFace) {
                    fail("long-press on a tile belongs to the home screen, which lifts it to move and resize it; onLongPress works in faces, apps and a screen { }", h.pos)
                }
                if (h.name == "onSwipe" && inScreen == false) {
                    fail("sideways swipes on home turn its pages; onSwipe works in apps, panels, extra keys and a widget's screen { }", h.pos)
                }
                since(h.name, h.pos)
                h.name to handler(h, scope)
            }
        val animations =
            body.animations.associate { a ->
                if (a.name !in ANIMATABLE) fail("'${a.name}' can't animate (${ANIMATABLE.joinToString()})", a.pos)
                if (a.name == "offset") since(ANIMATE_OFFSET, a.pos)
                a.name to ex(a.value, scope)
            }
        since(n.type, n.pos)
        if (n.type == "Popup" && "onDismiss" !in handlers) fail("a Popup needs onDismiss, run when a tap outside it or Back closes it: onDismiss: open = false", n.pos)
        if (n.type == "Terminal") {
            terminal = true
            val command = props["command"]
            if (command == null) {
                commands += "a terminal running the login shell"
            } else {
                listCommand(body.props.first { it.name == "command" }.value, command, scope, "Terminal command")
            }
            guest = true
        }
        if (n.type == "Browser") {
            browser = true
            if (repeated > 0) fail("a Browser can't go inside a for or a component: its page is the node's, so each copy would close the others'; write it out, two at most", n.pos)
            if (inScreen != false || (ast.kind != OwlKind.Widget && ast.kind != OwlKind.Face)) {
                fail("a Browser goes on a widget's tile or a face, not in a screen { }, an app, a panel, the key bar or the strip", n.pos)
            }
            if (++browsers > MAX_BROWSERS) {
                fail("a widget has room for $MAX_BROWSERS Browsers, each a web view of its own: show another page by setting a Browser's url instead", n.pos)
            }
            val url = body.props.firstOrNull { it.name == "url" } ?: fail("a Browser needs a url: \"https://host/page\"", n.pos)
            browserUrl(url.value, props.getValue("url"), scope)
        }
        if (n.type == "Image") body.props.firstOrNull { it.name == "src" }?.let { webFile(it.value, scope, "image") }
        if (n.type == "Shader") {
            val code = props["code"]?.const
            body.props.firstOrNull { it.name == "code" }?.let { p ->
                val texts = shaderTexts(p.value, scope)
                shaders += texts ?: listOf(null)
                for (t in texts.orEmpty()) {
                    if (SHADER_IMAGE_RE.containsMatchIn(t)) since(SHADER_IMAGE, p.pos)
                    if (SHADER_ARRAY_RE.containsMatchIn(t)) since(SHADER_ARRAY, p.pos)
                }
            }
            if (code == null || shaderReadsTime(code.toString())) animated = true
        }
        if (kind.children == Children.NONE && body.items.isNotEmpty()) fail("${n.type} can't hold other nodes", body.items[0].pos)
        val children =
            when (kind.children) {
                Children.NONE -> emptyList()
                Children.UI -> items(body.items, scope, Children.UI)
                Children.DRAW -> items(body.items, Scope(scope, listOf("width", "height")), Children.DRAW)
            }
        return WNode.Element(n.type, props, handlers, animations, children, n.pos)
    }

    private fun use(
        n: Item.Node,
        c: Component,
        scope: Scope,
    ): WNode {
        val body = n.body
        if (body.items.isNotEmpty()) fail("${n.type} takes no child nodes", body.items[0].pos)
        if (body.handlers.isNotEmpty() || body.animations.isNotEmpty()) fail("put handlers and animate inside the component, or wrap it: Box { onTap: …; ${n.type} { … } }", n.pos)
        val given = body.props.associateBy { it.name }
        for (p in body.props) if (p.name !in c.params && p.name !in COMMON) fail("${n.type} has no parameter '${p.name}' (${c.params.joinToString()})", p.pos)
        val args =
            c.params.mapIndexed { i, name ->
                given[name]?.let { ex(it.value, scope) } ?: c.defaults[i] ?: fail("${n.type} needs '$name'", n.pos)
            }
        val wrapper = body.props.filter { it.name !in c.params }.associate { it.name to prop(it, scope) }
        body.props.firstOrNull { it.name == "frost" && it.name !in c.params }?.let { since("frost", it.pos) }
        body.props.firstOrNull { it.name == "drag" && it.name !in c.params }?.let { fail("drag goes on the node inside ${n.type} that has onDrag", it.pos) }
        body.props.firstOrNull { it.name == "ripple" && it.name !in c.params }?.let { fail("ripple goes on the node inside ${n.type} that has onTap", it.pos) }
        return WNode.Use(n.type, args, wrapper, c.body, n.pos)
    }

    private fun gradient(e: Expr): Boolean =
        when (e) {
            is Expr.Call -> e.name == "linear" || e.name == "radial"
            is Expr.Cond -> gradient(e.a) || gradient(e.b)
            is Expr.Binary -> e.op == "??" && (gradient(e.a) || gradient(e.b))
            else -> false
        }

    private fun enumOrNull(
        name: String,
        e: Expr,
    ): Ev? {
        val options = ENUMS[name] ?: return null
        if (e is Expr.Name && e.name in options) return Ev.of(Str(e.name))
        return null
    }

    private fun prop(
        p: Prop,
        scope: Scope,
    ): Ev = enumOrNull(p.name, p.value)?.also { if (p.name == "radius") since(RADIUS_SCREEN, p.pos) } ?: ex(p.value, scope)

    private var handlerName: String? = null

    private fun handler(
        h: Handler,
        scope: Scope,
        params: List<String> = HANDLER_PARAMS[h.name].orEmpty(),
    ): Action {
        val inner = Scope(scope, params.map { if (it in POSITION && lookup(it, scope) is Ref.Local) "" else it })
        val outer = handlerName
        handlerName = h.name
        val run =
            try {
                chancy { block(h.stmts, inner) }
            } finally {
                handlerName = outer
            }
        return Action(params) { env, values ->
            val e = if (params.isEmpty()) env else env.child(*Array(params.size) { values.getOrElse(it) { Null } })
            try {
                env.host.handle { env.host.budget.run { run(e) } }
            } catch (_: WidgetStopped) {
                return@Action
            } catch (x: RuntimeException) {
                env.host.report("${h.name}: ${x.message ?: x}")
            } catch (x: StackOverflowError) {
                env.host.report("${h.name}: too deeply nested")
            } catch (x: OutOfMemoryError) {
                env.host.report("${h.name}: out of memory")
            }
        }
    }

    private fun block(
        stmts: List<Stmt>,
        scope: Scope,
    ): (Env) -> Unit {
        val steps = ArrayList<(Env) -> Env>()
        var s = scope
        for (st in stmts) {
            when (st) {
                is Stmt.Let -> {
                    since(HANDLER_LET, st.pos)
                    if (st.name in slots || lookup(st.name, s) != null) fail("'${st.name}' is already a name here; give the let a name of its own", st.pos)
                    val v = ex(st.value, s)
                    s = Scope(s, listOf(st.name))
                    steps += { env -> env.child(v(env)) }
                }
                is Stmt.If -> {
                    since(HANDLER_IF, st.pos)
                    val cond = ex(st.cond, s)
                    val then = block(st.then, s)
                    val orElse = block(st.orElse, s)
                    steps += { env ->
                        if (cond(env).truthy) then(env) else orElse(env)
                        env
                    }
                }
                else -> {
                    val run = statement(st, s)
                    steps += { env ->
                        run(env)
                        env
                    }
                }
            }
        }
        return { env -> steps.fold(env) { e, step -> step(e) } }
    }

    private fun statement(
        s: Stmt,
        scope: Scope,
    ): (Env) -> Unit {
        return when (s) {
            is Stmt.Assign -> {
                val slot = slots[s.name]
                // A state wins, even with a local of its name in reach (onChange: value = value): widgets did that before owl 9.
                if (s.name !in states && lookup(s.name, scope) is Ref.Local) fail("'${s.name}' is a let or a value given to the handler, not a state, so it can't be assigned", s.pos)
                if (slot == null || s.name !in states) {
                    fail(if (slot == null) "unknown state '${s.name}'; declare it with: state ${s.name} = ..." else "'${s.name}' isn't a state and can't be assigned", s.pos)
                }
                val call = s.value as? Expr.Call
                if (call?.name == "run") {
                    if (call.args.size != 1 || call.named.isNotEmpty()) fail("run takes one command", call.pos)
                    val command = ex(call.args[0], scope)
                    listCommand(call.args[0], command, scope, "run(…)")
                    guest = true
                    val run: (Env) -> Unit = { env -> env.host.runInto(command(env).toString(), slot) }
                    run
                } else if (call?.name == "post") {
                    post(call, scope, slot)
                } else if (call?.name == "shortcuts") {
                    if (call.args.size != 1 || call.named.isNotEmpty()) fail("shortcuts takes an app's key", call.pos)
                    since("shortcuts", call.pos)
                    val key = ex(call.args[0], scope)
                    commands += PhoneAccess.Shortcuts.text
                    val run: (Env) -> Unit = { env -> env.host.shortcutsInto(key(env).toString(), slot) }
                    run
                } else if (call?.name == "paste") {
                    if (call.args.isNotEmpty() || call.named.isNotEmpty()) fail("paste takes no values: x = paste()", call.pos)
                    since("paste", call.pos)
                    if (handlerName !in PASTE_HANDLERS) fail("paste() reads the clipboard, so it works only in onTap or onLongPress, where you ask for it", call.pos)
                    commands += PhoneAccess.Clipboard.text
                    val run: (Env) -> Unit = { env -> env.host.pasteInto(slot) }
                    run
                } else if (call?.name == "pickImage" || call?.name == "pickImages") {
                    val many = call.name == "pickImages"
                    if (call.args.isNotEmpty() || call.named.isNotEmpty()) fail("${call.name} takes no values: ${s.name} = ${call.name}()", call.pos)
                    since(if (many) PICK_INTO_STATE else "pickImage", call.pos)
                    if (handlerName != "onTap") fail("${call.name}() opens Android's photo picker over the widget, so it works only in onTap", call.pos)
                    commands += PhoneAccess.ShowPhotos.text
                    val run: (Env) -> Unit = { env -> env.host.pickImagesInto(slot, many) }
                    run
                } else {
                    val v = ex(s.value, scope)
                    val run: (Env) -> Unit = { env -> env.host.write(slot, v(env)) }
                    run
                }
            }
            is Stmt.Do -> {
                val call = s.call as Expr.Call
                if (call.name == "post") return post(call, scope, null)
                if (call.name == "send") return send(call, scope)
                if (call.name == "intent" || call.name == "broadcast") return intent(call, scope)
                if (call.name == "paste") fail("paste() puts the clipboard's text into a state: pasted = paste()", call.pos)
                if (call.name == "pickImage") fail("pickImage() puts the photo picked into a state, once it's picked: photo = pickImage()", call.pos)
                if (call.name == "shortcuts") fail("shortcuts(...) puts an app's shortcuts into a state, when they've loaded: menuShortcuts = shortcuts(a.key)", call.pos)
                val arity = Builtins.actions[call.name] ?: fail("'${call.name}' isn't an action (${Builtins.actions.keys.joinToString()})", call.pos)
                if (call.args.size !in arity) fail("${call.name} takes ${arity.first}-${arity.last} values", call.pos)
                val args = call.args.map { ex(it, scope) }
                val c = (args.firstOrNull()?.const as? Str)?.v
                ACTION_WORDS[call.name]?.let { w ->
                    if (c != null && c !in w.words && !(w.numbers && c.toDoubleOrNull() != null)) fail(w.message, call.pos)
                    w.forms[c]?.let { (arity, usage) -> if (call.args.size !in arity) fail("it's $usage", call.pos) }
                }
                if (c != null && "${call.name}(\"$c\")" in SINCE) since("${call.name}(\"$c\")", call.pos)
                since(call.name, call.pos)
                if (call.name == "web" && webAt == null) webAt = call.pos
                if (call.name == "notification" && call.args.size != 2) since("notification(\"action\")", call.pos)
                if (call.name == "torch" && (args[0].const is Num || (args[0].const as? Str)?.v?.toDoubleOrNull() != null)) since(TORCH_LEVEL, call.pos)
                if (call.name == "haptic" && call.args.isNotEmpty()) since(HAPTIC_STRENGTH, call.pos)
                if (call.name == "volume" && call.args.size == 2) {
                    (args[1].const as? Str)?.v?.let { if (it !in VOLUME_STREAMS) fail("volume's stream is ${VOLUME_STREAMS.joinToString()}", call.args[1].pos) }
                    since(VOLUME_STREAM, call.pos)
                }
                if (call.name == "notification") {
                    when ((args[0].const as? Str)?.v) {
                        "reply" -> commands += PhoneAccess.NotificationReply.text + ((args[2].const as? Str)?.v ?: "text built from widget values")
                        "action" -> commands += PhoneAccess.NotificationButtons.text
                        null -> if (call.args.size == 3) commands += PhoneAccess.NotificationAny.text
                    }
                }
                if (call.name == "sound") webFile(call.args[0], scope, "sound")
                if (call.name == "pressKey") {
                    (args[0].const as? Str)?.v?.let { if (KeyNames.combo(it) == null) fail(KeyNames.help, call.args[0].pos) }
                    commands += "press keys in the Linux window you're typing in: " + ((args[0].const as? Str)?.v ?: "keys built from widget values")
                }
                if (call.name == "typeText") commands += "type into the Linux window you're typing in: " + ((args[0].const as? Str)?.v ?: "text built from widget values")
                if (call.name == "pickImages") {
                    if (handlerName == "onPress" || handlerName == "onRelease") fail("pickImages() opens Android's photo picker over the widget, before the finger lifts: put it in onTap", call.pos)
                    commands += "paste images you pick on Android into the Linux window you're typing in"
                }
                if (call.name == "speech") {
                    if (speechSources.isEmpty()) {
                        fail("speech(...) needs a source to hear with: source said = android.speech, then said.text, or on said.final { ... }", call.pos)
                    }
                    val word = (args[0].const as? Str)?.v
                    if ((handlerName == "onPress" || handlerName == "onRelease") && word !in SPEECH_ANYWHERE) {
                        fail("speech(\"${word ?: "…"}\") may ask for the microphone over the widget before the finger lifts: start it in onTap", call.pos)
                    }
                    if (TriggerKind.entries.any { it.word == handlerName } && word != null && word !in SPEECH_ANYWHERE) fail("speech(\"$word\") works in onTap, not in a trigger; stop and cancel work anywhere", call.pos)
                }
                // seek is the only word with a second value: one from a value is it too.
                if (call.name == "media" && call.args.size == 2) since(MEDIA_SEEK, call.pos)
                if (call.name == "permission") {
                    // Android's dialog comes up over the widget before the finger lifts: home would see a long press.
                    if (handlerName == "onPress" || handlerName == "onRelease") fail("permission(...) asks with Android's dialog over the widget before the finger lifts: put it in onTap", call.pos)
                    // Asked for only when the user taps, never on a timer or a fetched value.
                    if (TriggerKind.entries.any { it.word == handlerName }) fail("permission(...) works in onTap, not in a trigger: the user asks for it", call.pos)
                }
                if (call.name == "airpods") commands += PhoneAccess.AirPods.text
                if (call.name == "ssh") {
                    commands += PhoneAccess.SshSwitch.text
                    // Opening the phone to the network only for a touch, never on a timer or a fetched value; closing it anywhere.
                    val word = (args[0].const as? Str)?.v
                    if (TriggerKind.entries.any { it.word == handlerName } && word !in setOf("off")) {
                        fail("ssh(\"${word ?: "…"}\") works in onTap, not in a trigger: the server opens only when you tap; ssh(\"off\") works anywhere", call.pos)
                    }
                }
                if (call.name == "calls" && (args[0].const as? Str)?.v.let { it == "call" || it == null }) {
                    if (handlerName == "onPress" || handlerName == "onRelease") fail("calls(\"call\", …) places a phone call over the widget before the finger lifts: put it in onTap", call.pos)
                    if (TriggerKind.entries.any { it.word == handlerName }) fail("calls(\"call\", …) places a phone call, so it works in onTap, not in a trigger", call.pos)
                    if (handlerName !in CALL_HANDLERS) fail("calls(\"call\", …) places a phone call, so it works only in onTap or onLongPress", call.pos)
                    commands += PhoneAccess.PlaceCalls.text
                }
                if (call.name == "sms" && (args[0].const as? Str)?.v.let { it == "send" || it == null }) {
                    if (handlerName == "onPress" || handlerName == "onRelease") fail("sms(\"send\", …) sends a text over the widget before the finger lifts: put it in onTap", call.pos)
                    if (TriggerKind.entries.any { it.word == handlerName }) fail("sms(\"send\", …) sends a text as you, so it works in onTap or an Input's onSubmit, not in a trigger", call.pos)
                    if (handlerName !in SMS_HANDLERS) fail("sms(\"send\", …) sends a text as you, so it works only in onTap, onLongPress or an Input's onSubmit", call.pos)
                    commands += PhoneAccess.SendSms.text
                }
                val callsWord = if (call.name == "calls") (args.getOrNull(0)?.const as? Str)?.v else null
                if (call.name == "calls" && (callsWord == "delete" || callsWord == "undo")) {
                    if (TriggerKind.entries.any { it.word == handlerName }) fail("calls(\"$callsWord\") deletes calls, so it works in a handler of a touch like onTap or onDragEnd, not in a trigger", call.pos)
                    if (callsWord == "delete" && (handlerName == "onPress" || handlerName == "onRelease")) fail("calls(\"delete\", …) may ask to change the call log before the finger lifts: put it in onTap or onDragEnd", call.pos)
                    if (handlerName !in DELETE_HANDLERS && !(callsWord == "undo" && (handlerName == "onPress" || handlerName == "onRelease"))) {
                        fail("calls(\"$callsWord\") ${if (callsWord == "delete") "deletes calls" else "brings deleted calls back"}, so it works only in a handler of a touch: onTap, onLongPress or onDragEnd", call.pos)
                    }
                }
                if (call.name == "calls" && (callsWord == "delete" || callsWord == null)) commands += PhoneAccess.DeleteCalls.text
                if (call.name in ASKS && (args.getOrNull(0)?.const as? Str)?.v == "request") {
                    val ask = "${call.name}(\"request\")"
                    val granted = if (call.name == "volume") "x.output.granted" else "x.granted"
                    if (androidSources(call.name).isEmpty()) fail("$ask asks for what source x = android.${call.name} reads: declare it, then $granted says whether it's allowed", call.pos)
                    if (handlerName == "onPress" || handlerName == "onRelease") fail("$ask opens Android's permission dialog over the widget before the finger lifts: put it in onTap", call.pos)
                    if (TriggerKind.entries.any { it.word == handlerName }) fail("$ask works in onTap, not in a trigger: Android asks only when you tap", call.pos)
                    if (call.name == "calls" && handlerName !in CALL_HANDLERS) fail("$ask starts keeping your calls, so it works only in onTap or onLongPress", call.pos)
                }
                if (call.name == "latch") (args.getOrNull(1)?.const as? Str)?.v?.let { if (it !in KeyNames.hows) fail("latch's second value is ${KeyNames.hows.joinToString()}", call.args[1].pos) }
                if (call.name == "screen" || call.name == "close") screenAction = screenAction ?: call.pos
                if (call.name == "screen") openScreen = openScreen ?: call.pos
                if (call.name == "appAction" && (args[1].const as? Str)?.v == STORE_APP) since(STORE_ACTION, call.pos)
                if (call.name == "appAction") commands += PhoneAccess.AppAction.text + ((args[0].const as? Str)?.v ?: "any of its entries")
                if (call.name == "focus") commands += PhoneAccess.Focus.text + ((args[0].const as? Str)?.v ?: "a profile built from widget values")
                if (call.name == "ask") commands += (args[0].const as? Str)?.v?.let { PhoneAccess.AskAgent.text + it } ?: PhoneAccess.AskAgentBuilt.text
                if (call.name in setOf("run", "terminal", "app")) {
                    listCommand(call.args[0], args[0], scope, "${call.name}(…)")
                    if (call.name == "run") guest = true
                }
                val run: (Env) -> Unit = { env -> env.host.act(call.name, args.map { it(env) }) }
                run
            }
            is Stmt.If, is Stmt.Let -> throw IllegalStateException("not a single statement")
        }
    }

    private fun post(
        call: Expr.Call,
        scope: Scope,
        slot: Int?,
    ): (Env) -> Unit {
        if (call.args.size !in 1..3) fail("post(\"https://...\", body, headers) takes a URL, optionally a body and a map of headers", call.pos)
        onlyNamed(call, "pin", "method")
        since("post", call.pos)
        val method =
            call.named.firstOrNull { it.first == "method" }?.second?.let { m ->
                since(POST_METHOD, m.pos)
                (constant(m, "method") as? Str)?.v?.uppercase()?.takeIf { it in POST_METHODS }
                    ?: fail("method: is one of ${POST_METHODS.joinToString { "\"$it\"" }}", m.pos)
            } ?: "POST"
        val (url, body, headers) =
            request(call.args[0], scope) {
                Triple(
                    requestUrl("http $method", "post", call.args[0], scope),
                    call.args.getOrNull(1)?.let { withSecrets { ex(it, scope) } },
                    call.args.getOrNull(2)?.let { withSecrets { ex(it, scope) } },
                )
            }
        val pin = pin(call, url, scope)
        return { env ->
            val target = url(env)
            if (target != Null) {
                env.host.post(target.toString(), body?.invoke(env) ?: Null, headers?.invoke(env).textFields(), slot, method, pin?.invoke(env).textOrNull())
            }
        }
    }

    private fun send(
        call: Expr.Call,
        scope: Scope,
    ): (Env) -> Unit {
        if (call.args.size != 2 || call.named.isNotEmpty()) fail("send(source, message) takes a ws(...) source and a message", call.pos)
        since("send", call.pos)
        val slot = wsSlot(call.args[0], scope) ?: fail("send's first value is a ws(...) source, by its name: send(feed, {type: \"hello\"})", call.args[0].pos)
        val url = wsUrl(slot)
        val message = request(url, root) { withSecrets { ex(call.args[1], scope) } }
        return { env -> env.host.send(slot, message(env)) }
    }

    /**
     * `intent(action, extras, package:, component:, data:, type:, category:)`, which starts another app's activity, or
     * `broadcast(action, extras, package:, component:)`, which sends a broadcast: what Tasker, Home Assistant or KDE
     * Connect take. The reviewer sees each, with where it goes and the extras' names, as it sees a command.
     */
    private fun intent(
        call: Expr.Call,
        scope: Scope,
    ): (Env) -> Unit {
        val broadcast = call.name == "broadcast"
        val usage = if (broadcast) "broadcast(\"action\", {extras}, package: \"…\")" else "intent(\"action\", {extras}, package: \"…\", data: \"…\")"
        if (call.args.size > 2) fail("${call.name} takes an action and a map of extras, then named values: $usage", call.pos)
        if (broadcast) onlyNamed(call, "package", "component") else onlyNamed(call, "package", "component", "data", "type", "category")
        since(call.name, call.pos)
        val parts = linkedMapOf("action" to call.args.getOrNull(0))
        for ((k, v) in call.named) parts[k] = v
        val evs = parts.mapValues { (_, e) -> e?.let { whole { ex(it, scope) } } }
        // What's written out is checked now, as the runtime would refuse it.
        for ((k, ev) in evs) {
            val c = ev?.const ?: continue
            val texts = if (k == "category" && c is Lst) c.items else listOf(c)
            for (t in texts) if (t != Null) Intents.problem(k, t.toString())?.let { fail("${call.name}'s $it", parts[k]!!.pos) }
        }
        if (broadcast && (evs["action"] == null || evs["action"]!!.const == Null)) fail("broadcast(...) takes an action: $usage", call.pos)
        if (!broadcast && listOf("action", "package", "component", "data").all { evs[it] == null || evs[it]!!.const == Null }) {
            fail("intent(...) needs an action, a package, a component or data: $usage", call.pos)
        }
        val extras = call.args.getOrNull(1)
        val extrasEv = extras?.let { ex(it, scope) }
        commands += intentLine(broadcast, parts, evs, extras, scope)
        return { env ->
            val values = evs.mapValues { (_, ev) -> ev?.invoke(env) ?: Null }
            // Like any action whose value hasn't loaded: one still loading sends nothing. A written-out null is no value.
            if (evs.none { (k, ev) -> ev != null && ev.const != Null && values[k] == Null }) {
                try {
                    val text = { k: String -> values[k].textOrNull() }
                    val categories = (values["category"] as? Lst)?.items?.mapNotNull { it.textOrNull() } ?: listOfNotNull(text("category"))
                    val spec = IntentSpec(broadcast, text("action"), text("package"), text("component"), text("data"), text("type"), categories, Intents.extras(extrasEv?.invoke(env) ?: Null))
                    Intents.check(spec)?.let { throw WidgetError(it) }
                    env.host.intent(spec)
                } catch (e: WidgetError) {
                    env.host.report("${call.name}: ${e.message}")
                }
            }
        }
    }

    /** How the reviewer reads an intent(...) or broadcast(...): what it does, where it goes, and the extras it takes. */
    private fun intentLine(
        broadcast: Boolean,
        parts: Map<String, Expr?>,
        evs: Map<String, Ev?>,
        extras: Expr?,
        scope: Scope,
    ): String {
        // Written out as it is, values in it as ‹value› (by shape, like a URL's); left out, or a written-out null, as nothing.
        fun part(k: String) =
            evs[k]?.let { ev ->
                when (val c = ev.const) {
                    Null -> null
                    null -> shapes(parts[k]!!, scope, "enc")?.takeIf { it.isNotEmpty() }?.joinToString(" or ") ?: VALUE
                    else -> c.toString()
                }
            }
        val target = part("component") ?: part("package")
        val keys =
            when {
                extras == null || (extras is Expr.Lit && extras.value == Null) -> null
                extras is Expr.MapLit -> extras.entries.map { it.first }.takeIf { it.isNotEmpty() }?.joinToString()
                else -> "built from widget values"
            }
        return buildString {
            append(if (broadcast) "send broadcast " else "start activity ")
            append(part("action") ?: "(no action)")
            append(target?.let { " to $it" } ?: if (broadcast) " to any app" else "")
            part("data")?.let { append(" with data $it") }
            part("type")?.let { append(" of type $it") }
            keys?.let { append(" with extras $it") }
        }
    }
    private fun wsSlot(
        e: Expr,
        scope: Scope,
        vararg also: String,
    ): Int? {
        val name = (e as? Expr.Name)?.name ?: return null
        val ref = lookup(name, scope) as? Ref.Slot ?: return null
        return ref.index.takeIf { (globals[it] as? Global.Source)?.kind.let { k -> k == "ws" || k in also } }
    }

    private fun wsUrl(slot: Int): Expr {
        val name = globals[slot]!!.name
        return (ast.body.decls.first { it is Decl.Source && it.name == name } as Decl.Source).expr.let { (it as Expr.Call).args[0] }
    }

    private fun onlyNamed(
        call: Expr.Call,
        vararg allowed: String,
    ) {
        for ((k, v) in call.named) if (k !in allowed) fail("${call.name} takes ${allowed.joinToString(" and ") { "$it:" }}, and no other named arguments", v.pos)
    }

    /** `pin:` is the certificate's SHA-256 as hex, colons allowed, as openssl prints it. */
    private fun pin(
        call: Expr.Call,
        url: Ev,
        scope: Scope,
    ): Ev? {
        val e = call.named.firstOrNull { it.first == "pin" }?.second ?: return null
        since(HTTP_PIN, e.pos)
        (url.const as? Str)?.v?.let { if (!it.startsWith("https://") && !it.startsWith("wss://")) fail("pin: needs an https:// or wss:// URL", call.args[0].pos) }
        val pin = ex(e, scope)
        (pin.const as? Str)?.v?.let { if (Pins.normalize(it) == null) fail("pin: is a certificate's SHA-256 as 64 hex digits, like openssl x509 -noout -fingerprint -sha256 prints it", e.pos) }
        return pin
    }

    private fun listUrl(
        what: String,
        e: Expr,
        url: Ev,
        scope: Scope,
    ) {
        val shapes = (url.const as? Str)?.let { listOf(it.v) } ?: shapes(e, scope, "enc")?.takeIf { it.isNotEmpty() && it.all { s -> FIXED_HOST.containsMatchIn(s) } }
        if (shapes == null) {
            commands += "$what (a URL built from widget values)"
            urlWarning(e, scope)?.let { (msg, pos) -> warnings += "${Source(src).lineCol(pos).let { "${it.first}:${it.second}" }}: $msg" }
        } else {
            shapes.forEach { commands += "$what $it" }
        }
    }

    private fun urlWarning(
        e: Expr,
        s: Scope,
    ): Pair<String, Int>? {
        var whole = false
        fun bad(
            p: Expr,
            top: Boolean,
        ): Expr? =
            when {
                constText(p, s) != null -> null
                p is Expr.Interp -> p.parts.firstNotNullOfOrNull { bad(it, false) }
                p is Expr.Binary && p.op == "+" -> bad(p.a, false) ?: bad(p.b, false)
                p is Expr.Cond -> bad(p.a, top) ?: bad(p.b, top)
                p is Expr.Call && (p.name == "enc" || p.name in NUMBERS) -> null
                reviewed(p, s) == Null -> null
                else -> p.also { whole = top }
            }
        val value = bad(e, true)
        if (value != null) {
            val code = snippet(value.pos)
            if (whole) {
                return "this URL is all a value ($code), so the store's review can't show where it goes: write it out here, " +
                    "\"https://host/path?q=\${enc(v)}\", with only its values from state or a source" to value.pos
            }
            val inText = e is Expr.Interp && e.parts.any { it === value } || e is Expr.Cond
            val fix =
                when {
                    value is Expr.Call && value.name == "sh" -> "enc(...) instead of sh(...): sh() is for commands"
                    value is Expr.Call && value.name == "replace" && code.contains("%") -> "enc(...) around the value itself and drop the replace(...): enc() does the escaping"
                    inText -> "\${enc($code)}"
                    else -> "enc($code)"
                }
            return "a value in this URL isn't put through enc(), so the store's review can't show where it goes: write $fix (a number can go through int(n) or fixed(n, 4) instead; a path with / in it can't, so write its fixed parts out and enc() only the values between them)" to value.pos
        }
        fun fixed(p: Expr): Boolean = if (p is Expr.Cond) fixed(p.a) && fixed(p.b) else reviewed(p, s) == Null || server(p, s) != null
        if (fixed(e)) {
            return "this URL can turn out more than $MAX_SHAPES ways, more than the store's review lists: write fewer ternaries into it, " +
                "or pass the parts that vary through enc() as one value" to e.pos
        }
        return "the server in this URL comes from a value: keep \"https://host/\" fixed text and put values after it" to e.pos
    }

    private fun snippet(pos: Int): String {
        var depth = 0
        var i = pos
        while (i < src.length) {
            val c = src[i]
            if (c == '(' || c == '[' || c == '{') depth++
            if (c == ')' || c == ']' || c == '}') {
                if (depth == 0) break
                depth--
            }
            if (depth == 0 && (c == ',' || c == ';' || c == '"' || c == '\n' || c == ' ' || c == '?' || c == ':')) break
            i++
        }
        return src.substring(pos, i).ifEmpty { "value" }.take(60)
    }

    private sealed interface Ref {
        class Local(
            val depth: Int,
            val index: Int,
        ) : Ref

        class Slot(
            val index: Int,
        ) : Ref
    }

    private fun lookup(
        name: String,
        scope: Scope,
    ): Ref? {
        var s: Scope? = scope
        var depth = 0
        while (s != null) {
            val i = s.names.subList(0, s.visible).lastIndexOf(name)
            if (i >= 0) return Ref.Local(depth, i)
            depth++
            s = s.parent
        }
        return slots[name]?.let { Ref.Slot(it) }
    }

    private fun isSecret(
        e: Expr,
        s: Scope,
    ) = e is Expr.Name && e.name in secrets && lookup(e.name, s) is Ref.Slot

    private fun isUnset(e: Expr) = e is Expr.Lit && (e.value == Null || e.value == Str(""))

    private fun reviewed(
        e: Expr,
        s: Scope,
    ): Value? {
        val was = reviewing
        reviewing = true
        try {
            return ex(e, s).const
        } finally {
            reviewing = was
        }
    }

    private fun ex(
        e: Expr,
        s: Scope,
    ): Ev =
        when (e) {
            is Expr.Lit -> Ev.of(e.value)
            is Expr.Name -> name(e, s)
            is Expr.Interp -> {
                val parts = e.parts.map { ex(it, s) }
                // Command output ends in newlines: values are trimmed, the literal text around them isn't.
                val literal = BooleanArray(e.parts.size) { e.parts[it].let { p -> p is Expr.Lit && p.value is Str } }
                val whole = wholeOnly
                fold(parts) { env ->
                    val sb = StringBuilder()
                    for (i in parts.indices) {
                        val v = parts[i](env)
                        if (whole && v == Null) return@fold Null
                        sb.append(if (literal[i]) v.toString() else v.text())
                        checkText(sb.length)
                    }
                    Str(sb.toString())
                }
            }
            is Expr.ListLit -> {
                val items = e.items.map { ex(it, s) }
                fold(items) { env -> Lst(items.map { it(env) }) }.also { if (it.const == null) it.items = items }
            }
            is Expr.MapLit -> {
                val keys = e.entries.map { it.first }
                val vals = e.entries.map { ex(it.second, s) }
                fold(vals) { env -> Obj(LinkedHashMap<String, Value>().apply { keys.forEachIndexed { i, k -> put(k, vals[i](env)) } }) }
            }
            is Expr.Unary -> {
                val a = ex(e.e, s)
                if (e.op == "!") {
                    fold(listOf(a)) { env -> bool(!a(env).truthy) }
                } else {
                    val slow = fold(listOf(a)) { env -> a(env).num()?.let { Num(-it) } ?: Null }
                    if (numberish(a)) fastOf(a).let { x -> numeric(slow) { env -> -x.of(env) } } else slow
                }
            }
            is Expr.Binary -> {
                val check = (e.op == "==" || e.op == "!=") && (isSecret(e.a, s) && isUnset(e.b) || isSecret(e.b, s) && isUnset(e.a))
                val (a, b) = if (check) checking { ex(e.a, s) to ex(e.b, s) } else ex(e.a, s) to ex(e.b, s)
                when (e.op) {
                    "&&" -> fold(listOf(a, b)) { env -> a(env).let { if (!it.truthy) it else b(env) } }
                    "||" -> fold(listOf(a, b)) { env -> a(env).let { if (it.truthy) it else b(env) } }
                    "??" -> fold(listOf(a, b)) { env -> a(env).let { if (it != Null) it else b(env) } }
                    else -> {
                        val op = Builtins.operator(e.op)
                        arithmetic(e.op, a, b, fold(listOf(a, b)) { env -> op(a(env), b(env)) })
                    }
                }
            }
            is Expr.Cond -> {
                val c = ex(e.c, s)
                val a = ex(e.a, s)
                val b = ex(e.b, s)
                when {
                    c.const != null -> if (c.const.truthy) a else b
                    numberish(a) && numberish(b) -> {
                        val x = fastOf(a)
                        val y = fastOf(b)
                        Ev(null, { env -> if (c(env).truthy) a(env) else b(env) }, Fast { env -> if (c(env).truthy) x.of(env) else y.of(env) })
                    }
                    else -> Ev(null) { env -> if (c(env).truthy) a(env) else b(env) }
                }
            }
            is Expr.Member -> {
                if (isTexts(e.e, s) && text(e.name, e.pos) is Expr.Lambda) {
                    val n = (text(e.name, e.pos) as Expr.Lambda).params.size
                    fail("str.${e.name} takes $n value${if (n == 1) "" else "s"}: str.${e.name}(…)", e.pos)
                }
                androidSource(e.e, s)?.let { since("$it.${e.name}", e.pos) }
                val o = ex(e.e, s)
                fold(listOf(o)) { env -> Builtins.member(o(env), e.name) }
            }
            is Expr.Index -> {
                val o = ex(e.e, s)
                val i = ex(e.index, s)
                fold(listOf(o, i)) { env -> Builtins.index(o(env), i(env)) }
            }
            is Expr.Call -> call(e, s)
            is Expr.Lambda -> {
                val inner = Scope(s, e.params)
                val body = ex(e.body, inner)
                val n = e.params.size
                Ev(null) { env ->
                    Fn { args ->
                        env.host.budget.tick()
                        // Not env.child(*...): spreading would copy the array.
                        body(Env(env.host, env, Array<Value>(n) { args.getOrElse(it) { Null } }))
                    }
                }
            }
        }

    private fun name(
        e: Expr.Name,
        s: Scope,
    ): Ev {
        when (val ref = lookup(e.name, s)) {
            is Ref.Local -> return Ev(null) { env -> env.local(ref.depth, ref.index) }
            is Ref.Slot -> {
                // Never shown, run or copied: on screen or in Linux, it would be out.
                if (e.name in secrets) sent?.add(e.name)
                if (e.name in secrets && !secretOk) {
                    fail(
                        "${e.name} is a secret: it goes only into http(...)'s and post(...)'s headers and body, written out in them, not through a let " +
                            "({Authorization: \"Bearer \${${e.name}}\"}), into their URL as enc(${e.name}), or into ${e.name} == null, != null or != \"\"",
                        e.pos,
                    )
                }
                // In the app, a read through the host goes through Compose's state on every use.
                if (!reviewing) {
                    when (val g = globals.getOrNull(ref.index)) {
                        is Global.Let -> g.value.const?.let { return Ev.of(it) }
                        is Global.Asset -> return Ev.of(g.value)
                        else -> {}
                    }
                }
                return Ev(null) { env -> env.host.read(ref.index) }
            }
            null -> {}
        }
        Builtins.constants[e.name]?.let { return Ev.of(it) }
        if (e.name in Builtins.theme) return Ev.of(Col(e.name, 0xff888888.toInt()))
        if (e.name == "time") {
            animated = true
            return Ev(null, { env -> Num(env.host.time()) }, Fast { env -> env.host.time() })
        }
        if (e.name == "screenInset" && ast.kind != OwlKind.App && !(isFace && inScreen != true)) {
            fail("screenInset is for apps with edge: true and faces; a widget's screen ends above the navigation bar", e.pos)
        }
        if (e.name == "screenTop" && ast.kind != OwlKind.App && !(edgeFace && inScreen != true)) {
            fail("screenTop is for apps with statusBar: false and faces with edge: true; anything else starts below the status bar", e.pos)
        }
        if ((e.name == "screenLeft" || e.name == "screenRight") && !(edgeFace && inScreen != true)) {
            fail("${e.name} is for faces with edge: true, which run under a camera cutout or navigation bar at the side", e.pos)
        }
        // Not reserved: widgets that already declare `rows` or `cols` keep their own.
        if (e.name in TILE || e.name == LINUX) {
            since(e.name, e.pos)
            return Ev(null) { env -> env.host.tile(e.name) }
        }
        if (e.name == QUERY) {
            if (ast.kind != OwlKind.Panel) fail("query is the prompt bar's text, which only a panel has", e.pos)
            since(QUERY, e.pos)
            return Ev(null) { env -> env.host.tile(QUERY) }
        }
        ENUMS.entries.firstOrNull { e.name in it.value }?.let { (prop, _) ->
            fail("'${e.name}' isn't a value here: a word like it stands alone, as in $prop: ${e.name}; in an expression, quote it: x ? \"${e.name}\" : …", e.pos)
        }
        fail("unknown name '${e.name}'" + (letHint(e.name, s)?.let { ": $it" } ?: ""), e.pos)
    }

    private fun letHint(
        name: String,
        scope: Scope,
    ): String? {
        val below = "it's declared below; a let reads only the lets above it, so move it up"
        var f: Scope? = scope
        while (f != null) {
            if (name in f.names.subList(f.visible, f.names.size)) return below
            f = f.parent
        }
        if (ast.body.decls.any { it is Decl.Let && it.name == name }) return below
        if (name in nodeLets) {
            return "it's a let inside a node, which only the nodes inside that one see, not the node's own properties or anything outside it; put the let on the parent"
        }
        return null
    }

    private val nodeLets: Set<String> by lazy {
        val names = HashSet<String>()

        fun walk(b: Body?) {
            if (b == null) return
            for (i in b.items) {
                when (i) {
                    is Item.Let -> names += i.name
                    is Item.Node -> walk(i.body)
                    is Item.If -> walk(i.then).also { walk(i.orElse) }
                    is Item.For -> walk(i.body)
                    is Item.Call -> walk(i.body)
                }
            }
            for (d in b.decls) if (d is Decl.Component) walk(d.body)
        }
        walk(ast.body)
        names
    }

    private fun fold(
        inputs: List<Ev>,
        f: (Env) -> Value,
    ): Ev {
        if (inputs.all { it.const != null }) {
            return runCatching { Ev.of(f(Env.root(constHost))) }.getOrElse { Ev(null, f) }
        }
        return Ev(null, f)
    }

    private fun call(
        e: Expr.Call,
        s: Scope,
    ): Ev {
        if (e.args.isNotEmpty() && isTexts(e.args[0], s) && (e.name in texts!! || e.name !in Builtins.all)) return textCall(e, s)
        if (e.name == "paste") fail("paste() puts the clipboard's text into a state, in onTap or onLongPress: pasted = paste()", e.pos)
        if (e.name == "pickImage") fail("pickImage() puts the photo picked into a state, in onTap: photo = pickImage()", e.pos)
        if (e.name == "speech") fail("speech(...) is an action and gives nothing back: tap with onTap: speech(\"toggle\"), and read what's heard from source said = android.speech", e.pos)
        if (e.name in Builtins.actions) fail("${e.name}(...) is an action; use it in a handler like onTap", e.pos)
        if (e.name in setOf("history", "prev")) fail("${e.name}(...) keeps samples over time, so it only works as: let x = ${e.name}(...)", e.pos)
        if (e.name in setOf("cmd", "stream", "http", "file")) fail("${e.name}(...) is a source: source x = ${e.name}(\"...\")", e.pos)
        val b =
            Builtins.all[e.name] ?: run {
                val isLet = ast.body.decls.any { it is Decl.Let && it.name == e.name } || e.name in nodeLets || lookup(e.name, s) is Ref.Local
                val hint = if (isLet) ": '${e.name}' is a let, and a let can't be called; write the expression out where it's used, or make a component for nodes you repeat" else ""
                fail("unknown function '${e.name}'$hint", e.pos)
            }
        since(e.name, e.pos)
        if (e.name == "fmtTime" && e.args.size > 2) since(FMT_TIME_ZONE, e.pos)
        if (e.name == "flatten" && e.args.size > 1) since(FLATTEN_DEPTH, e.pos)
        if ((e.name == "random" || e.name == "shuffle" && e.args.size == 1) && !chance) {
            fail(
                if (e.name == "random") {
                    "random() gives a new number each time it's read; set a state with it in a handler, like onTap: roll = random(1, 6), or use hash(seed, i) in a let"
                } else {
                    "shuffle(list) shuffles anew each time it's read; give it a seed, shuffle(list, seed), with the seed a state set to random(1000000) in a handler"
                },
                e.pos,
            )
        }
        if (e.named.isNotEmpty()) fail("${e.name} takes no named arguments", e.named[0].second.pos)
        if (e.args.size < b.min || e.args.size > b.max) {
            fail("${e.name} takes ${if (b.min == b.max) "${b.min}" else "${b.min}-${b.max}"} arguments, not ${e.args.size}", e.pos)
        }
        if (e.name == "lang") return Ev.of(Str(if (language == TRADITIONAL_CHINESE) "zh" else language))
        val urlSecret = (e.args.singleOrNull() as? Expr.Name)?.takeIf { e.name == "enc" && inUrl && isSecret(it, s) }
        val args = if (urlSecret != null) listOf(withSecrets { ex(urlSecret, s) }) else e.args.map { ex(it, s) }
        val impl = b.impl
        val run: (Env) -> Value = { env ->
            env.host.budget.tick()
            try {
                impl(Args(List(args.size) { args[it](env) }, env.host))
            } catch (x: WidgetError) {
                throw x
            } catch (x: RuntimeException) {
                throw WidgetError("${e.name}: ${x.message}")
            }
        }
        if (b.pure && args.all { it.const != null }) {
            return runCatching { Ev.of(run(Env.root(constHost))) }.getOrElse { x -> fail(x.message ?: "can't evaluate", e.pos) }
        }
        return numericCall(e.name, args, Ev(null, run))
    }

    private class ConstHost : Host {
        override fun read(slot: Int) = throw IllegalStateException()

        override fun write(
            slot: Int,
            value: Value,
        ) = throw IllegalStateException()

        override fun theme(name: String): Int? = null

        override fun time() = 0.0

        override fun act(
            name: String,
            args: List<Value>,
        ) = throw IllegalStateException()

        override val budget = Budget()
    }
}
