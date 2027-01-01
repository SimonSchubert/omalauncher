package dev.omalauncher.voice

import android.content.Context
import dev.omalauncher.R
import dev.omalauncher.voice.ModelFiles.Part
import java.util.Locale

internal class TinyAsrModel private constructor(
    val language: String,
    repository: String,
    private val decoder: String,
    encoderPart: Pair<Long, String>,
    decoderPart: Pair<Long, String>,
    joinerPart: Pair<Long, String>,
    tokensPart: Pair<Long, String>,
) : SpeechModel {
    override val title = R.string.voice_recognition_tinyasr

    override val files =
        ModelFiles(
            "tinyasr",
            "tinyasr/$language",
            listOf("encoder.int8.onnx" to encoderPart, decoder to decoderPart, "joiner.int8.onnx" to joinerPart, "tokens.txt" to tokensPart)
                .map { (name, part) -> Part(name, "$HF$repository/$name", part.first, part.second) } + SpeechModel.VAD,
            switch,
        ) { OwnSpeech.pick(it, this) }

    override fun config(context: Context) = transducer(files.dir(context), decoder, modelType = "transducer")

    companion object {
        private const val HF = "https://huggingface.co/csukuangfj/sherpa-onnx-tiny-asr-"

        val switch = ModelSwitch("tinyasr")

        private val MODELS =
            listOf(
                TinyAsrModel(
                    "en",
                    "zipformer-en-int8/resolve/8f42fbdd60a15d4ed36df49b37322de204d4058f",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 63_834_398L to "9c82d8d9d8cf6fc7377df6254888208f66ffef330815109b9692cfe762f6be99",
                    decoderPart = 2_132_870L to "38e6f0c5732a846c1063dd127b2357603693d92200f2fc1bc5a94097ae793ef4",
                    joinerPart = 2_693_519L to "a06e5673e0348647afc8b6fdd3e892bdfa5522f6fc9e36f22dbb7c3b4ee56ce9",
                    tokensPart = 43_879L to "b3dccad9f3e6f492c76e189dd3d01086126e47ad5d41537ba2c12e6c73243630",
                ),
                TinyAsrModel(
                    "de",
                    "zipformer-de-int8/resolve/9d8149b20626fcaad3590166a11b46079c709bb1",
                    decoder = "decoder.onnx",
                    encoderPart = 63_834_398L to "94158da36ca18f9c8fb0c36094a52c01d1fa5f0ca1f97f20539ff66ea96b7bf5",
                    decoderPart = 13_733_600L to "0658e7637e2ff649219771ba575fc07f389506fb8d793ce40f145aae1a1a67e9",
                    joinerPart = 1_628_001L to "485f603ce6abd47c24d8d1460cd321df940f8cd19cc9e6fef7e3143970ff5e47",
                    tokensPart = 21_572L to "f9cf66a227bd4a2a6fe9bc6618de28fc90da1af2513994dcc9a563db2ff62c2e",
                ),
                TinyAsrModel(
                    "es",
                    "zipformer-es-int8/resolve/f0114f9e6bc1d90754d23dc91f3e85f53d39ae55",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 63_834_398L to "1ed0c8a7ad9d89570ef276651fe5624290082e86e3776565cf7cacc8f1390792",
                    decoderPart = 2_132_870L to "38e6f0c5732a846c1063dd127b2357603693d92200f2fc1bc5a94097ae793ef4",
                    joinerPart = 2_693_519L to "85df9d23a5219fed6bd35452353faaa6dd1428b2da1a838affdb23ca20999f51",
                    tokensPart = 43_879L to "b3dccad9f3e6f492c76e189dd3d01086126e47ad5d41537ba2c12e6c73243630",
                ),
                TinyAsrModel(
                    "fr",
                    "zipformer-fr-int8/resolve/30bf4d0d688b95387dd464e524dbc94e89816c43",
                    decoder = "decoder.onnx",
                    encoderPart = 63_834_398L to "3b0e6490e3b18a6cff77131853c80e33e27aec0b36f43bf6a78ddbc98cd46de1",
                    decoderPart = 13_733_600L to "0658e7637e2ff649219771ba575fc07f389506fb8d793ce40f145aae1a1a67e9",
                    joinerPart = 1_628_001L to "8e4bd220d89968944b6bc916f4a7180ad0ee4164ed8a795c5f3f032b2c65c152",
                    tokensPart = 21_572L to "f9cf66a227bd4a2a6fe9bc6618de28fc90da1af2513994dcc9a563db2ff62c2e",
                ),
                TinyAsrModel(
                    "it",
                    "zipformer-it-int8/resolve/dee50e41a7cabda5a68fb49605039c729d49280c",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 63_834_398L to "19991bfd1b2d1c1a522977a11d371e97b691852016716f18725563ad8bc5da5d",
                    decoderPart = 2_132_870L to "38e6f0c5732a846c1063dd127b2357603693d92200f2fc1bc5a94097ae793ef4",
                    joinerPart = 2_693_519L to "8a49cbe72047d770bff555ba45a4575c86aac0fb187c751d3d76275302bcd1c4",
                    tokensPart = 43_879L to "b3dccad9f3e6f492c76e189dd3d01086126e47ad5d41537ba2c12e6c73243630",
                ),
                TinyAsrModel(
                    "pt",
                    "zipformer-pt-int8/resolve/54d5665559a37f657389924a347208b885b6abc9",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 63_834_398L to "ca8ef69cebac0ca3397292f1326afad59aa59d7a7fd4e66e904a74bf9fb6dd0e",
                    decoderPart = 2_132_870L to "38e6f0c5732a846c1063dd127b2357603693d92200f2fc1bc5a94097ae793ef4",
                    joinerPart = 2_693_519L to "2dd7ad126475641cc4cfeadd2ca49b80f3fec6f25abb5032b501180ab31370ea",
                    tokensPart = 43_879L to "b3dccad9f3e6f492c76e189dd3d01086126e47ad5d41537ba2c12e6c73243630",
                ),
                TinyAsrModel(
                    "ja",
                    "zapformer-ja-int8/resolve/f29314022bb3d116e86633227ecbac5d43765a36",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 67_349_409L to "00502b395e7da362d49289a4cec94523904efa08ddb1cc2bc7fa14f9e5ff46c5",
                    decoderPart = 2_560_803L to "4fb631083b44972386ff3524fe62549c9c093f8ae245bb438028f24d7d98ab9a",
                    joinerPart = 2_692_602L to "3ad897e659ce8e1aaab62f4def35746157df86335f77ef4c0504ad316ad3da9e",
                    tokensPart = 42_392L to "0ad3852f4ecf833df0eeb9fb03da40fcffee6c4c3455cc4d795551be607a5405",
                ),
                TinyAsrModel(
                    "ko",
                    "zapformer-ko-int8/resolve/e63cc57bfb9f69c76f2250b6b537dac8cfbf835b",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 67_346_467L to "9d9f67a5fedb7eceb26eb970aa59eab42e179ce95ff8459568e8bdd05886e70e",
                    decoderPart = 2_036_512L to "cea84bfa6a7af600fd966b5168c4520d0f54832cfdd24ea7c9c4afdc80b406c9",
                    joinerPart = 2_159_092L to "9a2524f0af3b23a81ef7ddeb985e65c4f51e43957c4f9c1713601e6893821faa",
                    tokensPart = 34_316L to "7f8baf30184dc58f2a28820d7a23abe5cb3539ea7d0be32aa6da4427e7ad83b8",
                ),
                TinyAsrModel(
                    "th",
                    "zapformer-th-int8/resolve/ea2a1b95f28955873f30e264129d8f9b0245ba5e",
                    decoder = "decoder.int8.onnx",
                    encoderPart = 67_346_704L to "8ef27ac3809ef957cd402a0c4e9d8cf846ee17e4099c4076443316b9f6cfe4f0",
                    decoderPart = 1_512_224L to "e74eb1606e1588e31d7ea919a312f25973e3e014cf347c7e2e2f1e63e8d7d2bb",
                    joinerPart = 1_628_001L to "3bbcd0b42c4b95b89404eaaf152c6402a6a2524db36b4c72eacfd7857dd45c7d",
                    tokensPart = 28_133L to "af04da19e2a882048af80930e5496bbd4f852f010c63944fb5706dea5907ba9a",
                ),
                TinyAsrModel(
                    "zh-hans",
                    "zipformer-zh-hans-int8/resolve/d04795ff00e15feb384faab31f6c3d74b6d23d63",
                    decoder = "decoder.onnx",
                    encoderPart = 63_834_403L to "f74343af9bf29fcaf663a46b15ec9b35d70cf01b9178e258954fa135a4116891",
                    decoderPart = 24_221_547L to "728495c780eb6f772aa9c0426dfa194f46c11209f282035e4493df9392d30dd4",
                    joinerPart = 4_300_648L to "67bc4c10e7f8066c061c4d2d2cd65e62565de744b8ccb057b1a234894e2cf68d",
                    tokensPart = 64_441L to "8b02feeb1e4f35b11e37cb4b050eafa0a024866c9bccc4de164596fd3636eba4",
                ),
                TinyAsrModel(
                    "zh-hant",
                    "zipformer-zh-hant-int8/resolve/e908838ff1918cad9ed4342bced3152de50ee575",
                    decoder = "decoder.onnx",
                    encoderPart = 63_834_403L to "414df4081c5a5fd3f27df211eda81ed10bb81e3b73e10159571a01099d7743be",
                    decoderPart = 24_221_547L to "a701d70ecd3ebff3ecd996db13dbb1bd554a2f12a6f38986d489d4ddda0ae289",
                    joinerPart = 4_300_648L to "c034a0f23e6060db36ee665a09391f683e3037e4174fb44af1731cb73a4ee8ff",
                    tokensPart = 64_441L to "8b02feeb1e4f35b11e37cb4b050eafa0a024866c9bccc4de164596fd3636eba4",
                ),
            ).associateBy { it.language }

        val all get() = MODELS.values

        fun of(locale: Locale): TinyAsrModel? = MODELS[if (locale.language == "zh") chinese(locale) else locale.language]

        private fun chinese(locale: Locale) =
            when {
                locale.script == "Hant" -> "zh-hant"
                locale.script == "" && locale.country in TRADITIONAL -> "zh-hant"
                else -> "zh-hans"
            }

        private val TRADITIONAL = setOf("TW", "HK", "MO")
    }
}
