# UniFFI's Kotlin bindings reach the Rust library through JNA, which finds the bindings' native
# functions and structures by reflection: keep both.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class com.magin.cut.core.** { *; }
# The JNI entry point the native library names: Java_com_magin_cut_NativeContext_init
-keep class com.magin.cut.NativeContext { native <methods>; }
-dontwarn java.awt.**
