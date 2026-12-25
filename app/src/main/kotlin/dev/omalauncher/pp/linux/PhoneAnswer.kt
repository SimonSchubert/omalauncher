package dev.omalauncher.pp.linux

import dev.omalauncher.pp.widgets.lang.Bool
import dev.omalauncher.pp.widgets.lang.Json
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Value
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull

typealias PhoneCommand = suspend (args: List<String>) -> PhoneAnswer

sealed class PhoneAnswer(
    val text: String,
) {
    class Ok(
        value: Value?,
    ) : PhoneAnswer("ok" + (value?.let { "\n" + (Json.write(it) ?: "null") } ?: ""))

    class OkJson(
        json: String,
    ) : PhoneAnswer("ok\n$json")

    /** Nothing to say: exit code 1. */
    class Error(
        message: String,
    ) : PhoneAnswer("error: $message")

    /** Wrong arguments: exit code 2. */
    class Usage(
        message: String,
    ) : PhoneAnswer("usage: $message")

    /** Not allowed: exit code 3. */
    class Denied(
        message: String,
    ) : PhoneAnswer("denied: $message")
}

internal const val NOT_ALLOWED = "the launcher isn't allowed the %s; a widget that shows it asks, or Android's settings for the app"

internal fun Value.flag(key: String) = ((this as? Obj)?.fields?.get(key) as? Bool)?.v == true

internal fun Value.has(key: String) = (this as? Obj)?.fields?.get(key).let { it != null && it != Null && !(it is Num && it.v.isNaN()) }

internal fun Value.without(vararg keys: String): Value = (this as? Obj)?.let { o -> Obj(o.fields - keys.toSet()) } ?: this

internal suspend fun <T> Flow<T>.settle(
    ms: Long,
    done: (T) -> Boolean,
): T? {
    var last: T? = null
    return withTimeoutOrNull(ms) { onEach { last = it }.first(done) } ?: last
}
