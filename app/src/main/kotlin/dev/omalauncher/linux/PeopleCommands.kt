package dev.omalauncher.linux

import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.runtime.SmsSent

enum class PhoneGrant { NotInThisLauncher, Refused, Granted }

interface PhonePeople {
    fun locked(): Boolean

    suspend fun texts(): Value?

    fun textSending(): PhoneGrant

    fun textsApp(): ScreenApp?

    suspend fun sendText(
        to: String,
        text: String,
    ): SmsSent

    fun writeText(
        to: String,
        text: String,
    ): Boolean

    suspend fun calls(): Value?

    fun mayCall(): Boolean

    fun phoneApp(): ScreenApp?

    fun call(number: String): Boolean

    fun dial(number: String): Boolean
}

class PeopleCommands(
    private val phone: PhonePeople,
    private val consent: ScreenConsent,
) {
    val all: Map<String, PhoneCommand> =
        linkedMapOf(
            "sms" to { args -> sms(args) },
            "calls" to { args -> calls(args) },
            "contacts" to { args -> if (args.size > 1) PhoneAnswer.Usage(CONTACTS_USAGE) else contacts(args.firstOrNull().orEmpty()) },
        )

    private suspend fun sms(args: List<String>): PhoneAnswer {
        val word = args.firstOrNull()
        return when {
            word == null -> texts { PhoneAnswer.Ok(it.fields["threads"] ?: Lst(emptyList())) }
            word == "thread" && args.size == 2 -> thread(args[1])
            word == "send" && args.size == 3 && dialable(args[1]) && args[2].isNotBlank() -> send(args[1].trim(), args[2])
            word == "write" && args.size in 2..3 && dialable(args[1]) -> if (phone.writeText(args[1].trim(), args.getOrNull(2).orEmpty())) PhoneAnswer.Ok(null) else PhoneAnswer.Error("no messaging app opened")
            else -> PhoneAnswer.Usage(SMS_USAGE)
        }
    }

    private suspend fun texts(then: (Obj) -> PhoneAnswer): PhoneAnswer {
        val v = phone.texts() as? Obj ?: return PhoneAnswer.Error("Android didn't answer with the texts")
        if (!v.flag("available")) return PhoneAnswer.Error(NO_TEXTS)
        if (!v.flag("granted")) return PhoneAnswer.Denied(NOT_ALLOWED.format("texts"))
        return then(v)
    }

    private suspend fun thread(id: String): PhoneAnswer =
        texts { v ->
            val messages = items(v, "messages").filter { it.fields["thread"]?.toString() == id }
            if (messages.isEmpty()) PhoneAnswer.Error("no thread $id; `omalauncher sms` lists them") else PhoneAnswer.Ok(Lst(messages.map { it.without("thread") }))
        }

    private suspend fun send(
        to: String,
        text: String,
    ): PhoneAnswer {
        when (phone.textSending()) {
            PhoneGrant.NotInThisLauncher -> return PhoneAnswer.Error("$NO_SENDING; $WRITE_INSTEAD")
            PhoneGrant.Refused -> return PhoneAnswer.Denied("the launcher isn't allowed to send texts; a messages widget asks, or Android's settings for the app; $WRITE_INSTEAD")
            PhoneGrant.Granted -> Unit
        }
        asked(phone.textsApp(), "messaging", WRITE_INSTEAD)?.let { return it }
        return when (phone.sendText(to, text)) {
            SmsSent.Yes -> PhoneAnswer.Ok(null)
            SmsSent.No -> PhoneAnswer.Error("Android didn't send it; is there phone service?")
            SmsSent.NoWordYet -> PhoneAnswer.Error("Android hasn't said whether it went out; look at the thread before sending it again")
        }
    }

    private suspend fun calls(args: List<String>): PhoneAnswer {
        val word = args.firstOrNull()
        return when {
            word == null -> log()
            word == "call" && args.size == 2 && dialable(args[1]) -> call(args[1].trim())
            word == "dial" && args.size == 2 && dialable(args[1]) -> if (phone.dial(args[1].trim())) PhoneAnswer.Ok(null) else PhoneAnswer.Error("no phone app opened")
            else -> PhoneAnswer.Usage(CALLS_USAGE)
        }
    }

    private suspend fun log(): PhoneAnswer {
        val v = phone.calls() as? Obj ?: return PhoneAnswer.Error(NO_CALLS_ANSWER)
        if (!v.flag("granted")) return PhoneAnswer.Denied(NOT_ALLOWED.format("calls"))
        return PhoneAnswer.Ok(Lst(items(v, "calls").map { it.without("icon", "dial", "callable", "contact") }))
    }

    private suspend fun call(number: String): PhoneAnswer {
        if (!phone.mayCall()) return PhoneAnswer.Denied("the launcher isn't allowed to start calls; a phone widget asks, or Android's settings for the app; $DIAL_INSTEAD")
        asked(phone.phoneApp(), "phone", DIAL_INSTEAD)?.let { return it }
        return if (phone.call(number)) PhoneAnswer.Ok(null) else PhoneAnswer.Error("Android didn't start the call")
    }

    private suspend fun contacts(name: String): PhoneAnswer {
        val v = phone.calls() as? Obj ?: return PhoneAnswer.Error(NO_CALLS_ANSWER)
        if (!v.flag("contactsGranted")) return PhoneAnswer.Denied(NOT_ALLOWED.format("contacts"))
        val found = items(v, "contacts").filter { it.fields["name"].toString().contains(name.trim(), ignoreCase = true) }
        return PhoneAnswer.Ok(Lst(found.map { it.without("contact", "dial") }))
    }

    private suspend fun asked(
        app: ScreenApp?,
        kind: String,
        instead: String,
    ): PhoneAnswer? {
        if (phone.locked()) return PhoneAnswer.Error(LOCKED)
        app ?: return PhoneAnswer.Error("Android has no default $kind app, so the user can't be asked whether you may use it; $instead")
        return when (consent.ask(app)) {
            ScreenAnswer.Yes -> if (phone.locked()) PhoneAnswer.Error(LOCKED) else null
            ScreenAnswer.No -> PhoneAnswer.Denied("the user was asked and said no to you using ${app.label}")
            ScreenAnswer.Unanswered -> PhoneAnswer.Denied("the user was asked whether you may use ${app.label} and didn't answer in time; the next try asks again")
            ScreenAnswer.NotAsked -> PhoneAnswer.Denied("$NOT_ASKED; $instead")
        }
    }

    private fun items(
        v: Obj,
        key: String,
    ): List<Obj> = (v.fields[key] as? Lst)?.items.orEmpty().filterIsInstance<Obj>()

    private fun dialable(number: String) = number.any(Char::isDigit)

    companion object {
        private const val SMS_USAGE = "sms [thread <id> | send <number> <text> | write <number> [text]]"
        private const val CALLS_USAGE = "calls [call <number> | dial <number>]"
        private const val CONTACTS_USAGE = "contacts [name]: the contacts whose name has it, all of them without"
        private const val NO_CALLS_ANSWER = "Android didn't answer with the calls and contacts"
        private const val WRITE_INSTEAD = "`omalauncher sms write <number> <text>` opens the messaging app with the text, for the user to send"
        private const val DIAL_INSTEAD = "`omalauncher calls dial <number>` opens the phone app with the number, for the user to call"
        const val NO_TEXTS = "this launcher can't read texts: only the one from GitHub or F-Droid can, Google Play doesn't allow it"
        const val NO_SENDING = "this launcher can't send texts: only the one from GitHub or F-Droid can, Google Play doesn't allow it"
        const val LOCKED = "the phone is locked or its screen is off; texts and calls go out only while the user has it unlocked"
        const val NOT_ASKED =
            "the user has to say yes first, on a card the launcher shows with \"screen lock and agents\" on in its settings " +
                "(permissions); that's off, or this is the launcher from Google Play, which doesn't have it"
    }
}
