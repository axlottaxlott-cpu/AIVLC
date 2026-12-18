# LibVLC JNI entry points are called from native code
-keep class org.videolan.libvlc.** { *; }
-keep class org.videolan.libvlc.util.** { *; }
-dontwarn org.videolan.**

# Keep Kotlin metadata used by reflection in the player bridge
-keepattributes *Annotation*, InnerClasses, Signature
