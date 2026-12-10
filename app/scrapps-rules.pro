# scrapps: apksig and Shizuku are small; keep them whole instead of chasing their reflection.
-keep class com.android.apksig.** { *; }
-dontwarn com.android.apksig.**
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
