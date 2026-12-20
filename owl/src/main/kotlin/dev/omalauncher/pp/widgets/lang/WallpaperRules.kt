package dev.omalauncher.pp.widgets.lang

internal val WALLPAPER_PROPS = setOf("background", "padding", "fps")

internal val WALLPAPER_SOURCES = setOf("battery", "power", "modes", "motion", "media")

private val TOUCH_NODES = setOf("Button", "Slider", "Input", "Popup", "Terminal", "Browser")

private val INTO_STATE = setOf("run", "post", "shortcuts", "paste", "pickImage", "pickImages")

internal fun checkWallpaper(body: Body) {
    body.props.firstOrNull { it.name !in WALLPAPER_PROPS }?.let { fail("a wallpaper only takes ${WALLPAPER_PROPS.joinToString()}: it fills the whole screen, behind Android's clock or home", it.pos) }
    body.decls.forEach(::checkDeclaration)
    checkNodes(body)
}

private fun checkDeclaration(d: Decl) {
    when (d) {
        is Decl.Source -> if (!allowed(d.expr)) fail("a wallpaper shows before the phone is unlocked, so it reads only clock and ${WALLPAPER_SOURCES.joinToString { "android.$it" }}: no commands, web or personal data", d.expr.pos)
        is Decl.State -> if (d.persist || d.secret) fail("a wallpaper keeps nothing: its states start over whenever Android starts it, so drop ${if (d.secret) "secret" else "persist"}", d.pos)
        is Decl.Let -> if (d.persist) fail("a wallpaper keeps nothing: drop persist", d.pos)
        is Decl.Trigger -> d.stmts.forEach(::checkStatement)
        is Decl.Component -> checkNodes(d.body)
        is Decl.Requires -> fail("a wallpaper runs no commands, so it requires no packages", d.pos)
        is Decl.Asset, is Decl.Meta, is Decl.Strings -> {}
    }
}

private fun allowed(e: Expr) =
    when (e) {
        is Expr.Name -> e.name == "clock"
        is Expr.Member -> (e.e as? Expr.Name)?.name == "android" && e.name in WALLPAPER_SOURCES
        else -> false
    }

private fun checkStatement(s: Stmt) {
    when (s) {
        is Stmt.If -> (s.then + s.orElse).forEach(::checkStatement)
        is Stmt.Assign -> (s.value as? Expr.Call)?.takeIf { it.name in INTO_STATE }?.let { noAction(it) }
        is Stmt.Do -> noAction(s.call as Expr.Call)
        is Stmt.Let -> {}
    }
}

private fun noAction(call: Expr.Call): Nothing = fail("a wallpaper only draws, so its triggers set states and run no actions like ${call.name}(...)", call.pos)

private fun checkNodes(body: Body) {
    body.handlers.firstOrNull()?.let { fail("Android keeps the touches on the lock screen and home, so a wallpaper takes no ${it.name}: move it with time, every frame { } or source tilt = android.motion", it.pos) }
    for (item in body.items) {
        when (item) {
            is Item.Node -> {
                if (item.type in TOUCH_NODES) fail("a wallpaper can't be touched, so it has no ${item.type}", item.pos)
                if (item.type == "screen") fail("a wallpaper has no screen { }: its nodes are the whole screen already", item.pos)
                checkNodes(item.body)
            }
            is Item.If -> {
                checkNodes(item.then)
                item.orElse?.let(::checkNodes)
            }
            is Item.For -> checkNodes(item.body)
            is Item.Call -> item.body?.let(::checkNodes)
            is Item.Let -> {}
        }
    }
}

private fun fail(
    message: String,
    pos: Int,
): Nothing = throw CompileError(message, pos)
