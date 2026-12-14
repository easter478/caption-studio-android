# JNI: native methods and the progress callback are looked up by name.
-keep class com.captionstudio.app.engine.WhisperLib { *; }
-keep interface com.captionstudio.app.engine.WhisperProgress { *; }
-keep class * implements com.captionstudio.app.engine.WhisperProgress { *; }

# ML Kit finds its components by reflection (NaturalLanguageTranslateRegistrar.<init>).
-keep class com.google.mlkit.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-dontwarn com.google.mlkit.**
