# Keep serialization metadata for data classes.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keepclassmembers class **$Companion { kotlinx.serialization.KSerializer serializer(...); }

# Serializable app models are read/written by reflection at the boundary.
-keep class com.miorix.app.data.** { *; }
-keep class com.miorix.app.BuildConfig { *; }

# Launcher aliases and FileProvider are resolved by name from the manifest.
-keep class com.miorix.app.MainActivity { *; }
-keep class androidx.core.content.FileProvider { *; }
-dontwarn org.jsoup.**
