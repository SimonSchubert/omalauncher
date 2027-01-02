package dev.omalauncher.widgets

import android.Manifest
import android.content.Context
import dev.omalauncher.ScreenAgent
import dev.omalauncher.storage.PhoneStorage
import dev.omalauncher.system.declares
import dev.omalauncher.widgets.lang.Global
import dev.omalauncher.widgets.lang.Program

internal class BuildLimits(
    val readsTexts: Boolean,
    val readsCallLog: Boolean,
    val usesScreen: Boolean,
    val reachesAllFiles: Boolean,
    val countsSteps: Boolean,
) {
    fun warnings(program: Program): List<String> {
        val kinds = program.globals.filterIsInstance<Global.Source>().map { it.kind }.toSet()
        return buildList {
            if (!readsTexts && "android.sms" in kinds) add(NO_TEXTS)
            if (!readsCallLog && "android.calls" in kinds) add(NO_CALL_LOG)
            if (!countsSteps && "android.steps" in kinds) add(NO_STEPS)
        }
    }

    val guide: String get() = (if (usesScreen) SCREEN else "") + cant

    val storage: String get() = if (reachesAllFiles) ALL_FILES else OWN_FILES

    val abilities: String get() = ABILITIES + (if (usesScreen) SCREEN_ABILITY else "") + ABILITIES_ASKED

    private val cant: String
        get() {
            if (readsTexts && readsCallLog && countsSteps) return ""
            val cant =
                listOfNotNull(
                    if (readsTexts) null else "text messages",
                    if (readsCallLog) null else "the call log",
                    if (countsSteps) null else "the steps walked",
                ).joinToString(" or ")
            return "\n## What this launcher can't read\n\n" +
                "This is the launcher from Google Play, which can't read $cant: Play restricts which apps may.\n" +
                (if (readsTexts) "" else "- $NO_TEXTS\n") +
                (if (readsCallLog) "" else "- $NO_CALL_LOG\n") +
                (if (countsSteps) "" else "- $NO_STEPS\n") +
                "\nWhen the user asks for a messages app, a widget of texts or login codes, a call history or a step counter, say that this " +
                "launcher can't read them before writing anything, and offer what works here instead.\n"
        }

    companion object {
        private const val ABILITIES =
            "## What you can do here\n\n" +
                "Besides working in this Linux, you can do these on the user's phone:\n\n" +
                "- write and change home-screen widgets, apps, games, panels and animated wallpapers (`.owl` files)\n" +
                "- change the launcher's theme, wallpaper and look, and what's on home and where\n" +
                "- read the phone's location, calendar, battery and sensors, where the launcher was allowed them\n" +
                "- send notifications, share files to Android apps, and copy files from and to the phone folders the user picked\n" +
                "- read and switch Do Not Disturb, the torch and the volumes, control what's playing, and read the next alarm\n" +
                "- read the user's texts, calls and contacts, send a text and start a call, where the launcher was allowed them\n"

        const val OWN_FILES = "/sdcard is the phone's own storage, but it shows only the files Linux put there itself."

        const val ALL_FILES =
            "/sdcard is the phone's own storage. It shows every file on it once the user turns on \"all files\" in the " +
                "launcher's settings (permissions); they are the user's real photos, downloads and documents, so don't change " +
                "or delete any they didn't ask you to. While that's off, it shows only the files Linux put there itself."

        private const val SCREEN_ABILITY =
            "- see and control the phone's screen, in any Android app: read what's on it, take screenshots, open apps, " +
                "tap, type, scroll and swipe, with `omalauncher screen`. It works through the launcher's Android " +
                "accessibility service, which the user turns on once in the launcher's settings (permissions, \"screen " +
                "lock and agents\"); acting in an app then asks them for that app\n"

        private const val ABILITIES_ASKED =
            "\nWhen the user asks what you can do, name these too. Before telling them something on the phone can't be " +
                "done, look here and in `omalauncher --help`.\n"

        const val SCREEN =
            "\n## The screen\n\n" +
                "`omalauncher screen` lists what's on the phone's screen: each node with an id, its text and bounds, a field's `label`, and `disabled` when it can't be used. A terminal's text is what it shows. " +
                "`omalauncher screen shot` saves a PNG of it to look at; a small round bubble at its edge is the launcher's voice bubble, not part of the app, and your taps go through it. `omalauncher screen open <app>` starts an Android or Linux app by " +
                "its name (or opens a link); start there rather than looking for its icon. `tap` and `hold` (a long press) " +
                "take a node's id, a point, or the text on the node: `omalauncher screen tap Send`. Prefer ids and text to points: a tap can move what's below it. A number alone is an id, so a key that says 7 is `tap text 7`. `scroll down` (up, left, " +
                "right; with an id, the list that node is in) reaches what's further down a page, `scroll to <text>` scrolls until something says it, `swipe <x1> <y1> <x2> <y2>` " +
                "anything else a finger drags, `zoom in` (out) pinches a map or picture. `set <id> <value>` moves a slider within its `range`. `type <text>` types at the cursor, `fill <field> <text>` replaces the text of a field, given by its id or label, " +
                "`key enter` (tab, backspace, selectall, copy, paste and the like) presses a key. `wait <text>` waits until something with that " +
                "text shows, rather than listing the screen again and again while an app loads. `back`, `home` and `recents` are " +
                "Android's, `notifications` and `quick` pull down its notifications and quick settings (`back` closes them; it leaves an app too, so don't use it to put the keyboard away). " +
                "Each command returns once the screen has settled, so don't sleep after one. The listing has a line per node, for grep. Use them for what the user asks done in an app that no command does, such as sending a message " +
                "or changing a setting, not for what an `omalauncher` command or a widget already does. List the screen " +
                "again after each step: ids last only until it changes. Acting in an app asks the user once for each app; " +
                "when they say no (exit 3), stop and tell them, don't look for another way in; when they didn't answer, ask them before trying again. The user turns this on in " +
                "the launcher's settings (permissions, \"screen lock and agents\"); until then every `omalauncher screen` " +
                "exits 3 and says so.\n"

        const val NO_TEXTS =
            "android.sms has no texts in this launcher (the one from Google Play): `available` is false, its lists stay " +
                "empty and sms(\"send\", …) only opens the messaging app with the text filled in. Don't build a widget or " +
                "app that shows texts here; a button that opens the messaging app works."

        const val NO_CALL_LOG =
            "android.calls has no call log in this launcher (the one from Google Play): `log` is false, and `calls` holds " +
                "only calls seen in notifications from the user's calls(\"request\") on, none from before. Contacts, " +
                "calling and a keypad work; a history of past calls doesn't."

        const val NO_STEPS =
            "android.steps counts nothing in this launcher (the one from Google Play): `available` is false and `today` " +
                "stays 0, and `omalauncher steps` says there is no step counter."

        fun of(context: Context) =
            BuildLimits(
                readsTexts = context.declares(Manifest.permission.READ_SMS),
                readsCallLog = context.declares(Manifest.permission.READ_CALL_LOG),
                usesScreen = ScreenAgent.declared(context),
                reachesAllFiles = PhoneStorage.canAskForAllFiles(context),
                countsSteps = context.declares(Manifest.permission.ACTIVITY_RECOGNITION),
            )
    }
}
