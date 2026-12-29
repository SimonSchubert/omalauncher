package dev.omalauncher.widgets.lang

sealed interface Expr {
    val pos: Int

    data class Lit(
        val value: Value,
        override val pos: Int,
    ) : Expr

    data class Name(
        val name: String,
        override val pos: Int,
    ) : Expr

    data class Interp(
        val parts: List<Expr>,
        override val pos: Int,
    ) : Expr

    data class ListLit(
        val items: List<Expr>,
        override val pos: Int,
    ) : Expr

    data class MapLit(
        val entries: List<Pair<String, Expr>>,
        override val pos: Int,
    ) : Expr

    data class Unary(
        val op: String,
        val e: Expr,
        override val pos: Int,
    ) : Expr

    data class Binary(
        val op: String,
        val a: Expr,
        val b: Expr,
        override val pos: Int,
    ) : Expr

    data class Cond(
        val c: Expr,
        val a: Expr,
        val b: Expr,
        override val pos: Int,
    ) : Expr

    data class Member(
        val e: Expr,
        val name: String,
        override val pos: Int,
    ) : Expr

    data class Index(
        val e: Expr,
        val index: Expr,
        override val pos: Int,
    ) : Expr

    data class Call(
        val name: String,
        val args: List<Expr>,
        val named: List<Pair<String, Expr>>,
        override val pos: Int,
    ) : Expr

    data class Lambda(
        val params: List<String>,
        val body: Expr,
        override val pos: Int,
    ) : Expr
}

sealed interface Stmt {
    val pos: Int

    data class Assign(
        val name: String,
        val value: Expr,
        override val pos: Int,
    ) : Stmt

    data class Do(
        val call: Expr,
        override val pos: Int,
    ) : Stmt

    data class If(
        val cond: Expr,
        val then: List<Stmt>,
        val orElse: List<Stmt>,
        override val pos: Int,
    ) : Stmt

    data class Let(
        val name: String,
        val value: Expr,
        override val pos: Int,
    ) : Stmt
}

class Body(
    val props: List<Prop>,
    val handlers: List<Handler>,
    val animations: List<Prop>,
    val items: List<Item>,
    val decls: List<Decl>,
)

class Prop(
    val name: String,
    val value: Expr,
    val pos: Int,
)

class Handler(
    val name: String,
    val stmts: List<Stmt>,
    val pos: Int,
)

sealed interface Item {
    val pos: Int

    class Node(
        val type: String,
        val body: Body,
        override val pos: Int,
    ) : Item

    class If(
        val cond: Expr,
        val then: Body,
        val orElse: Body?,
        override val pos: Int,
    ) : Item

    class For(
        val name: String,
        val index: String?,
        val list: Expr,
        val key: Expr?,
        val body: Body,
        override val pos: Int,
    ) : Item

    class Call(
        val call: Expr.Call,
        val body: Body?,
        override val pos: Int,
    ) : Item

    class Let(
        val name: String,
        val value: Expr,
        override val pos: Int,
    ) : Item
}

sealed interface Decl {
    val name: String
    val pos: Int

    class Source(
        override val name: String,
        val expr: Expr,
        val every: Expr?,
        val json: Boolean,
        val timeout: Expr?,
        override val pos: Int,
        val status: Boolean = false,
        val optional: Boolean = false,
    ) : Decl

    class State(
        override val name: String,
        val init: Expr,
        override val pos: Int,
        val persist: Boolean = false,
        val secret: Boolean = false,
    ) : Decl

    class Let(
        override val name: String,
        val value: Expr,
        override val pos: Int,
        val persist: Boolean = false,
    ) : Decl

    class Asset(
        override val name: String,
        val base64: String,
        override val pos: Int,
    ) : Decl

    class Component(
        override val name: String,
        val params: List<Pair<String, Expr?>>,
        val body: Body,
        override val pos: Int,
    ) : Decl

    class Meta(
        val fields: List<Prop>,
        override val pos: Int,
    ) : Decl {
        override val name get() = "meta"
    }

    class Trigger(
        val kind: String,
        val expr: Expr,
        val stmts: List<Stmt>,
        override val pos: Int,
        val first: Boolean = false,
        val each: Boolean = false,
    ) : Decl {
        override val name get() = kind
    }

    class Strings(
        val sets: List<Pair<String, List<Prop>>>,
        override val pos: Int,
    ) : Decl {
        override val name get() = STRINGS
    }

    class Requires(
        val fields: List<Prop>,
        override val pos: Int,
    ) : Decl {
        override val name get() = "requires"
    }
}

const val STRINGS = "str"

class WidgetAst(
    val name: String?,
    val body: Body,
    val kind: OwlKind = OwlKind.Widget,
)

enum class OwlKind(
    val word: String,
) {
    Widget("widget"),
    Face("face"),
    App("app"),
    Panel("panel"),
    Keybar("keybar"),
    Strip("strip"),
    Wallpaper("wallpaper"),
    ;

    companion object {
        fun of(src: String): OwlKind {
            var i = 0
            while (i < src.length) {
                i =
                    when {
                        src[i].isWhitespace() -> i + 1
                        src.startsWith("//", i) -> src.indexOf('\n', i)
                        src.startsWith("/*", i) -> src.indexOf("*/", i + 2).let { if (it < 0) it else it + 2 }
                        else -> break
                    }
                if (i < 0) return Widget
            }
            val word = src.substring(i, (i until src.length).firstOrNull { src[it] !in WORD } ?: src.length)
            return entries.firstOrNull { it.word == word } ?: Widget
        }

        private val WORD = ('a'..'z').toSet() + ('A'..'Z') + ('0'..'9') + '_'
    }
}
