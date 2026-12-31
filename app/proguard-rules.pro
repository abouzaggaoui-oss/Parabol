# Filled by Gson from the provider's answers and the files on the device, by field name.
-keep class app.parabol.data.** { *; }

# Gson finds out through these what a list holds (Gson 2.11 brings the same rules itself).
-keepattributes Signature,*Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Looked up by name by ExoPlayer, and called from native code: sound the TV can't decode itself.
-keep class androidx.media3.decoder.ffmpeg.** { *; }

# Readable error reports.
-keepattributes SourceFile,LineNumberTable
