# Compose, AndroidX and Kotlin ship their own consumer rules; nothing extra is needed yet.
# Keep line numbers so crash reports stay readable.
-keepattributes SourceFile,LineNumberTable

# Archive libraries reference optional logging/codec backends that are not shipped.
-dontwarn org.slf4j.**
-dontwarn org.apache.commons.compress.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.**
-dontwarn org.objectweb.asm.**
-dontwarn org.tukaani.xz.**
-keep class org.apache.commons.compress.archivers.** { *; }
-keep class org.apache.commons.compress.compressors.** { *; }
-keep class de.innosystec.unrar.** { *; }
-keep class com.github.junrar.** { *; }
-keep class net.lingala.zip4j.** { *; }
