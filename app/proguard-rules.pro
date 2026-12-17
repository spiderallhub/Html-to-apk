# Keep kotlinx.serialization serializers & @Serializable models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.example.HomeRoute { *; }
-keep class com.example.NowPlayingRoute { *; }
-keep class com.example.data.model.** { *; }
-keep class com.example.data.repository.CachedHomePayload { *; }
-keep class com.example.remote.** { *; }

# Keep Media3 PlaybackService, YouTube JS bridge, and OkHttp/TLS internals
-keep class com.example.player.PlaybackService { *; }
-keepattributes JavascriptInterface
-keepclassmembers class com.example.player.YouTubePlayerController$PlayerJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
