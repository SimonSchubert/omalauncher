package dev.omalauncher.linux

import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.runtime.Aap
import dev.omalauncher.widgets.runtime.AirPods
import dev.omalauncher.widgets.runtime.StepCounter
import dev.omalauncher.widgets.runtime.Surroundings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// Agents told about `phone` in 0.20, and AGENTS.md files edited since, still call it that.
val LAUNCHER_COMMAND =
    GuestCommand(
        "omalauncher",
        shims = mapOf("phone" to "#!/bin/sh\n# omalauncher: phone was the name of omalauncher until 0.20\nexec omalauncher \"$@\"\n"),
    )

class LauncherCommands(
    private val steps: StepCounter,
    private val airpods: () -> AirPods,
    private val surroundings: () -> Surroundings,
    private val link: () -> ComputerLink,
    private val deviceSync: () -> DeviceSync,
) {
    val all: Map<String, PhoneCommand> =
        linkedMapOf(
            "environment" to { _ -> environment() },
            "steps" to { _ -> steps() },
            "airpods" to { args -> airpods(args.getOrNull(0)?.takeIf { it.isNotEmpty() }, args.getOrNull(1)) },
            "link" to { args -> link().handle(args, deviceSync()) },
            "devices" to { args -> link().devices(args, deviceSync()) },
        )

    private suspend fun environment(): PhoneAnswer {
        val v = withTimeoutOrNull(ENVIRONMENT_MS) { surroundings().updates().first() } ?: return PhoneAnswer.Error("the sensors didn't answer")
        if ((v as Obj).fields.values.all { it == Null }) return PhoneAnswer.Error("this phone has no air pressure, light, temperature or humidity sensor")
        return PhoneAnswer.Ok(v)
    }

    private fun steps(): PhoneAnswer {
        steps.recheck()
        val v = steps.now() as Obj
        return when {
            v.fields["available"] != bool(true) -> PhoneAnswer.Error("no step counter: this phone has none, or this is the launcher from Google Play")
            v.fields["granted"] != bool(true) -> PhoneAnswer.Denied(NOT_ALLOWED.format("physical activity"))
            v.fields["since"] == Null -> PhoneAnswer.Error("no steps counted yet; the launcher counts from when it was allowed")
            else -> PhoneAnswer.Ok(v.without("granted", "available"))
        }
    }

    private suspend fun airpods(
        word: String?,
        arg: String?,
    ): PhoneAnswer {
        if (word != null && word !in CONTROLS) return PhoneAnswer.Usage("airpods: one of ${CONTROLS.joinToString(", ")}")
        val pods = airpods()
        pods.recheck()
        if (!pods.supported) return PhoneAnswer.Error("this phone can't link to AirPods (Android 16 QPR3 or later)")
        if (!pods.granted) return PhoneAnswer.Denied(NOT_ALLOWED.format("Bluetooth"))
        if (!pods.enabled) return PhoneAnswer.Error("Bluetooth is off")
        val updates = pods.updates()
        val v = updates.settle(AIRPODS_MS) { it.flag("connected") && (it.has("left") || it.has("right") || it.has("headset")) }
        if (v == null || !v.flag("connected")) return PhoneAnswer.Error("no AirPods connected")
        if (word == null) return PhoneAnswer.Ok(v.without("supported", "granted"))
        pods.control(word, arg?.takeIf { it.isNotEmpty() }?.let(::argument))
        // A listening mode comes back from the AirPods; the other settings stand as sent at once.
        val after = updates.settle(CONTROL_MS) { it != v } ?: v
        return PhoneAnswer.Ok(after.without("supported", "granted"))
    }

    companion object {
        val UNLISTED = setOf("link")

        private const val AIRPODS_MS = 12_000L
        private const val CONTROL_MS = 2_000L
        private const val ENVIRONMENT_MS = 3_000L
        private val CONTROLS = Aap.MODES + listOf("next", "conversation", "oneBud", "earDetection", "adaptiveLevel")

        private fun argument(text: String): Value =
            when (text) {
                "on" -> bool(true)
                "off" -> bool(false)
                else -> Json.parseOrText(text)
            }
    }
}
