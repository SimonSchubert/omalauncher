package dev.omalauncher.voice

import dev.omalauncher.voice.ModelFiles.Part
import java.util.Locale

/** sherpa-onnx's conversion of Sber's GigaAM v4 RNN-T e2e head (MIT) writes Russian and English with capitals and punctuation. */
internal object GigaAmModel : SpeechModel {
    private const val HF = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-transducer-punct-giga-am-v4-ru-en-2026-11-28/resolve/963201ca6ea635f0c37efa8b1d1ab62f9b47cdb1"
    private const val MODEL = "giga-am-v4-ru-en"

    override val model = MODEL
    override val encoder = "encoder.int8.onnx"
    override val decoder = "decoder.onnx"
    override val joiner = "joiner.onnx"

    private val PARTS =
        listOf(
            Part("$MODEL/encoder.int8.onnx", "$HF/encoder.int8.onnx", 240_077_125, "fb46dc31e87e4984dae9a2505dceb2cb9bf7b45dc12992dd09425dc0a773ce9d"),
            Part("$MODEL/decoder.onnx", "$HF/decoder.onnx", 4_600_143, "af4b2b18119edd8886f7f1707e425fdf6d33b04fecee10694946c097b75073d2"),
            Part("$MODEL/joiner.onnx", "$HF/joiner.onnx", 2_712_927, "5dd00da87105cefba92ee239a04d6e1fdb8b22c3e8240223aa435da732828aee"),
            Part("$MODEL/tokens.txt", "$HF/tokens.txt", 9_982, "4af4f59269ff664ea6a55838b12fa0cb5e07bd5e019202b4d38b3fbc9275e923"),
            SpeechModel.vad,
        )

    override val files = ModelFiles("gigaam", "gigaam", PARTS, pref = "gigaam")

    override fun speaks(locale: Locale) = locale.language == "ru"
}
