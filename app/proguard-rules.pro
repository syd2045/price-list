# Aturan ProGuard (minify dimatikan, file ini hanya untuk kesiapan).
-keep class com.price.wrap.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
