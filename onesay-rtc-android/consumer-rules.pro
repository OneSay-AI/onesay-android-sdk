# Keep generated kotlinx.serialization serializers for OneSay Control DTOs.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.onesay.sdk.control.generated.** {
    *** Companion;
}
-keepclasseswithmembers class com.onesay.sdk.control.generated.** {
    kotlinx.serialization.KSerializer serializer(...);
}
