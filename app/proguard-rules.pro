-keep class com.k2fsa.sherpa.onnx.** { *; }
# sherpa's JNI calls the TTS callback's typed invoke([F)Ljava/lang/Integer; by name.
-keepclassmembers class dev.omalauncher.pp.voice.SherpaVoice$** { java.lang.Integer invoke(float[]); }
# R8 sometimes narrows emitAbort's Continuation parameter to ContinuationImpl and sometimes not, depending on the
# machine, so release builds wouldn't match byte for byte. Kept from optimizing, it comes out the same everywhere.
-keepclassmembers,allowobfuscation,allowshrinking class kotlinx.coroutines.flow.FlowKt__LimitKt {
    *** emitAbort$FlowKt__LimitKt(...);
}
