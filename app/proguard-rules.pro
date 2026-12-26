# Keep kotlinx.serialization metadata for our @Serializable classes
# (navigation routes, export DTOs, check metrics).
-keepattributes *Annotation*, InnerClasses, Signature
-keep,includedescriptorclasses class com.example.phonedoctor.**$$serializer { *; }
-keepclassmembers class com.example.phonedoctor.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.phonedoctor.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.example.phonedoctor.** { *; }

# Enums are stored by name in Room and exports.
-keepclassmembers enum com.example.phonedoctor.** { *; }
