package dev.omalauncher.ui.voice

import android.Manifest
import android.content.Intent
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.AssistActivity
import dev.omalauncher.Runtime
import dev.omalauncher.ScreenAgent
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.system.declares
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BelowAnchorStart
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.ScreenAccessRow
import dev.omalauncher.ui.TextSize
import dev.omalauncher.voice.ModelFiles
import dev.omalauncher.voice.OwnSpeech
import dev.omalauncher.voice.ParakeetModel
import dev.omalauncher.voice.SupertonicModel
import dev.omalauncher.voice.TinyAsrModel
import dev.omalauncher.voice.VoiceSession
import java.util.Locale

@Composable
internal fun VoiceSettings(
    host: Runtime,
    onDismiss: () -> Unit,
) {
    val session = host.voice
    val speaker = host.speaker
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    var returns by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        speaker.warmUp()
        returns++
        onPauseOrDispose {}
    }
    // The engine can't say what it has before it's up.
    val ready = speaker.ready
    val language = session.language
    val launcher = configuration.locales[0]
    val shown = language ?: launcher.language
    val supertonicOn = SupertonicModel.files.changes.let { SupertonicModel.files.used(context) }
    val bySupertonic = supertonicOn && speaker.supertonic(shown)
    val engineLanguages by produceState(emptyList<String>(), ready, returns, supertonicOn) { value = speaker.languages() }
    val languages =
        remember(engineLanguages) {
            (engineLanguages + AppLanguage.supported.map { Locale.forLanguageTag(it).language })
                .distinct()
                .sortedBy { AppLanguage.name(it).lowercase(launcher) }
        }
    val voices by key(shown) { produceState(emptyList<android.speech.tts.Voice>(), ready, returns) { value = speaker.voices(shown) } }
    val locale = speaker.locale
    val reads by key(locale) { produceState(true, ready, returns, supertonicOn) { value = speaker.reads(locale) } }

    fun sample() {
        val locale = speaker.locale
        val text = AppLanguage.stringIn(context, locale, R.string.voice_sample) ?: AppLanguage.name(locale.toLanguageTag())
        speaker.stop()
        speaker.speak(text)
    }

    fun use(
        language: String? = session.language,
        voice: String? = session.voice,
        rate: Float = session.rate,
    ) {
        session.useVoice(language, voice, rate)
        sample()
    }

    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.voice_voice), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title))

        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var pickLanguage by remember { mutableStateOf(false) }
            Setting(stringResource(R.string.voice_language)) {
                Box {
                    Pick(if (language == null) stringResource(R.string.voice_language_launcher, AppLanguage.name(launcher.language)) else AppLanguage.name(language)) { pickLanguage = true }
                    if (pickLanguage) {
                        ChoicePopup(
                            options = listOf<String?>(null) + languages,
                            selected = language,
                            position = BelowAnchorStart,
                            onDismiss = { pickLanguage = false },
                            onPick = { use(language = it, voice = null) },
                            label = { it?.let(AppLanguage::name) ?: resources.getString(R.string.voice_language_launcher, AppLanguage.name(launcher.language)) },
                        )
                    }
                }
            }

            Recognition(speaker.locale)

            Setting(stringResource(R.string.voice_send_after)) {
                Row {
                    for (ms in VoiceSession.SEND_AFTER) {
                        val label = if (ms == 0L) stringResource(R.string.voice_send_after_off) else stringResource(R.string.voice_seconds, (ms / 1000).toInt())
                        Chip(label, if (ms == session.sendAfter) Palette.accent else Palette.muted) { session.useSendAfter(ms) }
                    }
                }
            }

            Setting(stringResource(R.string.voice_home_bubble)) {
                Row {
                    Chip(stringResource(R.string.style_on), if (session.homeBubble) Palette.accent else Palette.muted) { session.showHomeBubble(true) }
                    Chip(stringResource(R.string.style_off), if (session.homeBubble) Palette.muted else Palette.accent) { session.showHomeBubble(false) }
                }
            }

            Setting(stringResource(R.string.voice_assistant)) { AssistantRow() }

            if (ScreenAgent.declared(context)) {
                Setting(stringResource(R.string.voice_screen)) {
                    ScreenAccessRow(stringResource(R.string.voice_screen_on), stringResource(R.string.voice_screen_off), stringResource(R.string.voice_screen_why))
                }
            }

            Reading(shown)

            if (bySupertonic) {
                SupertonicVoice(session.voice) { use(voice = it) }
            } else if (voices.isNotEmpty()) {
                var pickVoice by remember { mutableStateOf(false) }
                // The engine's names (de-de-x-deb-local) say nothing to most. A voice and its online twin
                // (de-de-x-deb-network) share the number.
                val labels =
                    remember(voices) {
                        val numbers = HashMap<String, Int>()
                        val count = HashMap<String, Int>()
                        voices.associate { v ->
                            val region = v.locale.getDisplayCountry(launcher).ifEmpty { AppLanguage.name(v.locale.language) }
                            val twin = region + "|" + v.name.substringAfter("-x-", v.name).substringBeforeLast('-')
                            val n = numbers.getOrPut(twin) { (count[region] ?: 0).plus(1).also { count[region] = it } }
                            v.name to (if (v.isNetworkConnectionRequired) "$region $n · ${resources.getString(R.string.voice_online)}" else "$region $n")
                        }
                    }
                val current = voices.firstOrNull { it.name == session.voice }
                // A stand-in like Google's "de-DE-language" is left out of the engine's list.
                val chosen by produceState<String?>(null, voices, current, session.language) {
                    value = if (current != null) null else speaker.current()?.let { v -> labels[v.name] ?: v.locale.getDisplayCountry(launcher).ifEmpty { null } }
                }
                val default = chosen?.let { stringResource(R.string.voice_default_named, it) } ?: stringResource(R.string.voice_default)
                Setting(stringResource(R.string.voice_voice)) {
                    Box {
                        Pick(current?.let { labels[it.name] } ?: default) { pickVoice = true }
                        if (pickVoice) {
                            ChoicePopup(
                                options = listOf<android.speech.tts.Voice?>(null) + voices,
                                selected = current,
                                position = BelowAnchorStart,
                                onDismiss = { pickVoice = false },
                                onPick = { use(voice = it?.name) },
                                label = { v -> v?.let { labels[it.name] } ?: default },
                                sublabel = { v -> v?.name.orEmpty() },
                            )
                        }
                    }
                }
            }

            Setting(stringResource(R.string.voice_speed)) {
                Row {
                    for (r in RATES) {
                        Chip("${r.toString().removeSuffix(".0")}×", if (r == session.rate) Palette.accent else Palette.muted) { use(rate = r) }
                    }
                }
            }

            if (!reads) {
                BasicText(stringResource(R.string.voice_no_voice, AppLanguage.name(speaker.locale.language)), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
            }
            BracketAction(stringResource(R.string.voice_tts_settings), Palette.accent) {
                val settings = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(settings) }.onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}

