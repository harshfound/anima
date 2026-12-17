# Keep kotlinx.serialization Anima models & Nav3 @Serializable keys
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.anima.app.core.model.**$$serializer { *; }
-keepclassmembers class com.anima.app.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.anima.app.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.anima.app.core.data.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.network.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.engine.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.playback.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.subtitle.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.download.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.core.designsystem.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.navigation.**$$serializer { *; }
-keep,includedescriptorclasses class com.anima.app.feature.**$$serializer { *; }
-keep @kotlinx.serialization.Serializable class com.anima.app.** { *; }
-keepclassmembers @kotlinx.serialization.Serializable class com.anima.app.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep QuickJS JNI bindings
-keep class com.dokar.quickjs.** { *; }
-dontwarn com.dokar.quickjs.**

# Keep libass-android JNI bindings
-keep class io.github.peerless2012.ass.** { *; }
-dontwarn io.github.peerless2012.ass.**

# Keep Cronet / OkHttp
-dontwarn org.chromium.net.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep Media3 offline downloaders instantiated via reflection
-keep class androidx.media3.exoplayer.hls.offline.HlsDownloader { *; }
-keep class androidx.media3.exoplayer.dash.offline.DashDownloader { *; }
-keep class androidx.media3.exoplayer.offline.ProgressiveDownloader { *; }

# Keep WebView JS bridge methods & Room generated database implementations
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class * extends androidx.room.RoomDatabase { *; }

# Silence optional JDK/TLS platform references in OkHttp / Jsoup / Play Services under R8 full mode
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**

