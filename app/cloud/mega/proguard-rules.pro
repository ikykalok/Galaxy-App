# Keep MEGA SDK JNI & SWIG classes invoked dynamically from libmega.so
-keep class nz.mega.sdk.** { *; }
-keep interface nz.mega.sdk.** { *; }
-keepclassmembers class nz.mega.sdk.** { *; }
-keep class com.dot.gallery.cloud.mega.** { *; }
-dontwarn nz.mega.sdk.**
