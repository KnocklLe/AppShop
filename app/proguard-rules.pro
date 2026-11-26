# kotlinx.serialization (sauvegardes JSON)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class fr.monbudgetcourses.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class fr.monbudgetcourses.**$$serializer { *; }

# ML Kit (OCR + scanner de documents) : ses composants sont découverts par réflexion à partir de
# noms de classes déclarés dans le manifeste. Sans ces règles, R8 (mode complet) les supprime et
# InputImage.fromBitmap() échoue (NullPointerException) uniquement en version release.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.firebase.components.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.datatransport.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.internal.mlkit_**
