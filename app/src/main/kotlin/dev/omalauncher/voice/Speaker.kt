package dev.omalauncher.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.system.AppLanguage
import java.util.Locale

/** Android's text-to-speech engine's default language follows the phone's, not the launcher's. */
@MainThread
class Speaker(
    private val context: Context,
) {
    private var tts: TextToSpeech? = null

    var ready by mutableStateOf(false)
        private set

    private var language: String? = null

    private var voice: String? = null
    private var rate = 1f

    /** Engines that don't report each word leave it be. */
    var words by mutableIntStateOf(0)
        private set

    var speaking by mutableStateOf(false)
        private set

    var problem by mutableStateOf<String?>(null)
        private set

    private val supertonic =
        SherpaVoice(
            context,
            chunk = { main.post { if (speaking) words++ } },
            done = { main.post(::finished) },
            failed = { main.post { problem = CANT_READ } },
        )

    private fun supertonicLanguage(locale: Locale = this.locale) = AppLanguage.short(locale.language).takeIf { SupertonicModel.used(context, it) }

    fun supertonic(language: String) = SupertonicModel.used(context, AppLanguage.short(language))

    fun warmUp() {
        if (supertonicLanguage() != null) supertonic.warmUp()
        followPick()
        start()
    }

    private var startedWith: String? = null

    private var starts = 0

    private fun picked() = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH) }.getOrNull()

    /** An Android TextToSpeech stays with the engine it bound, even after another one is picked in the phone's settings. */
    private fun followPick() {
        val engine = tts ?: return
        if (speaking || picked() == startedWith) return
        Log.i(TAG, "text-to-speech engine changed to ${picked()}")
        engine.shutdown()
        tts = null
        ready = false
        applied = null
        problem = null
    }

    private val waiting = ArrayDeque<String>()
    private var next = 0

    private var queued = 0
    private val main = Handler(Looper.getMainLooper())

    fun speak(text: String) {
        if (text.isBlank()) return
        followPick()
        speaking = true
        supertonicLanguage()?.let {
            problem = null
            queued++
            supertonic.say(text, SupertonicModel.code(it), rate, SupertonicModel.sid(voice) ?: 0)
            return
        }
        if (!ready) {
            waiting += text
            start()
            return
        }
        say(text)
    }

    fun stop() {
        waiting.clear()
        queued = 0
        speaking = false
        tts?.stop()
        supertonic.stop()
    }

    private fun start() {
        if (tts != null) return
        startedWith = picked()
        val started = ++starts
        // With no engine at all, Android reports the failure from inside the constructor, before it returns.
        var failed = false
        val engine =
            TextToSpeech(context.applicationContext) { status ->
                if (started != starts) return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    Log.w(TAG, "text-to-speech failed to start: $status")
                    failed = true
                    tts = null
                    waiting.clear()
                    if (supertonicLanguage() == null) {
                        problem = NO_ENGINE
                        speaking = false
                    }
                    return@TextToSpeech
                }
                tts?.setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                tts?.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}

                        override fun onRangeStart(
                            id: String?,
                            start: Int,
                            end: Int,
                            frame: Int,
                        ) = main.post { if (speaking) words++ }.let {}

                        override fun onDone(id: String?) =
                            main.post {
                                problem = null
                                finished()
                            }.let {}

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) =
                            main.post {
                                problem = CANT_READ
                                finished()
                            }.let {}

                        override fun onStop(
                            id: String?,
                            interrupted: Boolean,
                        ) = main.post(::finished).let {}
                    },
                )
                ready = true
                applied = null
                problem = null
                while (waiting.isNotEmpty()) say(waiting.removeFirst())
            }
        if (failed) engine.shutdown() else tts = engine
    }

    private fun finished() {
        queued = (queued - 1).coerceAtLeast(0)
        if (queued == 0 && waiting.isEmpty()) speaking = false
    }

    fun use(
        language: String?,
        voice: String?,
        rate: Float,
    ) {
        this.language = language
        this.voice = voice
        this.rate = rate
    }

    val locale: Locale get() = language?.let(Locale::forLanguageTag)?.let { Locale(AppLanguage.short(it.language), it.country) } ?: Locale.getDefault()

    fun languages(): List<String> {
        val engine = runCatching { tts?.availableLanguages?.map { AppLanguage.short(it.language) } }.getOrNull().orEmpty()
        // As Android names them ("in" for Indonesian, not Supertonic's "id"), or the list shows one twice.
        val own = if (SupertonicModel.files.used(context)) SupertonicModel.LANGUAGES.map { Locale(it).language } else emptyList()
        return (engine + own).distinct()
    }

    /** Google's "en-US-language" voices stand for the engine's default for the language. */
    fun voices(language: String): List<Voice> =
        runCatching { tts?.voices?.filter { AppLanguage.short(it.locale.language) == AppLanguage.short(language) && !it.name.endsWith("-language") } }
            .getOrNull()
            .orEmpty()
            .sortedWith(compareBy({ TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features }, { it.isNetworkConnectionRequired }, { it.locale.toLanguageTag() }, { it.name }))

    fun current(): Voice? =
        tts?.takeIf { ready }?.let { engine ->
            runCatching {
                apply()
                engine.voice
            }.getOrNull()
        }

    fun reads(locale: Locale) = supertonicLanguage(locale) != null || tts?.takeIf { ready }?.let { runCatching { it.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(true) } ?: true

    private var applied: Triple<Locale, String?, Float>? = null

    private fun apply() {
        val engine = tts ?: return
        val want = Triple(locale, voice, rate)
        if (want == applied) return
        applied = want
        engine.setSpeechRate(rate)
        val picked = voice?.let { name -> runCatching { engine.voices?.firstOrNull { it.name == name && it.locale.language == locale.language } }.getOrNull() }
        if (picked != null) {
            engine.voice = picked
        } else if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            Log.w(TAG, "no voice for $locale")
        }
    }

    private fun say(text: String) {
        apply()
        queued++
        // Refused (the engine went away): no progress callback comes for it, so it's done now.
        if (tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "s${next++}") != TextToSpeech.SUCCESS) {
            problem = CANT_READ
            finished()
        }
    }

    private companion object {
        const val TAG = "speaker"
        const val NO_ENGINE = "no text-to-speech on this phone: replies aren't read aloud"
        const val CANT_READ = "text-to-speech couldn't read the reply; is a voice for its language installed?"
    }
}
