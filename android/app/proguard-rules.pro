# Framework-instantiated components must survive R8 shrinking/renaming.
-keep class com.shyblack.shyblack_smart_ride_accepter.MainActivity { *; }
-keep class com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService { *; }
-keep class com.shyblack.shyblack_smart_ride_accepter.service.MonitoringForegroundService { *; }
-keep class com.shyblack.shyblack_smart_ride_accepter.service.MonitoringRestartReceiver { *; }
# Started by name in its own process (FastTapProtocol.HELPER_CLASS).
-keep class com.shyblack.shyblack_smart_ride_accepter.fasttap.TapHelperServer { public static void main(java.lang.String[]); }
# LibADB finds Conscrypt by name.
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**

# Google ML Kit text recognition ships optional script recognizers that the
# Flutter plugin references but this app does not bundle. They are only used
# when a caller explicitly requests those scripts, so silence R8 for them.
-dontwarn com.google.mlkit.vision.text.chinese.**
-dontwarn com.google.mlkit.vision.text.devanagari.**
-dontwarn com.google.mlkit.vision.text.japanese.**
-dontwarn com.google.mlkit.vision.text.korean.**

# ML Kit loads several internals reflectively by name. R8 full mode (AGP 8+/9)
# strips or renames those classes, causing a NullPointerException during
# TextRecognizer init in release builds. Keep the whole ML Kit surface intact.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_bundled_common.** { *; }
-keepnames class com.google.mlkit.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Privacy: strip debug/verbose logging (window, OCR and offer diagnostics)
# from release builds. Info/warning logs carry no screen text.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

# Razorpay Checkout (razorpay_flutter / com.razorpay:checkout): rules from
# Razorpay's Android integration guide. The SDK calls back through
# reflection-named onPayment* methods and uses a JavaScript bridge.
-keepattributes JavascriptInterface
-dontwarn com.razorpay.**
-keep class com.razorpay.** {*;}
-optimizations !method/inlining/
-keepclasseswithmembers class * {
  public void onPayment*(...);
}
