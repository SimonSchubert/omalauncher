package dev.omalauncher.voice

import dev.omalauncher.voice.ModelFiles.Part
import java.util.Locale

/**
 * Sber's GigaAM v2 (MIT), its RNN-T as sherpa-onnx converted it: Russian alone, at a third of Parakeet's size. Its
 * text comes in lower case, without punctuation. Downloaded when asked for in the voice settings, from Hugging Face
 * (the model) and sherpa-onnx's releases (the VAD).
 */
internal object GigaAmModel : SpeechModel {
    private const val HF = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-transducer-giga-am-v2-russian-2025-04-19/resolve/main"
    private const val MODEL = "giga-am-v2-russian"

    override val model = MODEL
    override val encoder = "encoder.int8.onnx"
    override val decoder = "decoder.onnx"
    override val joiner = "joiner.onnx"

    private val PARTS =
        listOf(
            Part("$MODEL/encoder.int8.onnx", "$HF/encoder.int8.onnx", 236_314_144, "b51efc61e3c0037ad1cb804079975468de3d175324fe8323aef5be4f5c6a38a1"),
            Part("$MODEL/decoder.onnx", "$HF/decoder.onnx", 3_331_651, "208e24cc150fb0ebca3fab169502796daa12e0255dcf7b4acf65015c436e9f76"),
            Part("$MODEL/joiner.onnx", "$HF/joiner.onnx", 1_440_448, "4b02eced18e033fc5173e6c47b6ab166b5efea8d35c3f33a6755ff0d622fb5b0"),
            Part("$MODEL/tokens.txt", "$HF/tokens.txt", 196, "17cc514451bcceac9c280068c71502f8448f99e9fb1456b8d0761651fd0392f2"),
            SpeechModel.vad,
        )

    override val files = ModelFiles("gigaam", "gigaam", PARTS, pref = "gigaam")

    override fun speaks(locale: Locale) = locale.language == "ru"
}
