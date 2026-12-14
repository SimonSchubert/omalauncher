-keep class com.k2fsa.sherpa.onnx.** { *; }
# sherpa's JNI calls the TTS callback's typed invoke([F)Ljava/lang/Integer; by name.
-keepclassmembers class dev.omalauncher.voice.SherpaVoice$** { java.lang.Integer invoke(float[]); }
# Shizuku binds ShizukuShellService by reflection and calls its AIDL methods across processes.
-keep class dev.omalauncher.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }
