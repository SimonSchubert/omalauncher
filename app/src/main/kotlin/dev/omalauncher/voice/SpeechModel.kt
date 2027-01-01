package dev.omalauncher.voice

import android.content.Context
import androidx.annotation.StringRes
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import dev.omalauncher.voice.ModelFiles.Part
import java.io.File
import java.util.Locale

internal interface SpeechModel {
    val files: ModelFiles

    @get:StringRes
    val title: Int

    fun config(context: Context): OfflineRecognizerConfig

    fun vad(context: Context) = File(files.dir(context), VAD.name)

    fun transducer(
        dir: File,
        decoder: String,
        modelType: String,
    ) = OfflineRecognizerConfig(
        modelConfig =
            OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(encoder = "$dir/encoder.int8.onnx", decoder = "$dir/$decoder", joiner = "$dir/joiner.int8.onnx"),
                tokens = "$dir/tokens.txt",
                modelType = modelType,
                numThreads = THREADS,
            ),
    )

    companion object {
        val VAD = Part("silero_vad.onnx", "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6")

        private const val THREADS = 4
    }
}

internal object OwnSpeech {
    fun models(locale: Locale): List<SpeechModel> = listOfNotNull(TinyAsrModel.of(locale), ParakeetModel.takeIf { it.speaks(locale) })

    fun used(
        context: Context,
        locale: Locale,
    ): SpeechModel? = models(locale).firstOrNull { it.files.used(context) }

    fun pick(
        context: Context,
        model: SpeechModel?,
    ) {
        TinyAsrModel.switch.set(context, model is TinyAsrModel)
        if (model !is TinyAsrModel) ParakeetModel.switch.set(context, model is ParakeetModel)
    }
}
