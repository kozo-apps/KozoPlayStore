# Keep kotlinx.serialization runtime and generated serializers so R8 minified
# release builds behave identically to debug builds.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Companion objects and generated $$serializer classes for all @Serializable models.
-keep,includedescriptorclasses class io.github.kozoapps.kozoplaystore.data.model.**$$serializer { *; }
-keepclassmembers class io.github.kozoapps.kozoplaystore.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.kozoapps.kozoplaystore.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keep,includedescriptorclasses class <1>$$serializer { *; }

# Keep all GitHub API, meta.json, and local cache model classes and fields.
-keep class io.github.kozoapps.kozoplaystore.data.model.** { *; }

# Keep PackageInstaller status BroadcastReceiver referenced from AndroidManifest.xml.
-keep class io.github.kozoapps.kozoplaystore.installer.InstallStatusReceiver { *; }
