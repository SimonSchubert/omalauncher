package dev.omalauncher.linux

import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import kotlinx.coroutines.delay

interface PhoneSwitches {
    val notificationAccess: Boolean

    suspend fun modes(): Value

    suspend fun hasTorch(): Boolean

    suspend fun torch(arg: Value)

    suspend fun dnd(arg: Value): Boolean

    suspend fun volume(): Value

    suspend fun setVolume(
        arg: Value,
        stream: String,
    )

    suspend fun media(): Value

    suspend fun mediaControl(
        word: String,
        value: Value?,
    )

    suspend fun alarm(): Value
}

class ModeCommands(
    private val phone: PhoneSwitches,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    val all: Map<String, PhoneCommand> =
        linkedMapOf(
            "modes" to { _ -> PhoneAnswer.Ok(phone.modes()) },
            "dnd" to { args -> dnd(args.singleOrNull()) },
            "torch" to { args -> torch(args.singleOrNull()) },
            "volume" to { args -> volume(args) },
            "media" to { args -> media(args) },
            "alarm" to { _ -> PhoneAnswer.Ok(phone.alarm()) },
        )

    private suspend fun dnd(word: String?): PhoneAnswer {
        if (word !in DND) return PhoneAnswer.Usage(DND_USAGE)
        if (!phone.notificationAccess) return PhoneAnswer.Denied(NO_ACCESS)
        if (!phone.dnd(Str(word!!))) return PhoneAnswer.Error("Android hasn't connected the launcher's notification access yet; try again in a moment")
        val on = word != "off"
        sleep(DND_MS)
        return when {
            phone.modes().flag("dnd") == on -> PhoneAnswer.Ok(null)
            on -> PhoneAnswer.Error("Android didn't turn Do Not Disturb on")
            else -> PhoneAnswer.Error("Do Not Disturb stays on: the user or another app turned it on, and Android lets the launcher end only its own")
        }
    }

    private suspend fun torch(word: String?): PhoneAnswer {
        val level = word?.toIntOrNull()?.takeIf { it in 1..100 }
        if (level == null && word != "on" && word != "off") return PhoneAnswer.Usage(TORCH_USAGE)
        if (!phone.hasTorch()) return PhoneAnswer.Error("this phone has no torch")
        val on = word != "off"
        phone.torch(level?.let { Num(it.toDouble()) } ?: Str(word!!))
        repeat(TORCH_TRIES) {
            sleep(TORCH_STEP_MS)
            if (phone.modes().flag("torch") == on) return PhoneAnswer.Ok(null)
        }
        return PhoneAnswer.Error("Android didn't switch the torch; the camera app may be using the camera")
    }

    private suspend fun volume(args: List<String>): PhoneAnswer {
        if (args.isEmpty()) return PhoneAnswer.Ok(phone.volume())
        val level = args[0].toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
        val stream = args.getOrNull(1) ?: STREAMS.first()
        if (args.size > 2 || stream !in STREAMS || (level == null && args[0] !in VOLUME_WORDS)) return PhoneAnswer.Usage(VOLUME_USAGE)
        phone.setVolume(level?.let(::Num) ?: Str(args[0]), stream)
        return PhoneAnswer.Ok(phone.volume())
    }

    private suspend fun media(args: List<String>): PhoneAnswer {
        val word = args.firstOrNull()
        val number = args.getOrNull(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }
        val value: Value? =
            when {
                word == null || (word in MEDIA_WORDS && args.size == 1) -> null
                word == "seek" && args.size == 2 && number != null && number >= 0 -> Num(number)
                word == "speed" && args.size == 2 && number != null && number > 0 -> Num(number)
                word == "action" && args.size == 2 -> Str(args[1])
                else -> return PhoneAnswer.Usage(MEDIA_USAGE)
            }
        if (!phone.notificationAccess) return PhoneAnswer.Denied(NO_ACCESS)
        val now = phone.media()
        if (word == null) return PhoneAnswer.Ok(now.without("available", "art"))
        if (!now.has("package")) return PhoneAnswer.Error("no app has a player open; start one first")
        if (word == "action" && actions(now).none { it == args[1] }) {
            return PhoneAnswer.Error("the player has no action ${args[1]}; it has: ${actions(now).joinToString(", ").ifEmpty { "none" }}")
        }
        phone.mediaControl(word, value)
        return PhoneAnswer.Ok(null)
    }

    private fun actions(media: Value): List<String> =
        ((media as? Obj)?.fields?.get("actions") as? Lst)?.items.orEmpty().mapNotNull { (it as? Obj)?.fields?.get("id")?.toString() }

    companion object {
        private val DND = listOf("on", "off", "priority", "alarms", "none")
        private val STREAMS = listOf("media", "ring", "notification", "alarm")
        private val VOLUME_WORDS = listOf("up", "down", "mute", "unmute")
        private val MEDIA_WORDS = listOf("play", "pause", "toggle", "next", "previous", "open")
        private const val DND_MS = 700L
        private const val TORCH_TRIES = 10
        private const val TORCH_STEP_MS = 100L
        private val DND_USAGE = "dnd ${DND.joinToString("|")}: on is as it was last on; priority, alarms and none say what still gets through"
        private const val TORCH_USAGE = "torch on|off|<1-100>: a number is its brightness in percent, where the phone can dim it"
        private val VOLUME_USAGE = "volume [<0-100>|${VOLUME_WORDS.joinToString("|")} [${STREAMS.joinToString("|")}]]"
        private val MEDIA_USAGE = "media [${MEDIA_WORDS.joinToString("|")} | seek <seconds> | speed <factor> | action <id>]"
        const val NO_ACCESS =
            "the launcher has no notification access, which shows what's playing and switches Do Not Disturb; the user turns it on in the launcher's settings (permissions)"
    }
}
