-keepattributes *Annotation*
-keep class com.cadence.podcast.data.local.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

## Rules for NewPipeExtractor
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
