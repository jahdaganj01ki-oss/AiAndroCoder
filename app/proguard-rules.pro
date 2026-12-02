# Ktor / kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ai.aicoder.**$$serializer { *; }
-keepclassmembers class ai.aicoder.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep data model classes used with kotlinx.serialization
-keep class ai.aicoder.core.** { *; }
-keep class ai.aicoder.providers.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# General
-dontwarn org.slf4j.**