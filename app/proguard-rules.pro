# Mapsforge loads some theme classes/resources via reflection
-keep class org.mapsforge.** { *; }
-dontwarn org.mapsforge.**
# androidsvg (SVG symbols of the map theme)
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**
# BRouter loads the path model named in a profile by its class name (Northstar's profiles use the built-in one)
-keep class * extends btools.router.OsmPathModel { <init>(); }
# OsmTrack reads its package's version: moved into the unnamed package, getPackage() is null on Android and no route is computed
-keepnames class btools.**
# Optional Mapsforge dependencies not used on Android
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
# Readable crash reports (core CrashReport): the source code is public anyway. Exact line numbers still need the mapping file
# of the same build: check out the version, assembleRelease, then "retrace app/build/outputs/mapping/release/mapping.txt report.txt".
-dontobfuscate
