# Keep Vosk & JNA native classes
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { *; }
-keepclassmembers class * extends com.sun.jna.Union { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Keep Sherpa-ONNX JNI classes
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class com.k2fsa.sherpa.onnx.** {
    native <methods>;
}

# Keep MediaPipe Tasks GenAI & Protobuf
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class com.google.mediapipe.** {
    native <methods>;
}
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**

# Keep Room database & entities
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.nova.aakif.data.local.** { *; }

# Keep Moshi / Kotlin reflection / Data models
-keepclassmembers class com.nova.aakif.data.model.** { *; }
-keep class com.nova.aakif.data.model.** { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers @com.squareup.moshi.JsonClass class * {
    <init>(...);
}
-keep class com.squareup.moshi.** { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-dontwarn com.squareup.moshi.**

# Keep OkHttp / Okio optional TLS provider warnings quiet
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**

# Keep WorkManager & Biometric constructors
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.biometric.** { *; }

# Keep Nova Android components and BuildConfig
-keep class com.nova.aakif.BuildConfig { *; }
-keep class * extends android.app.Application { *; }
-keep class * extends android.app.Activity { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.accessibilityservice.AccessibilityService { *; }
-keep class * extends android.service.notification.NotificationListenerService { *; }
-keep class * extends android.service.voice.VoiceInteractionService { *; }
-keep class * extends android.service.voice.VoiceInteractionSessionService { *; }
-keep class * extends android.speech.RecognitionService { *; }

# Preserve Kotlin metadata & source lines for readable crash traces
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class kotlin.Metadata { *; }
