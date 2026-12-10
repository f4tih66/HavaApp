# R8 / ProGuard Sıkılaştırma Kuralları
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod

# Kotlinx Serialization modelleri
-keepclassmembers class com.kampplus.hava.data.remote.dto.** {
    *;
}
-keep @kotlinx.serialization.Serializable class com.kampplus.hava.data.remote.dto.** { *; }

# Retrofit arayüzleri
-keep interface com.kampplus.hava.data.remote.api.** { *; }

# Release APK içinde tüm android.util.Log çağrılarını bytecode'dan tamamen siler
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}
