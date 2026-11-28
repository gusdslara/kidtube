# Keep JS interface for YouTube IFrame bridge
-keepclassmembers class com.kidstv.app.player.YouTubeJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}

## NewPipeExtractor
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