@Composable
private fun AssistantRow() {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(AssistActivity.chosen(context)) }
    LifecycleResumeEffect(Unit) {
        chosen = AssistActivity.chosen(context)
        onPauseOrDispose {}
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BracketAction(stringResource(if (chosen) R.string.gestures_lock_settings else R.string.gestures_lock_allow), if (chosen) Palette.muted else Palette.accent) { AssistActivity.choose(context) }
        if (chosen) Note(stringResource(R.string.voice_assistant_on), Palette.green) else Note(stringResource(R.string.voice_assistant_off, stringResource(R.string.app_name)), Palette.muted)
        if (context.declares(Manifest.permission.READ_SMS)) Note(stringResource(R.string.voice_assistant_texts), Palette.named("yellow") ?: Palette.accent)
    }
}

@Composable
private fun Recognition(locale: Locale) {
    val context = LocalContext.current
    val tiny = TinyAsrModel.of(locale)
    val parakeetKnows = ParakeetModel.speaks(locale)
    OnDevice(
        name = stringResource(R.string.voice_recognition),
        phone = stringResource(R.string.voice_recognition_phone),
        models =
            listOfNotNull(
                tiny?.let {
                    val size = it.files.size(context, it.files.size)
                    OwnModel(it.files, stringResource(it.title), stringResource(R.string.voice_tinyasr_about, size), stringResource(R.string.voice_tinyasr_delete, size)) { OwnSpeech.pick(context, it) }
                },
                ParakeetModel.let {
                    val size = it.files.size(context, it.files.size)
                    OwnModel(
                        it.files,
                        stringResource(it.title),
                        stringResource(R.string.voice_parakeet_about, size),
                        stringResource(R.string.voice_parakeet_delete, size),
                        unknownLanguage = if (parakeetKnows) null else stringResource(R.string.voice_parakeet_language, AppLanguage.name(locale.language)),
                    ) { OwnSpeech.pick(context, it) }
                },
            ),
        otherLanguages =
            TinyAsrModel.all.filter { it != tiny }.map {
                val language = Locale.forLanguageTag(it.language).let { l -> l.getDisplayName(l) }
                val size = it.files.size(context, it.files.size)
                OwnModel(it.files, stringResource(it.title), "", stringResource(R.string.voice_tinyasr_delete, "$language, $size")) {}
            },
        onPhone = { OwnSpeech.pick(context, null) },
    )
}

@Composable
private fun Reading(language: String) {
    val context = LocalContext.current
    val model = SupertonicModel
    val size = model.files.size(context, model.files.size)
    OnDevice(
        name = stringResource(R.string.voice_reading),
        phone = stringResource(R.string.voice_reading_phone),
        models =
            listOf(
                OwnModel(
                    model.files,
                    stringResource(R.string.voice_reading_supertonic),
                    stringResource(R.string.voice_supertonic_about, size),
                    stringResource(R.string.voice_supertonic_delete, size),
                    unknownLanguage = if (!model.speaks(AppLanguage.short(language))) stringResource(R.string.voice_supertonic_language, AppLanguage.name(language)) else null,
                ) { model.files.setOn(context, true) },
            ),
        onPhone = { model.files.setOn(context, false) },
    )
}

