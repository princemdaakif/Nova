# Keep Vosk & JNA native classes
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { *; }

# Keep Sherpa-ONNX JNI classes
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep Kotlin reflection/Moshi models
-keepclassmembers class com.nova.aakif.data.model.** { *; }
