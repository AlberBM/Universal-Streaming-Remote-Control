# OkHttp ships its own rules; these silence warnings for optional TLS providers.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# QR scanner library: keep it whole (shrinking it breaks the camera)
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
