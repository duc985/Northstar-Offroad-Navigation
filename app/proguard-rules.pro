# Mapsforge loads some theme classes/resources via reflection
-keep class org.mapsforge.** { *; }
-dontwarn org.mapsforge.**
# androidsvg (SVG symbols of the map theme)
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**
# Optional Mapsforge dependencies not used on Android
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
# Readable crash reports (core CrashReport): the source code is public anyway. Exact line numbers still need the mapping file
# of the same build: check out the version, assembleRelease, then "retrace app/build/outputs/mapping/release/mapping.txt report.txt".
-dontobfuscate
# Instead of a 74-character id of the mapping file in every line of a report
-renamesourcefileattribute SourceFile
