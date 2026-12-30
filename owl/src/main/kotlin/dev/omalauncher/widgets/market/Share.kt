package dev.omalauncher.widgets.market

import dev.omalauncher.widgets.lang.CompileError
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Lexer
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Source
import dev.omalauncher.widgets.lang.T
import dev.omalauncher.widgets.lang.Token
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * A widget file in a link, the same as the desktop app's (omarchy-widgets share):
 *
 *     https://simonschubert.github.io/omarchy-widgets/w#owl1.<data>
 *
 * `<data>` is the file's UTF-8 bytes, raw DEFLATE-compressed (no zlib or gzip
 * header), in unpadded base64url. It sits after the `#`, so it never reaches a
 * server.
 */
object Share {
    const val PREFIX = "owl1."
    const val LINK = "https://simonschubert.github.io/omarchy-widgets/w#"
    const val HOST = "simonschubert.github.io"
    const val PATH = "/omarchy-widgets/w"

    /** What a version 40 QR code holds in byte mode at error correction L. */
    const val MAX_LINK = 2953

    fun link(text: String) = LINK + encode(text)

    fun pasteLink(id: String) = LINK + PASTE + id

    const val PASTE = "dpaste."

    fun pasteId(s: String): String? {
        if (s.contains(PREFIX)) return null
        val at = s.indexOf(PASTE)
        if (at < 0) return null
        return s.substring(at + PASTE.length).trim().takeIf(Paste.ID::matches)
    }

    fun received(text: String) = if (minify(text) == text) format(text) else text

    fun encode(text: String): String {
        val d = Deflater(Deflater.BEST_COMPRESSION, true)
        try {
            d.setInput(text.toByteArray(Charsets.UTF_8))
            d.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!d.finished()) out.write(buf, 0, d.deflate(buf))
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
        } finally {
            d.end()
        }
    }

    fun prepare(text: String): String {
        val tokens = lex(text) ?: return text
        val out = StringBuilder()
        var at = 0
        var depth = 0
        var k = 0
        while (k < tokens.size) {
            val t = tokens[k]
            out.append(text, at, t.pos)
            val placement =
                depth == 1 && (t.isId("page") || t.isId("order")) && (t.nl || tokens[k - 1].let { it.isP("{") || it.isP(";") }) &&
                    tokens.getOrNull(k + 1)?.isP(":") == true && tokens.getOrNull(k + 2)?.type == T.Num
            if (placement) {
                var last = k + 2
                if (tokens.getOrNull(k + 3)?.let { it.isP(";") && !it.nl } == true) last++
                at = tokens[last].let { it.pos + it.text.length }
                if (text.substring(text.lastIndexOf('\n', t.pos - 1) + 1, t.pos).isBlank()) {
                    val eol = text.indexOf('\n', at)
                    val rest = text.substring(at, if (eol < 0) text.length else eol)
                    if (rest.isBlank() || rest.trimStart().startsWith("//")) at = if (eol < 0) text.length else eol + 1
                }
                if (at == text.length || text[at] == '\n' || text[at - 1] == '\n') {
                    while (out.isNotEmpty() && (out.last() == ' ' || out.last() == '\t')) out.setLength(out.length - 1)
                }
                k = last + 1
                continue
            }
            if (t.type == T.Eof) break
            if (t.isP("{")) depth++
            if (t.isP("}")) depth--
            at = t.pos + t.text.length
            out.append(text, t.pos, at)
            k++
        }
        return out.toString()
    }

    fun minify(text: String): String {
        val src = prepare(text)
        val tokens = lex(src) ?: return src
        return join(tokens) { a, b, _ -> if (b.nl) "\n" else if (apart(a, b)) " " else "" }
    }

    fun format(text: String): String {
        val tokens = lex(text) ?: return text
        val open = ArrayList<Int>()
        var line = 0
        var ternary = 0
        return join(tokens) { a, b, k ->
            when {
                a.isP("{") || a.isP("(") || a.isP("[") -> open += line
                a.isP("}") || a.isP(")") || a.isP("]") -> open.removeLastOrNull()
                a.isP("?") -> ternary++
                a.isP(":") && ternary > 0 -> ternary--
            }
            val unary = (a.isP("-") || a.isP("+")) && !operand(tokens.getOrNull(k - 2)) || a.isP("!")
            when {
                b.nl -> {
                    line++
                    ternary = 0
                    val levels = (if (b.isP("}") || b.isP(")") || b.isP("]")) open.dropLast(1) else open).distinct().size
                    "\n" + "  ".repeat(levels)
                }
                apart(a, b) -> " "
                unary || a.isP(".") || b.isP(".") || b.isP(",") || b.isP(";") || b.isP(")") || b.isP("]") -> ""
                a.isP("(") || a.isP("[") -> ""
                a.isP("{") && b.isP("}") -> ""
                b.isP("(") || b.isP("[") -> if (operand(a) && a.text !in KEYWORDS) "" else " "
                b.isP(":") -> if (ternary > 0) " " else ""
                else -> " "
            }
        }
    }

    private fun lex(text: String): List<Token>? =
        try {
            Lexer(text).run()
        } catch (e: CompileError) {
            null
        }

    private fun join(
        tokens: List<Token>,
        gap: (Token, Token, Int) -> String,
    ): String {
        val out = StringBuilder()
        for (k in tokens.indices) {
            val t = tokens[k]
            if (k > 0) out.append(if (t.type == T.Eof) "\n" else gap(tokens[k - 1], t, k))
            out.append(t.text)
        }
        return out.toString()
    }

    private val KEYWORDS = setOf("if", "else", "for", "in", "let", "state", "source", "asset", "component", "meta", "requires", "every", "at", "when", "on", "widget", "key", "persist")

    private fun operand(t: Token?) = t != null && (t.type != T.Punct || t.isP(")") || t.isP("]"))

    private fun apart(
        a: Token,
        b: Token,
    ): Boolean {
        val x = a.text.last()
        val y = b.text.first()
        fun word(c: Char) = c.isLetterOrDigit() || c == '_'
        return word(x) && word(y) ||
            a.type == T.Num && y == '.' ||
            "$x$y" in Lexer.TWO || "$x$y" == "//" || "$x$y" == "/*" ||
            a.type == T.Str && b.type == T.Str || x == '"' && y == '"'
    }

    fun fits(link: String) = link.length <= MAX_LINK

    fun decode(s: String): String {
        val at = s.indexOf(PREFIX)
        if (at < 0) throw ShareError(ShareFault.NotALink)
        val data = s.substring(at + PREFIX.length).trim().trimEnd('=')
        val bytes =
            try {
                Base64.getUrlDecoder().decode(data)
            } catch (e: IllegalArgumentException) {
                throw ShareError(ShareFault.Damaged)
            }
        val inf = Inflater(true)
        try {
            // A raw inflater wants one byte past the end of the stream.
            inf.setInput(bytes + 0)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!inf.finished()) {
                val n =
                    try {
                        inf.inflate(buf)
                    } catch (e: DataFormatException) {
                        throw ShareError(ShareFault.Damaged)
                    }
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) throw ShareError(ShareFault.CutShort)
                out.write(buf, 0, n)
                if (out.size() > Review.MAX_BYTES) throw ShareError(ShareFault.TooBig, Review.MAX_BYTES / 1024)
            }
            val decoder = Charsets.UTF_8.newDecoder()
            val text =
                try {
                    decoder.decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()
                } catch (e: java.nio.charset.CharacterCodingException) {
                    throw ShareError(ShareFault.NotText)
                }
            return received(text)
        } finally {
            inf.end()
        }
    }
}

