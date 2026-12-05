package dev.omalauncher.widgets

import android.Manifest
import android.content.Context
import dev.omalauncher.system.declares
import dev.omalauncher.widgets.lang.Global
import dev.omalauncher.widgets.lang.Program

internal class BuildLimits(
    val readsTexts: Boolean,
    val readsCallLog: Boolean,
) {
    fun warnings(program: Program): List<String> {
        val kinds = program.globals.filterIsInstance<Global.Source>().map { it.kind }.toSet()
        return buildList {
            if (!readsTexts && "android.sms" in kinds) add(NO_TEXTS)
            if (!readsCallLog && "android.calls" in kinds) add(NO_CALL_LOG)
        }
    }

    val guide: String
        get() {
            if (readsTexts && readsCallLog) return ""
            val cant =
                listOfNotNull(
                    if (readsTexts) null else "text messages",
                    if (readsCallLog) null else "the call log",
                ).joinToString(" or ")
            return "\n## What this launcher can't read\n\n" +
                "This is the launcher from Google Play, which can't read $cant: Play allows that only to the phone's " +
                "messaging and phone apps.\n" +
                (if (readsTexts) "" else "- $NO_TEXTS\n") +
                (if (readsCallLog) "" else "- $NO_CALL_LOG\n") +
                "\nWhen the user asks for a messages app, a widget of texts or login codes, or a call history, say that this " +
                "launcher can't read them before writing anything, and offer what works here instead.\n"
        }

    companion object {
        const val NO_TEXTS =
            "android.sms has no texts in this launcher (the one from Google Play): `available` is false, its lists stay " +
                "empty and sms(\"send\", …) only opens the messaging app with the text filled in. Don't build a widget or " +
                "app that shows texts here; a button that opens the messaging app works."

        const val NO_CALL_LOG =
            "android.calls has no call log in this launcher (the one from Google Play): `log` is false, and `calls` holds " +
                "only calls seen in notifications from the user's calls(\"request\") on, none from before. Contacts, " +
                "calling and a keypad work; a history of past calls doesn't."

        fun of(context: Context) =
            BuildLimits(
                readsTexts = context.declares(Manifest.permission.READ_SMS),
                readsCallLog = context.declares(Manifest.permission.READ_CALL_LOG),
            )
    }
}
