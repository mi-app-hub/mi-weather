# kotlinx.serialization brings its own R8 rules (in its library); the release build's backup and settings use them.

# Gemini Nano (ML Kit GenAI) works in the debug build and not in a shrunk release (mi. Budget 1.0.1, on a Pixel 11 Pro), so the
# release keeps Google's code exactly as the debug build has it: ML Kit, its GenAI libraries, Play services' common
# parts, the Firebase component plumbing ML Kit finds its parts with, Guava's futures and coroutines, unshrunk and unrenamed, with the class
# attributes their reflection reads. mi. Weather's own code and Compose are still shrunk.
# ponytail: broad on purpose (about 1.3 MB) until the phone's own answer shows which part R8 broke; narrow it then.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class com.google.firebase.** { *; }
# and what GenAI's calls run through: Guava's futures and Kotlin coroutines
-keep class com.google.common.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, Exceptions
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
