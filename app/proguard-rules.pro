# AutoValue (annotation processor) arriva nel classpath tramite MediaPipe: usa javax.lang.model, assente su Android.
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.value.**

# MediaPipe chiama il codice Java dal nativo (JNI) e usa protobuf-lite via reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
# Flogger (logger di MediaPipe) trova la classe chiamante risalendo lo stack: se R8 rinomina o inlinea
# FluentLogger/GoogleLogger non la trova, Graph non si inizializza e l'impronta delle foto fa crashare il salvataggio.
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**

# Binding JNI di llama.cpp: i nomi Java_app_chevino_core_llm_LlmNative_* devono restare.
-keep class app.chevino.core.llm.LlmNative { *; }
