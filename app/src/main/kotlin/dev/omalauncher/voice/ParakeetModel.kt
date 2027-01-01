package dev.omalauncher.voice

import android.content.Context
import dev.omalauncher.R
import dev.omalauncher.voice.ModelFiles.Part
import java.io.File
import java.util.Locale

internal object ParakeetModel : SpeechModel {
    private const val HF = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8"
    const val MODEL = "parakeet-tdt-0.6b-v3-int8"

    private val PARTS =
        listOf(
            Part("$MODEL/encoder.int8.onnx", "$HF/encoder.int8.onnx", 652_282_294, "1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479"),
            Part("$MODEL/decoder.int8.onnx", "$HF/decoder.int8.onnx", 11_845_274, "0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5"),
            Part("$MODEL/joiner.int8.onnx", "$HF/joiner.int8.onnx", 6_355_277, "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98"),
            Part("$MODEL/tokens.txt", "$HF/tokens.txt", 93_939, "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
            SpeechModel.VAD,
        )

    val switch = ModelSwitch("parakeet")

    override val files = ModelFiles("parakeet", "speech", PARTS, switch) { OwnSpeech.pick(it, this) }

    override val title = R.string.voice_recognition_parakeet

    /** Parakeet TDT 0.6B v3's languages; it tells them apart itself. */
    private val LANGUAGES = setOf("bg", "hr", "cs", "da", "nl", "en", "et", "fi", "fr", "de", "el", "hu", "it", "lv", "lt", "mt", "pl", "pt", "ro", "sk", "sl", "es", "sv", "ru", "uk")

    fun speaks(locale: Locale) = locale.language in LANGUAGES

    override fun config(context: Context) = transducer(File(files.dir(context), MODEL), decoder = "decoder.int8.onnx", modelType = "nemo_transducer")
}
