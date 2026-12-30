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
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.R
import dev.omalauncher.system.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Android's text-to-speech engine's default language follows the phone's, not the launcher's. */
@MainThread
class Speaker(
    private val context: Context,
) {
    private val engineThread = Dispatchers.IO.limitedParallelism(1)
    private val engineCalls = CoroutineScope(SupervisorJob() + engineThread)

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

    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    private val supertonic =
        SherpaVoice(
            context,
            chunk = { main.post { if (speaking) words++ } },
            done = { main.post(::finished) },
            failed = { main.post { problem = R.string.voice_cant_read_aloud } },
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
        engineCalls.launch { calling { engine.shutdown() } }
        tts = null
        ready = false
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
        tts?.let { engine -> engineCalls.launch { calling { engine.stop() } } }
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
                        problem = R.string.voice_no_tts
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
                                problem = R.string.voice_cant_read_aloud
                                finished()
                            }.let {}

                        override fun onStop(
                            id: String?,
                            interrupted: Boolean,
                        ) = main.post(::finished).let {}
                    },
                )
                ready = true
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

    suspend fun languages(): List<String> =
        ask { engine ->
            val spoken = runCatching { engine?.availableLanguages?.map { AppLanguage.short(it.language) } }.getOrNull().orEmpty()
            // As Android names them ("in" for Indonesian, not Supertonic's "id"), or the list shows one twice.
            val own = if (SupertonicModel.files.used(context)) SupertonicModel.LANGUAGES.map { Locale(it).language } else emptyList()
            (spoken + own).distinct()
        }

    /** Google's "en-US-language" voices stand for the engine's default for the language. */
    suspend fun voices(language: String): List<Voice> =
        ask { engine ->
            runCatching { engine?.voices?.filter { AppLanguage.short(it.locale.language) == AppLanguage.short(language) && !it.name.endsWith("-language") } }
                .getOrNull()
                .orEmpty()
                .sortedWith(compareBy({ TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features }, { it.isNetworkConnectionRequired }, { it.locale.toLanguageTag() }, { it.name }))
        }

    suspend fun current(): Voice? {
        val want = wanted()
        return ask { engine ->
            runCatching {
                engine?.let { apply(it, want) }
                engine?.voice
            }.getOrNull()
        }
    }

    suspend fun reads(locale: Locale): Boolean =
        ask { engine ->
            supertonicLanguage(locale) != null || engine == null || runCatching { engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(true)
        }

    private suspend fun <T> ask(question: (TextToSpeech?) -> T): T {
        val engine = tts?.takeIf { ready }
        return withContext(engineThread) { question(engine) }
    }

    private fun wanted() = Triple(locale, voice, rate)

    private var applied: Pair<TextToSpeech, Triple<Locale, String?, Float>>? = null

    @WorkerThread
    private fun apply(
        engine: TextToSpeech,
        want: Triple<Locale, String?, Float>,
    ) {
        if (engine to want == applied) return
        applied = engine to want
        val (locale, voice, rate) = want
        engine.setSpeechRate(rate)
        val picked = voice?.let { name -> runCatching { engine.voices?.firstOrNull { it.name == name && it.locale.language == locale.language } }.getOrNull() }
        if (picked != null) {
            engine.voice = picked
        } else if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            Log.w(TAG, "no voice for $locale")
        }
    }

    @WorkerThread
    private fun <T> calling(engine: () -> T): T? =
        try {
            engine()
        } catch (e: RuntimeException) {
            Log.w(TAG, "the text-to-speech engine failed", e)
            null
        }

    private fun say(text: String) {
        val engine = tts
        val want = wanted()
        val id = "s${next++}"
        queued++
        engineCalls.launch {
            // Refused (the engine went away): no progress callback comes for it, so it's done now.
            val spoken =
                engine?.let {
                    calling {
                        apply(it, want)
                        it.speak(text, TextToSpeech.QUEUE_ADD, null, id)
                    }
                }
            if (spoken != TextToSpeech.SUCCESS) {
                main.post {
                    problem = R.string.voice_cant_read_aloud
                    finished()
                }
            }
        }
    }

    private companion object {
        const val TAG = "speaker"
    }
}
