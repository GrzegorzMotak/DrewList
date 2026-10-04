# --- Modele Retrofit/Gson + interfejs API (refleksja) ---
-keep class pl.motak.zamowienia.remote.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# Retrofit + coroutines (suspend) – zapasowo, Retrofit 2.11 ma też własne reguły
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Gson
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Room / WorkManager / komponenty z manifestu – mają własne reguły konsumenckie
-keep class pl.motak.zamowienia.data.Order { *; }
-keep class * extends androidx.work.ListenableWorker { <init>(...); }

# Czytelniejsze stack trace w debug
-keepattributes SourceFile, LineNumberTable
