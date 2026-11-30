package dev.omalauncher.voice

import android.content.Context
import java.util.Locale

/**
 * A NeMo transducer that [Parakeet]'s listening runs through sherpa-onnx ([ParakeetModel], [GigaAmModel]): its files
 * on the phone, which it reads from the model's metadata (features included), and the languages it knows. Each keeps
 * its own copy of Silero's VAD next to it, as [ModelFiles.delete] takes a model's whole folder.
 */
internal interface SpeechModel {
    val files: ModelFiles

    /** Its folder in [dir], with [encoder], [decoder], [joiner] and tokens.txt. */
    val model: String
    val encoder: String
    val decoder: String
    val joiner: String

    fun speaks(locale: Locale): Boolean

    fun dir(context: Context) = files.dir(context)

    /** Whether it's the one that listens in [locale]: downloaded, picked, and a language it knows. */
    fun used(
        context: Context,
        locale: Locale,
    ) = speaks(locale) && files.used(context)

    companion object {
        const val VAD = "silero_vad.onnx"

        /** Silero's VAD, as sherpa-onnx publishes it; every model downloads it into its own folder. */
        val vad = ModelFiles.Part(VAD, "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6")

        /**
         * The model that listens in [locale]: one that knows only that language before Parakeet, which knows 25, so
         * GigaAM takes Russian once it's downloaded. Null when the phone's recognizer listens.
         */
        fun listening(
            context: Context,
            locale: Locale,
        ): SpeechModel? = listOf(GigaAmModel, ParakeetModel).firstOrNull { it.used(context, locale) }
    }
}
