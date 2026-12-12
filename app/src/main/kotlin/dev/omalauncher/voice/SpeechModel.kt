package dev.omalauncher.voice

import android.content.Context
import java.util.Locale

internal interface SpeechModel {
    val files: ModelFiles

    val model: String
    val encoder: String
    val decoder: String
    val joiner: String

    fun speaks(locale: Locale): Boolean

    fun dir(context: Context) = files.dir(context)

    fun used(
        context: Context,
        locale: Locale,
    ) = speaks(locale) && files.used(context)

    companion object {
        const val VAD = "silero_vad.onnx"

        val vad = ModelFiles.Part(VAD, "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6")

        fun listening(
            context: Context,
            locale: Locale,
        ): SpeechModel? = listOf(GigaAmModel, ParakeetModel).firstOrNull { it.used(context, locale) }
    }
}
