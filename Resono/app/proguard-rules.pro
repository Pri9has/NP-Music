# Media3, Room, DataStore, Coil and Compose ship their own consumer rules.
# Keep the playback service name stable for media controllers (Android Auto, Bluetooth, system UI).
-keep class com.resono.player.playback.PlaybackService { *; }

# Compile-time-only annotations referenced by Guava (pulled in by Media3).
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
