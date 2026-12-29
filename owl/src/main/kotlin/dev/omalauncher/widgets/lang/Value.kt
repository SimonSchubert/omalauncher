package dev.omalauncher.widgets.lang

import java.math.BigDecimal

/** Plain data with structural equality, so a command that prints the same output twice invalidates nothing. */
sealed interface Value {
    val truthy: Boolean get() = true
}

data object Null : Value {
    override val truthy get() = false

    override fun toString() = "null"
}

@JvmInline
value class Num(
    val v: Double,
) : Value {
    override val truthy get() = v != 0.0 && !v.isNaN()

    override fun toString(): String {
        val a = kotlin.math.abs(v)
        if (v == Math.rint(v) && a < 1e15) return v.toLong().toString()
        // Double.toString writes these without an exponent already.
        if (a >= 1e-3 && a < 1e7 || !v.isFinite()) return v.toString()
        // As JavaScript writes numbers: plain from 1e-6 to 1e21, so a time with a fraction in a URL
        // reads 1792231445.5 and not 1.7922314455E9; 1.5e-7 and 1e+21 past them.
        val d = BigDecimal(v.toString()).stripTrailingZeros()
        if (a >= 1e-6 && a < 1e21) return d.toPlainString()
        val digits = d.unscaledValue().abs().toString()
        val exp = digits.length - 1 - d.scale()
        val mantissa = if (digits.length == 1) digits else digits[0] + "." + digits.substring(1)
        return (if (v < 0) "-" else "") + mantissa + "e" + (if (exp >= 0) "+" else "") + exp
    }
}

@JvmInline
value class Str(
    val v: String,
) : Value {
    override val truthy get() = v.isNotEmpty()

    override fun toString() = v
}

@JvmInline
value class Bool(
    val v: Boolean,
) : Value {
    override val truthy get() = v

    override fun toString() = v.toString()
}

data class Col(
    val theme: String?,
    val argb: Int,
    val alpha: Float = 1f,
) : Value {
    override fun toString() = theme ?: "#%08x".format(argb)
}

data class Lst(
    val items: List<Value>,
) : Value {
    internal val depth: Int
    internal val size: Long

    init {
        var d = 0
        var n = 1L
        for (v in items) {
            d = maxOf(d, depthOf(v))
            n += sizeOf(v)
        }
        depth = d + 1
        size = n
        checkNesting(depth, size)
    }

    override val truthy get() = items.isNotEmpty()

    override fun toString() = StringBuilder().also { appendText(this, it) }.toString()
}

data class Obj(
    val fields: Map<String, Value>,
) : Value {
    internal val depth: Int
    internal val size: Long

    init {
        var d = 0
        var n = 1L
        for (v in fields.values) {
            d = maxOf(d, depthOf(v))
            n += sizeOf(v)
        }
        depth = d + 1
        size = n
        checkNesting(depth, size)
    }

    override val truthy get() = fields.isNotEmpty()

    override fun toString() = StringBuilder().also { appendText(this, it) }.toString()
}

/** Doubling a text or a list of lists in a reduce takes a few steps of the budget and gigabytes of memory: an OutOfMemoryError would take the launcher down. */
const val MAX_TEXT = 4 shl 20

const val MAX_NESTING = 2000

const val MAX_VALUES = 10_000_000L

private fun depthOf(v: Value) =
    when (v) {
        is Lst -> v.depth
        is Obj -> v.depth
        else -> 0
    }

private fun sizeOf(v: Value) =
    when (v) {
        is Lst -> v.size
        is Obj -> v.size
        else -> 1L
    }

private fun checkNesting(
    depth: Int,
    size: Long,
) {
    if (depth > MAX_NESTING) throw WidgetError("lists nested more than $MAX_NESTING deep")
    if (size > MAX_VALUES) throw WidgetError("a list holding more than ${MAX_VALUES / 1_000_000}M values")
}

fun checkText(length: Int) {
    if (length > MAX_TEXT) throw WidgetError("text over ${MAX_TEXT shr 20}M characters")
}

private fun appendText(
    v: Value,
    out: StringBuilder,
) {
    when (v) {
        is Lst -> {
            out.append('[')
            v.items.forEachIndexed { i, x ->
                if (i > 0) out.append(", ")
                appendText(x, out)
            }
            out.append(']')
        }
        is Obj -> {
            out.append('{')
            var first = true
            for ((k, x) in v.fields) {
                if (!first) out.append(", ")
                first = false
                out.append(k).append(": ")
                appendText(x, out)
            }
            out.append('}')
        }
        else -> out.append(v.toString())
    }
    checkText(out.length)
}

data class Gradient(
    val radial: Boolean,
    val coords: List<Float>,
    val colors: List<Col>,
) : Value

class Fn(
    val call: (List<Value>) -> Value,
) : Value {
    override fun toString() = "<fn>"
}

val TRUE = Bool(true)
val FALSE = Bool(false)

fun bool(b: Boolean) = if (b) TRUE else FALSE

fun Value.num(): Double? =
    when (this) {
        is Num -> v
        is Str -> v.trim().removeSuffix("%").trim().toDoubleOrNull()
        is Bool -> if (v) 1.0 else 0.0
        else -> null
    }

fun Value.text(): String =
    when (this) {
        Null -> "…"
        is Str -> v.trimEnd().trimStart('\n', '\r')
        else -> toString()
    }

fun Value?.textOrNull(): String? = this?.takeIf { it != Null }?.toString()

fun Value?.textFields(): Map<String, String> = (this as? Obj)?.fields.orEmpty().mapValues { it.value.toString() }

open class WidgetError(
    message: String,
) : RuntimeException(message)

class WidgetStopped(
    message: String,
) : WidgetError(message)

/** #rrggbbaa is CSS order. */
fun parseHex(hex: String): Int? {
    val h = hex.removePrefix("#")
    val full =
        when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("") + "ff"
            6 -> h + "ff"
            8 -> h
            else -> return null
        }
    val rgba = full.toLongOrNull(16) ?: return null
    val a = (rgba and 0xff).toInt()
    return (a shl 24) or ((rgba ushr 8).toInt() and 0x00ffffff)
}
