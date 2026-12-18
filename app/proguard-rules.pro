# Regras para preservar serialização JSON (kotlinx.serialization) e Glance Widgets no build release.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.whalerocket.connect.**$$serializer { *; }
-keepclassmembers class app.whalerocket.connect.** {
    *** Companion;
}
-keepclasseswithmembers class app.whalerocket.connect.** {
    kotlinx.serialization.KSerializer serializer(...);
}