enum class ShareFault(
    val english: String,
) {
    NotALink("not a widget link"),
    Damaged("the link is damaged"),
    CutShort("the link is cut short"),
    TooBig("the widget is over %s KB"),
    NotText("the widget isn't text"),
    HostStatus("%s said %s"),
    HostUnexpected("%s sent something unexpected"),
    HostUnreachable("can't reach %s"),
    HostGone("it expired or was deleted from %s"),
}

class ShareError(
    val fault: ShareFault,
    vararg val args: Any,
) : Exception(fault.english.format(*args))

class Shared(
    val text: String,
) {
    val program: Program?
    val error: String?

    init {
        var p: Program? = null
        var e: String? = null
        try {
            p = Compiler.compile(text)
        } catch (x: CompileError) {
            e = "doesn't compile: " + Source(text).format(x)
        }
        program = p
        error = e
    }

    val name get() = program?.name.orEmpty()
    val description get() = Catalog.metaText(program?.meta?.get("description")).orEmpty()
    val version get() = Catalog.metaText(program?.meta?.get("version")).orEmpty()
    val commands get() = program?.commands.orEmpty()
    val requires get() = program?.requires.orEmpty()

    /** Without comments: they're the sender talking to whoever reads the file, the reviewing agent included. */
    val forReview get() = Share.format(Share.minify(text))

    val risks get() = Review.risks(commands)

    val fileName: String
        get() = "$FILE_PREFIX${Submit.slug(name)}.owl"

    companion object {
        const val FILE_PREFIX = "shared-"
    }
}