private class OwnModel(
    val files: ModelFiles,
    val name: String,
    val about: String,
    val delete: String,
    val unknownLanguage: String? = null,
    val onPick: () -> Unit,
)

@Composable
private fun OnDevice(
    name: String,
    phone: String,
    models: List<OwnModel>,
    otherLanguages: List<OwnModel> = emptyList(),
    onPhone: () -> Unit,
) {
    val context = LocalContext.current
    val (downloaded, missing) = models.partition { m -> remember(m.files, m.files.changes) { m.files.downloaded(context) } }
    val offered = missing.filter { it.unknownLanguage == null || models.size == 1 }
    val choices = downloaded.filter { it.unknownLanguage == null }
    val kept = otherLanguages.filter { m -> remember(m.files, m.files.changes) { m.files.downloaded(context) } }
    val current = choices.firstOrNull { it.files.on(context) }
    Setting(name) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (choices.isEmpty()) {
                BasicText(phone, Modifier.padding(vertical = 6.dp), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
            } else {
                var picking by remember { mutableStateOf(false) }
                Box {
                    Pick(current?.name ?: phone) { picking = true }
                    if (picking) {
                        ChoicePopup(
                            options = choices + null,
                            selected = current,
                            position = BelowAnchorStart,
                            onDismiss = { picking = false },
                            onPick = { it?.onPick?.invoke() ?: onPhone() },
                            label = { it?.name ?: phone },
                        )
                    }
                }
            }
            for (model in downloaded) if (model.files.on(context)) model.unknownLanguage?.let { Note(it, Palette.muted) }
            for (model in downloaded + kept) BracketAction(model.delete, Palette.muted) { model.files.delete(context) }
            for (model in offered) key(model.files) { Download(model) }
            if (offered.any { !it.files.downloading }) {
                val metered = remember { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true }
                if (metered) Note(stringResource(R.string.voice_parakeet_mobile_data), Palette.named("yellow") ?: Palette.accent)
            }
        }
    }
}

@Composable
private fun Download(model: OwnModel) {
    val context = LocalContext.current
    val files = model.files
    Note(model.about, Palette.muted)
    if (files.downloading) {
        val fraction = (files.done.toFloat() / files.size).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(4.dp).clip(LauncherStyle.shape(2.dp)).background(Palette.muted.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Palette.accent))
        }
        Note(
            if (files.checking) stringResource(R.string.voice_parakeet_checking) else stringResource(R.string.voice_parakeet_progress, files.size(context, files.done), files.size(context, files.size)),
            Palette.muted,
        )
        BracketAction(stringResource(R.string.voice_parakeet_cancel), Palette.muted) { files.cancel() }
    } else {
        files.error?.let { Note(stringResource(R.string.voice_parakeet_failed, it), Palette.red) }
        BracketAction(stringResource(R.string.voice_parakeet_download), Palette.accent) { files.download(context) }
    }
}

@Composable
private fun SupertonicVoice(
    picked: String?,
    onPick: (String?) -> Unit,
) {
    val resources = LocalResources.current
    fun label(sid: Int) =
        if (sid < SupertonicModel.FEMALE) {
            resources.getString(R.string.voice_female, sid + 1)
        } else {
            resources.getString(R.string.voice_male, sid - SupertonicModel.FEMALE + 1)
        }
    val current = SupertonicModel.sid(picked)
    val default = stringResource(R.string.voice_default_named, label(0))
    var picking by remember { mutableStateOf(false) }
    Setting(stringResource(R.string.voice_voice)) {
        Box {
            Pick(current?.let(::label) ?: default) { picking = true }
            if (picking) {
                ChoicePopup(
                    options = listOf<Int?>(null) + (0 until SupertonicModel.VOICES),
                    selected = current,
                    position = BelowAnchorStart,
                    onDismiss = { picking = false },
                    onPick = { onPick(it?.let(SupertonicModel::voiceName)) },
                    label = { it?.let(::label) ?: default },
                )
            }
        }
    }
}

@Composable
private fun Note(
    text: String,
    color: Color,
) = BasicText(text, style = Mono.copy(color = color, fontSize = TextSize.Small))

/** 1 is the engine's normal speed. */
private val RATES = listOf(0.8f, 1f, 1.25f, 1.5f)

@Composable
private fun Setting(
    name: String,
    value: @Composable () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    value()
}

@Composable
private fun Pick(
    text: String,
    onClick: () -> Unit,
) = BasicText(
    "$text ▾",
    Modifier.clip(LauncherStyle.shape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item),
)
