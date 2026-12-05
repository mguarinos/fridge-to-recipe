# Rules are maintained here; see docs/ARCHITECTURE.md.
#
# Not repeated here because the libraries' consumer rules or the default Android rules cover them:
# kotlinx.serialization serializers, WorkManager workers, Room and classes with native methods.

# LiteRT-LM ships no consumer rules and its JNI code calls Kotlin members by name.
-keep class com.google.ai.edge.litertlm.** { *; }

# Navigation 3 saves the back stack with each key's class name and restores it by reflection, so the
# names must not change between builds.
-keepnames class * implements androidx.navigation3.runtime.NavKey
