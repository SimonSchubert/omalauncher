package dev.omalauncher.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import dev.omalauncher.BuildConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

/** A downloaded [SpeechModel] through sherpa-onnx, with Silero VAD finding where each phrase ends. */
internal class OwnRecognizer(
    private val context: Context,
    private val model: SpeechModel,
    private val hold: Boolean,
    private val events: Events,
) {
    @MainThread
    interface Events {
        fun ready()

        fun partial(text: String)

        fun phrase(text: String)

        fun level(level: Float)

        fun ended(error: String?)
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile private var stopping = false

    @Volatile private var cancelled = false

    private val thread = Thread(::run, "own-recognizer")

    private var loadStarted = false

    fun start() = thread.start()

    fun stop() {
        stopping = true
    }

    fun cancel() {
        cancelled = true
        stopping = true
    }

    @Volatile private var erased = 0

    fun erase() {
        erased++
    }

    private fun post(call: Events.() -> Unit) = main.post { if (!cancelled) events.call() }

    private fun postText(
        at: Int,
        call: Events.() -> Unit,
    ) = main.post { if (!cancelled && at == erased) events.call() }

    private fun run() {
        var error: String? = null
        val loading = FutureTask { acquire(context, model) }
        try {
            listen(loading)
        } catch (e: Throwable) {
            Log.w(TAG, "listening failed", e)
            error = (e as? ExecutionException)?.cause?.message ?: e.message ?: e.toString()
        } finally {
            // [acquire] counts this as a user even when loading failed: once it's done, [release] evens that out.
            if (loadStarted) {
                runCatching { loading.get() }
                release(model)
            }
        }
        post { ended(error) }
    }

    private fun listen(loading: FutureTask<OfflineRecognizer>) {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { "no microphone permission" }
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT), RATE * 4 * BUFFER_S)
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, size)
        check(record.state == AudioRecord.STATE_INITIALIZED) { "the microphone can't be opened" }
        val vad = Vad(null, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = model.vad(context).path, threshold = 0.5f, minSilenceDuration = PAUSE_S, minSpeechDuration = 0.15f, windowSize = WINDOW, maxSpeechDuration = 20f), sampleRate = RATE, numThreads = 1))
        try {
            val began = SystemClock.elapsedRealtime()
            record.startRecording()
            loadStarted = true
            Thread(loading, "own-recognizer-load").start()
            Log.i(TAG, "listening${if (hold) ", held" else ""}")
            val chunk = FloatArray(WINDOW)
            // Silero VAD's own cut begins too late for a soft first word.
            var phrase = FloatArray(RATE * 30)
            var length = 0
            var speaking = false
            var lastPartial = 0L
            var partialEvery = PARTIAL_MS
            // The current phrase's latest partial text: Parakeet sometimes hears nothing in a whole phrase it heard
            // words in while it was said (quiet speech), and those words beat none.
            var lastText = ""
            var heard = false
            var loudest = 0f
            val waiting = ArrayList<FloatArray>()
            var recognizer: OfflineRecognizer? = null
            var at = erased
            while (!stopping) {
                if (at != erased) {
                    at = erased
                    vad.reset()
                    waiting.clear()
                    length = 0
                    speaking = false
                    lastText = ""
                    partialEvery = PARTIAL_MS
                }
                val n = record.read(chunk, 0, WINDOW, AudioRecord.READ_BLOCKING)
                if (n <= 0) error("the microphone stopped ($n)")
                val level = loudness(chunk, n)
                loudest = maxOf(loudest, level)
                post { level(level) }
                val samples = if (n == WINDOW) chunk else chunk.copyOf(n)
                vad.acceptWaveform(samples)
                if (length + n > phrase.size) phrase = phrase.copyOf(phrase.size * 2)
                System.arraycopy(samples, 0, phrase, length, n)
                length += n
                if (recognizer == null && loading.isDone) {
                    recognizer = loading.get()
                    post { ready() }
                    Log.i(TAG, "model ready ${SystemClock.elapsedRealtime() - began}ms after the tap, ${waiting.size} phrases waiting")
                    for (w in waiting) decode(recognizer, w).first.let { postText(at) { phrase(it) } }
                    waiting.clear()
                }
                val now = SystemClock.elapsedRealtime()
                if (vad.isSpeechDetected()) {
                    if (!speaking) lastPartial = 0
                    speaking = true
                    heard = true
                } else if (!speaking && length > KEEP) {
                    System.arraycopy(phrase, length - KEEP, phrase, 0, KEEP)
                    length = KEEP
                }
                if (recognizer != null && speaking && now - lastPartial >= partialEvery) {
                    val (text, ms) = decode(recognizer, phrase.copyOf(length))
                    partialEvery = maxOf(PARTIAL_MS, ms * 3 / 2)
                    lastPartial = SystemClock.elapsedRealtime()
                    if (text.isNotBlank()) {
                        lastText = text
                        postText(at) { partial(text) }
                    }
                }
                if (!vad.empty()) {
                    while (!vad.empty()) vad.pop()
                    val whole = phrase.copyOf(length)
                    if (recognizer != null) decode(recognizer, whole).first.ifBlank { lastText }.let { postText(at) { phrase(it) } } else waiting += whole
                    lastText = ""
                    length = 0
                    speaking = false
                    partialEvery = PARTIAL_MS
                    if (!hold) stopping = true
                }
                if (!hold && !heard && now - began > SILENCE_MS) stopping = true
            }
            Log.i(TAG, "stopped after ${SystemClock.elapsedRealtime() - began}ms, loudest %.2f".format(loudest))
            if (cancelled) return
            record.stop()
            vad.flush()
            val last = if (speaking || !vad.empty()) phrase.copyOf(length) else null
            if (waiting.isEmpty() && last == null) return
            val r = recognizer ?: loading.get()
            for (w in waiting) decode(r, w).first.let { postText(at) { phrase(it) } }
            if (last != null) decode(r, last).first.ifBlank { lastText }.let { postText(at) { phrase(it) } }
        } finally {
            record.release()
            vad.release()
        }
    }

    private fun decode(
        recognizer: OfflineRecognizer,
        samples: FloatArray,
    ): Pair<String, Long> {
        val t = SystemClock.elapsedRealtime()
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, RATE)
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim()
            val ms = SystemClock.elapsedRealtime() - t
            val audio = samples.size * 1000L / RATE
            // What was said stays out of release logs; debug builds show it to diagnose recognition.
            val said = if (BuildConfig.DEBUG) ": $text" else ", ${text.length} chars"
            Log.i(TAG, "decoded %dms of audio in %dms (RTF %.3f)%s".format(audio, ms, ms.toFloat() / audio.coerceAtLeast(1), said))
            return text to ms
        } finally {
            stream.release()
        }
    }

    private fun loudness(
        chunk: FloatArray,
        n: Int,
    ): Float {
        var sum = 0.0
        for (i in 0 until n) sum += chunk[i] * chunk[i]
        val db = 20 * log10(sqrt(sum / n).coerceAtLeast(1e-6))
        // -60 dB (quiet room) to -15 dB (speaking close).
        return ((db + 60) / 45).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        private const val TAG = "own-recognizer"
        private const val RATE = 16000

        /** Silero's window at 16 kHz. */
        private const val WINDOW = 512

        private const val PAUSE_S = 0.6f

        private const val PARTIAL_MS = 200L

        private const val SILENCE_MS = 8000L

        private const val BUFFER_S = 10

        private const val KEEP = RATE / 2


        /** Parakeet takes 650 MB of memory. */
        private const val UNLOAD_MS = 2 * 60 * 1000L

        private class Loaded(
            val model: SpeechModel,
        ) {
            var recognizer: OfflineRecognizer? = null
            var users = 0
            val unload = Runnable { unload(this) }
        }

        private val lock = Any()
        private val loaded = HashMap<SpeechModel, Loaded>()
        private val unloader = Handler(Looper.getMainLooper())

        private fun unload(entry: Loaded) {
            synchronized(lock) {
                if (entry.users > 0) return
                entry.recognizer?.release()
                entry.recognizer = null
                loaded.remove(entry.model)
            }
            Log.i(TAG, "model unloaded")
        }

        private fun acquire(
            context: Context,
            model: SpeechModel,
        ): OfflineRecognizer =
            synchronized(lock) {
                val entry = loaded.getOrPut(model) { Loaded(model) }
                entry.users++
                unloader.removeCallbacks(entry.unload)
                entry.recognizer ?: run {
                    val t = SystemClock.elapsedRealtime()
                    OfflineRecognizer(null, model.config(context)).also {
                        entry.recognizer = it
                        Log.i(TAG, "model loaded in ${SystemClock.elapsedRealtime() - t}ms")
                    }
                }
            }

        private fun release(model: SpeechModel) =
            synchronized(lock) {
                val entry = loaded.getValue(model)
                entry.users--
                if (entry.users == 0) unloader.postDelayed(entry.unload, UNLOAD_MS)
            }

        /** One thread for [keep] and [letGo], so a let go never comes before its keep. */
        private val keeper = Executors.newSingleThreadExecutor()
        private var kept: SpeechModel? = null

        fun keep(
            context: Context,
            locale: Locale,
        ) {
            val model = OwnSpeech.used(context, locale) ?: return
            val app = context.applicationContext
            keeper.execute {
                if (kept != null) return@execute
                kept = model
                runCatching { acquire(app, model) }.onFailure { Log.w(TAG, "loading failed", it) }
            }
        }

        fun letGo() =
            keeper.execute {
                kept?.let(::release)
                kept = null
            }
    }
}
