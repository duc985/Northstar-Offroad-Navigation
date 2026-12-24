# Mapsforge loads some theme classes/resources via reflection
-keep class org.mapsforge.** { *; }
-dontwarn org.mapsforge.**
# androidsvg (SVG symbols of the map theme)
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**
# BRouter loads the path model named in a profile by its class name (Northstar's profiles use the built-in one)
-keep class * extends btools.router.OsmPathModel { <init>(); }
# Optional Mapsforge dependencies not used on Android
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
