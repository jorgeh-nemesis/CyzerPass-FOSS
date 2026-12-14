# Gson serialises PasswordEntry via reflection, so R8 must keep the model and
# its generic signatures intact or the vault will fail to (de)serialise.
-keep class com.cyzer.cyzerpass.PasswordEntry { *; }
-keep class com.cyzer.cyzerpass.CustomTag { *; }
-keepattributes Signature
-keepattributes *Annotation*

# ZXing QR generation reflects over some internal classes.
-keep class com.google.zxing.** { *; }

# Tink (pulled in by androidx.security.crypto) references optional
# javax.annotation types that are not on the Android classpath.
-dontwarn javax.annotation.Nullable
-dontwarn javax.annotation.concurrent.GuardedBy

# Keep line numbers for readable release stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
